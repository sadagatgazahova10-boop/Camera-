package com.lipsync.cam60.gl

import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.GpuEnhanceConfig
import com.lipsync.cam60.vulkan.VulkanBridge
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Dedicated GL thread rendering a Camera2 landscape OES SurfaceTexture (1920x1080 / 1280x720) to:
 * 1) Portrait preview Surface (center-crop, zero face stretching)
 * 2) Optional landscape MediaCodec input Surface (1920x1080 / 1280x720, rotated 90° CCW so
 *    MediaMuxer.setOrientationHint(90) outputs crisp upright 1080x1920 portrait video).
 *
 * Includes lazy GLES 3.0+ GPU post-processing pipeline on Mali-G57 MC2:
 * - Gyroscope EIS vertex transform (zero 30fps HAL penalty)
 * - Ping-pong FBO motion-masked Temporal Denoise (no smear on moving lips/eyes)
 * - AMD FidelityFX CAS (Contrast Adaptive Sharpening)
 * - Shadow Lift + soft Highlight Roll
 * - Hardware GL_TEXTURE_3D 16x16x16 3D LUT
 * - Triangular dithering de-banding
 */
class GlCameraRenderer(
    private val onGlInfo: (version: String, renderer: String) -> Unit,
    private val onGlError: (message: String) -> Unit = {}
) {
    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var eglCore: EglCore? = null
    private var dummySurface: EGLSurface? = null
    private var previewEglSurface: EGLSurface? = null
    private var encoderEglSurface: EGLSurface? = null
    private var encoderWidth: Int = 1920
    private var encoderHeight: Int = 1080
    private var encoderFirstTimestampNs: Long = -1L

    private var useEs3: Boolean = false
    private var oesTextureId: Int = -1
    private var cameraSurfaceTexture: SurfaceTexture? = null
    private var cameraInputSurface: Surface? = null

    // Stage 1: OES -> screen (direct) OR OES -> sceneFbo
    private var programId: Int = 0
    private var aPositionLoc: Int = -1
    private var aTexCoordLoc: Int = -1
    private var uTexMatrixLoc: Int = -1
    private var uCropScaleLoc: Int = -1
    private var uFlipXLoc: Int = -1
    private var uRotate90CcwLoc: Int = -1
    private var uEisOffsetLoc: Int = -1
    private var uEisRollLoc: Int = -1
    private var uEisZoomLoc: Int = -1
    private var uTextureLoc: Int = -1
    private var uFilterIdLoc: Int = -1
    private var uIntensityLoc: Int = -1
    private var uTimeLoc: Int = -1
    private var uTexelSizeLoc: Int = -1

    // Stage 2a: Temporal Denoise (uSceneTex + uPrevTex -> historyWriteFbo)
    private var temporalProgramId: Int = 0
    private var tPosLoc: Int = -1
    private var tTexLoc: Int = -1
    private var tCropLoc: Int = -1
    private var tRotLoc: Int = -1
    private var tSceneTexLoc: Int = -1
    private var tPrevTexLoc: Int = -1
    private var tStrengthLoc: Int = -1
    private var tHasHistoryLoc: Int = -1
    private var tTexelSizeLoc: Int = -1

    // Stage 2b: CAS + Shadow Lift + 3D LUT + De-banding
    private var postProgramId: Int = 0
    private var pPosLoc: Int = -1
    private var pTexLoc: Int = -1
    private var pCropLoc: Int = -1
    private var pRotLoc: Int = -1
    private var pSceneTexLoc: Int = -1
    private var pLutTexLoc: Int = -1
    private var pTexelSizeLoc: Int = -1
    private var pCasLoc: Int = -1
    private var pShadowLiftLoc: Int = -1
    private var pDebandLoc: Int = -1
    private var pLutIntLoc: Int = -1
    private var pHasLutLoc: Int = -1
    private var pTimeLoc: Int = -1

    // Offscreen FBOs (allocated lazily when GPU post-processing is active)
    private var fboWidth: Int = 0
    private var fboHeight: Int = 0
    private var sceneFbo: Int = 0
    private var sceneTex: Int = 0
    private var histFboA: Int = 0
    private var histTexA: Int = 0
    private var histFboB: Int = 0
    private var histTexB: Int = 0
    private var histReadIsA: Boolean = true
    private var hasValidHistory: Boolean = false

    // 3D LUT texture (16x16x16) + 1x1x1 dummy fallback so sampler3D is NEVER left on unit 0
    private var lutTextureId: Int = 0
    private var dummyLutTexId: Int = 0
    @Volatile private var hasLutUploaded: Boolean = false
    @Volatile private var pendingLutUpload: FloatArray? = null
    @Volatile private var pendingLutClear: Boolean = false
    private var lastUploadedLutSize: Int = VulkanBridge.LUT_SIZE
    private var postPassFailed: Boolean = false
    private var postPassVerified: Boolean = false
    private var temporalPassFailed: Boolean = false
    private var temporalPassVerified: Boolean = false

    private val stMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val startTimeMs = SystemClock.elapsedRealtime()

    private val quadVertices: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
    )
    private val quadTexCoords: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
        )
    )

    @Volatile private var activeFilterId: Int = GlFilter.ORIGINAL.id
    @Volatile private var filterIntensity: Float = 0.8f
    @Volatile private var gpuConfig: GpuEnhanceConfig = GpuEnhanceConfig()
    @Volatile private var eisOffsetX: Float = 0f
    @Volatile private var eisOffsetY: Float = 0f
    @Volatile private var eisRollRad: Float = 0f
    @Volatile private var shouldFlipX: Boolean = false
    @Volatile private var streamWidth: Int = 1920
    @Volatile private var streamHeight: Int = 1080
    @Volatile private var sensorPortraitRotated: Boolean = true
    @Volatile private var isRecording: Boolean = false
    @Volatile private var previewWidth: Int = 1080
    @Volatile private var previewHeight: Int = 1920
    @Volatile private var released: Boolean = false
    @Volatile private var onEncodedFrameReady: (() -> Unit)? = null

    fun initialize(bufferWidth: Int, bufferHeight: Int): Surface? {
        if (glThread != null) {
            setCameraBufferSize(bufferWidth, bufferHeight)
            return cameraInputSurface
        }
        released = false
        streamWidth = bufferWidth
        streamHeight = bufferHeight

        val thread = HandlerThread("GlCameraThread").apply { start() }
        glThread = thread
        val handler = Handler(thread.looper)
        glHandler = handler

        val latch = CountDownLatch(1)
        var createdSurface: Surface? = null
        handler.post {
            runCatching {
                val core = EglCore()
                eglCore = core
                val dummy = core.createOffscreenSurface(1, 1)
                dummySurface = dummy
                core.makeCurrent(dummy)

                val ver = GLES20.glGetString(GLES20.GL_VERSION) ?: "OpenGL ES"
                val ren = GLES20.glGetString(GLES20.GL_RENDERER) ?: "GPU"
                onGlInfo(ver, ren)

                useEs3 = core.glVersionMajor >= 3
                programId = if (useEs3) {
                    runCatching {
                        buildProgram(ShaderLibrary.VERTEX_ES3, ShaderLibrary.FRAGMENT_ES3)
                    }.getOrElse { t ->
                        useEs3 = false
                        onGlError("Stage1 ES3 failed, fallback ES2: ${t.message}")
                        buildProgram(ShaderLibrary.VERTEX_ES2, ShaderLibrary.FRAGMENT_ES2)
                    }
                } else {
                    buildProgram(ShaderLibrary.VERTEX_ES2, ShaderLibrary.FRAGMENT_ES2)
                }
                aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
                aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
                uTexMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
                uCropScaleLoc = GLES20.glGetUniformLocation(programId, "uCropScale")
                uFlipXLoc = GLES20.glGetUniformLocation(programId, "uFlipX")
                uRotate90CcwLoc = GLES20.glGetUniformLocation(programId, "uRotate90Ccw")
                uEisOffsetLoc = GLES20.glGetUniformLocation(programId, "uEisOffset")
                uEisRollLoc = GLES20.glGetUniformLocation(programId, "uEisRoll")
                uEisZoomLoc = GLES20.glGetUniformLocation(programId, "uEisZoom")
                uTextureLoc = GLES20.glGetUniformLocation(programId, "uTexture")
                uFilterIdLoc = GLES20.glGetUniformLocation(programId, "uFilterId")
                uIntensityLoc = GLES20.glGetUniformLocation(programId, "uIntensity")
                uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")
                uTexelSizeLoc = GLES20.glGetUniformLocation(programId, "uTexelSize")

                postPassFailed = false
                postPassVerified = false
                temporalPassFailed = false
                temporalPassVerified = false
                if (useEs3) {
                    runCatching {
                        initPostPrograms()
                        dummyLutTexId = createDummyLut3D()
                    }.onFailure { t ->
                        temporalProgramId = 0
                        postProgramId = 0
                        postPassFailed = true
                        onGlError("Stage2 init failed (using Stage1): ${t.message}")
                    }
                }

                val textures = IntArray(1)
                GLES20.glGenTextures(1, textures, 0)
                oesTextureId = textures[0]
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

                Matrix.setIdentityM(stMatrix, 0)
                val st = SurfaceTexture(oesTextureId)
                st.setDefaultBufferSize(bufferWidth, bufferHeight)
                st.setOnFrameAvailableListener({ onFrameAvailable() }, handler)
                cameraSurfaceTexture = st
                createdSurface = Surface(st)
                cameraInputSurface = createdSurface
            }
            latch.countDown()
        }
        latch.await(4, TimeUnit.SECONDS)
        return createdSurface
    }

    private fun initPostPrograms() {
        temporalProgramId = buildProgram(ShaderLibrary.POST_VERTEX_ES3, ShaderLibrary.TEMPORAL_FRAGMENT_ES3)
        tPosLoc = GLES20.glGetAttribLocation(temporalProgramId, "aPosition")
        tTexLoc = GLES20.glGetAttribLocation(temporalProgramId, "aTexCoord")
        tCropLoc = GLES20.glGetUniformLocation(temporalProgramId, "uCropScale")
        tRotLoc = GLES20.glGetUniformLocation(temporalProgramId, "uRotate90Ccw")
        tSceneTexLoc = GLES20.glGetUniformLocation(temporalProgramId, "uSceneTex")
        tPrevTexLoc = GLES20.glGetUniformLocation(temporalProgramId, "uPrevTex")
        tStrengthLoc = GLES20.glGetUniformLocation(temporalProgramId, "uStrength")
        tHasHistoryLoc = GLES20.glGetUniformLocation(temporalProgramId, "uHasHistory")
        tTexelSizeLoc = GLES20.glGetUniformLocation(temporalProgramId, "uTexelSize")

        postProgramId = buildProgram(ShaderLibrary.POST_VERTEX_ES3, ShaderLibrary.POST_FRAGMENT_ES3)
        pPosLoc = GLES20.glGetAttribLocation(postProgramId, "aPosition")
        pTexLoc = GLES20.glGetAttribLocation(postProgramId, "aTexCoord")
        pCropLoc = GLES20.glGetUniformLocation(postProgramId, "uCropScale")
        pRotLoc = GLES20.glGetUniformLocation(postProgramId, "uRotate90Ccw")
        pSceneTexLoc = GLES20.glGetUniformLocation(postProgramId, "uSceneTex")
        pLutTexLoc = GLES20.glGetUniformLocation(postProgramId, "uLutTex")
        pTexelSizeLoc = GLES20.glGetUniformLocation(postProgramId, "uTexelSize")
        pCasLoc = GLES20.glGetUniformLocation(postProgramId, "uCasSharpness")
        pShadowLiftLoc = GLES20.glGetUniformLocation(postProgramId, "uShadowLift")
        pDebandLoc = GLES20.glGetUniformLocation(postProgramId, "uDebanding")
        pLutIntLoc = GLES20.glGetUniformLocation(postProgramId, "uLutIntensity")
        pHasLutLoc = GLES20.glGetUniformLocation(postProgramId, "uHasLut")
        pTimeLoc = GLES20.glGetUniformLocation(postProgramId, "uTime")
    }

    private fun createDummyLut3D(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        val buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).apply {
            put(255.toByte())
            put(255.toByte())
            put(255.toByte())
            put(255.toByte())
            position(0)
        }
        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, id)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGBA8,
            1,
            1,
            1,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            buf
        )
        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        return id
    }

    private fun clearGlErrors() {
        while (GLES20.glGetError() != GLES20.GL_NO_ERROR) {
            // drain stale driver errors before guarded draw
        }
    }

    fun setCameraBufferSize(width: Int, height: Int) {
        streamWidth = width
        streamHeight = height
        hasValidHistory = false
        glHandler?.post {
            runCatching { cameraSurfaceTexture?.setDefaultBufferSize(width, height) }
        }
    }

    fun setPreviewSurface(surface: Surface?, width: Int, height: Int) {
        previewWidth = width.coerceAtLeast(1)
        previewHeight = height.coerceAtLeast(1)
        val handler = glHandler ?: return
        val latch = CountDownLatch(1)
        handler.post {
            val core = eglCore
            if (core != null) {
                dummySurface?.let { core.makeCurrent(it) }
                core.releaseSurface(previewEglSurface)
                previewEglSurface = null
                if (surface != null && surface.isValid) {
                    runCatching {
                        previewEglSurface = core.createWindowSurface(surface)
                    }
                }
            }
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
    }

    fun attachEncoderSurface(
        surface: Surface,
        width: Int,
        height: Int,
        onFrameRendered: () -> Unit
    ) {
        encoderWidth = width
        encoderHeight = height
        onEncodedFrameReady = onFrameRendered
        val handler = glHandler ?: return
        val latch = CountDownLatch(1)
        handler.post {
            val core = eglCore
            if (core != null && surface.isValid) {
                dummySurface?.let { core.makeCurrent(it) }
                core.releaseSurface(encoderEglSurface)
                encoderFirstTimestampNs = -1L
                runCatching {
                    encoderEglSurface = core.createWindowSurface(surface)
                    isRecording = true
                }
            }
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
    }

    fun detachEncoderSurface() {
        isRecording = false
        onEncodedFrameReady = null
        val handler = glHandler ?: return
        val latch = CountDownLatch(1)
        handler.post {
            val core = eglCore
            if (core != null) {
                dummySurface?.let { core.makeCurrent(it) }
                core.releaseSurface(encoderEglSurface)
                encoderEglSurface = null
                encoderFirstTimestampNs = -1L
            }
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
    }

    fun updateFilter(filter: GlFilter, intensity: Float) {
        activeFilterId = filter.id
        filterIntensity = intensity.coerceIn(0f, 1f)
    }

    fun updateGpuEnhance(config: GpuEnhanceConfig, lutData: FloatArray?, lutSize: Int = VulkanBridge.LUT_SIZE) {
        val prevTemporal = gpuConfig.temporalDenoise
        gpuConfig = config
        if (config.temporalDenoise <= 0.01f || prevTemporal <= 0.01f) {
            hasValidHistory = false
        }
        lastUploadedLutSize = lutSize.coerceAtLeast(2)
        if (lutData != null && lutData.isNotEmpty()) {
            pendingLutUpload = lutData
            pendingLutClear = false
        } else {
            pendingLutUpload = null
            pendingLutClear = true
        }
    }

    fun updateGyroEis(offsetX: Float, offsetY: Float, rollRad: Float) {
        eisOffsetX = offsetX
        eisOffsetY = offsetY
        eisRollRad = rollRad
    }

    fun updateOrientationAndMirror(flipX: Boolean, isPortraitRotated: Boolean = true) {
        shouldFlipX = flipX
        sensorPortraitRotated = isPortraitRotated
        hasValidHistory = false
    }

    private fun onFrameAvailable() {
        if (released) return
        val core = eglCore ?: return
        val st = cameraSurfaceTexture ?: return

        val baseSurface = previewEglSurface ?: encoderEglSurface ?: dummySurface ?: return
        core.makeCurrent(baseSurface)

        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
        }.onFailure { return }

        if (pendingLutClear) {
            pendingLutClear = false
            hasLutUploaded = false
        }
        pendingLutUpload?.let { data ->
            pendingLutUpload = null
            if (useEs3) {
                uploadLut3D(data, lastUploadedLutSize)
            }
        }

        val frameTsNs = st.timestamp
        val timeSec = (SystemClock.elapsedRealtime() - startTimeMs) / 1000f
        val cfg = gpuConfig
        val postReady = useEs3 && !postPassFailed && postProgramId != 0 && dummyLutTexId != 0 && cfg.hasLiveGpuPost

        var finalTexId = 0
        var srcW = if (sensorPortraitRotated) streamHeight else streamWidth
        var srcH = if (sensorPortraitRotated) streamWidth else streamHeight
        srcW = srcW.coerceAtLeast(1)
        srcH = srcH.coerceAtLeast(1)

        if (postReady) {
            val needTemp = cfg.temporalDenoise > 0.01f && !temporalPassFailed && temporalProgramId != 0
            ensureFbos(srcW, srcH, needHistory = needTemp)
            if (sceneFbo != 0 && sceneTex != 0) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sceneFbo)
                drawStage1Oes(
                    targetWidth = fboWidth,
                    targetHeight = fboHeight,
                    timeSec = timeSec,
                    cropX = 1f,
                    cropY = 1f,
                    rotate90Ccw = false,
                    matrix = stMatrix
                )
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

                if (needTemp && histFboA != 0 && histFboB != 0) {
                    val readTex = if (histReadIsA) histTexA else histTexB
                    val writeFbo = if (histReadIsA) histFboB else histFboA
                    val writeTex = if (histReadIsA) histTexB else histTexA

                    if (!temporalPassVerified) clearGlErrors()
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, writeFbo)
                    drawTemporalPass(
                        targetWidth = fboWidth,
                        targetHeight = fboHeight,
                        curTex = sceneTex,
                        prevTex = readTex,
                        strength = cfg.temporalDenoise,
                        hasHistory = hasValidHistory
                    )
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

                    if (!temporalPassVerified) {
                        val err = GLES20.glGetError()
                        if (err != GLES20.GL_NO_ERROR) {
                            temporalPassFailed = true
                            onGlError("Temporal NR GL err=0x${err.toString(16)} — disabled")
                            finalTexId = sceneTex
                        } else {
                            temporalPassVerified = true
                            histReadIsA = !histReadIsA
                            hasValidHistory = true
                            finalTexId = writeTex
                        }
                    } else {
                        histReadIsA = !histReadIsA
                        hasValidHistory = true
                        finalTexId = writeTex
                    }
                } else {
                    finalTexId = sceneTex
                }
                GLES20.glFlush()
            }
        }

        // 1. Render upright portrait preview surface (rotate90Ccw = false)
        previewEglSurface?.let { pSurf ->
            core.makeCurrent(pSurf)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            val (pw, ph) = core.querySurfaceSize(pSurf)
            val targetW = if (pw > 0) pw else previewWidth
            val targetH = if (ph > 0) ph else previewHeight
            val (cropX, cropY) = computeCrop(targetW, targetH, rotate90Ccw = false)
            if (finalTexId != 0 && !postPassFailed) {
                if (!postPassVerified) clearGlErrors()
                drawPostPass(targetW, targetH, finalTexId, cropX, cropY, rotate90Ccw = false, timeSec = timeSec, cfg = cfg)
                if (!postPassVerified) {
                    val err = GLES20.glGetError()
                    if (err != GLES20.GL_NO_ERROR) {
                        postPassFailed = true
                        onGlError("Post pass GL err=0x${err.toString(16)} — fallback Stage1")
                        drawStage1Oes(targetW, targetH, timeSec, cropX, cropY, rotate90Ccw = false, matrix = stMatrix)
                    } else {
                        postPassVerified = true
                    }
                }
            } else {
                drawStage1Oes(targetW, targetH, timeSec, cropX, cropY, rotate90Ccw = false, matrix = stMatrix)
            }
            core.swapBuffers(pSurf)
        }

        // 2. Render strictly landscape MediaCodec surface (1920x1080, rotate90Ccw = true; muxer orientationHint = 90)
        if (isRecording) {
            encoderEglSurface?.let { eSurf ->
                core.makeCurrent(eSurf)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                if (encoderFirstTimestampNs < 0L) {
                    encoderFirstTimestampNs = if (frameTsNs > 0L) frameTsNs else System.nanoTime()
                }
                val ptsNs = if (frameTsNs >= encoderFirstTimestampNs) frameTsNs else System.nanoTime()
                val (cropX, cropY) = computeCrop(encoderWidth, encoderHeight, rotate90Ccw = true)
                if (finalTexId != 0 && !postPassFailed) {
                    drawPostPass(encoderWidth, encoderHeight, finalTexId, cropX, cropY, rotate90Ccw = true, timeSec = timeSec, cfg = cfg)
                } else {
                    drawStage1Oes(encoderWidth, encoderHeight, timeSec, cropX, cropY, rotate90Ccw = true, matrix = stMatrix)
                }
                core.setPresentationTime(eSurf, ptsNs)
                core.swapBuffers(eSurf)
                onEncodedFrameReady?.invoke()
            }
        }
    }

    private fun computeCrop(targetWidth: Int, targetHeight: Int, rotate90Ccw: Boolean): Pair<Float, Float> {
        val srcW = if (sensorPortraitRotated) streamHeight.toFloat() else streamWidth.toFloat()
        val srcH = if (sensorPortraitRotated) streamWidth.toFloat() else streamHeight.toFloat()
        val srcAspect = (srcW / srcH.coerceAtLeast(1f)).coerceAtLeast(0.1f)

        val dstW = if (rotate90Ccw) targetHeight.toFloat() else targetWidth.toFloat()
        val dstH = if (rotate90Ccw) targetWidth.toFloat() else targetHeight.toFloat()
        val dstAspect = (dstW / dstH.coerceAtLeast(1f)).coerceAtLeast(0.1f)

        return if (dstAspect > srcAspect) {
            1f to (srcAspect / dstAspect)
        } else {
            (dstAspect / srcAspect) to 1f
        }
    }

    private fun drawStage1Oes(
        targetWidth: Int,
        targetHeight: Int,
        timeSec: Float,
        cropX: Float,
        cropY: Float,
        rotate90Ccw: Boolean,
        matrix: FloatArray
    ) {
        GLES20.glViewport(0, 0, targetWidth, targetHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        if (uTextureLoc >= 0) GLES20.glUniform1i(uTextureLoc, 0)

        val eisOn = gpuConfig.gyroEis
        val eisZoom = if (eisOn) 0.92f else 1.0f
        val eisOx = if (eisOn) eisOffsetX else 0f
        val eisOy = if (eisOn) eisOffsetY else 0f
        val eisRoll = if (eisOn) eisRollRad else 0f

        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, matrix, 0)
        GLES20.glUniform2f(uCropScaleLoc, cropX, cropY)
        GLES20.glUniform1f(uFlipXLoc, if (shouldFlipX) 1f else 0f)
        GLES20.glUniform1f(uRotate90CcwLoc, if (rotate90Ccw) 1f else 0f)
        if (uEisOffsetLoc >= 0) GLES20.glUniform2f(uEisOffsetLoc, eisOx, eisOy)
        if (uEisRollLoc >= 0) GLES20.glUniform1f(uEisRollLoc, eisRoll)
        if (uEisZoomLoc >= 0) GLES20.glUniform1f(uEisZoomLoc, eisZoom)
        GLES20.glUniform1i(uFilterIdLoc, activeFilterId)
        GLES20.glUniform1f(uIntensityLoc, filterIntensity)
        GLES20.glUniform1f(uTimeLoc, timeSec)
        GLES20.glUniform2f(uTexelSizeLoc, 1f / targetWidth.coerceAtLeast(1), 1f / targetHeight.coerceAtLeast(1))

        drawQuadAttribs(aPositionLoc, aTexCoordLoc)
    }

    private fun drawTemporalPass(
        targetWidth: Int,
        targetHeight: Int,
        curTex: Int,
        prevTex: Int,
        strength: Float,
        hasHistory: Boolean
    ) {
        GLES20.glViewport(0, 0, targetWidth, targetHeight)
        GLES20.glUseProgram(temporalProgramId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, curTex)
        if (tSceneTexLoc >= 0) GLES20.glUniform1i(tSceneTexLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
        if (tPrevTexLoc >= 0) GLES20.glUniform1i(tPrevTexLoc, 1)

        GLES20.glUniform2f(tCropLoc, 1f, 1f)
        GLES20.glUniform1f(tRotLoc, 0f)
        GLES20.glUniform1f(tStrengthLoc, strength.coerceIn(0f, 1f))
        GLES20.glUniform1f(tHasHistoryLoc, if (hasHistory) 1f else 0f)
        GLES20.glUniform2f(tTexelSizeLoc, 1f / targetWidth.coerceAtLeast(1), 1f / targetHeight.coerceAtLeast(1))

        drawQuadAttribs(tPosLoc, tTexLoc)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun drawPostPass(
        targetWidth: Int,
        targetHeight: Int,
        sourceTex: Int,
        cropX: Float,
        cropY: Float,
        rotate90Ccw: Boolean,
        timeSec: Float,
        cfg: GpuEnhanceConfig
    ) {
        GLES20.glViewport(0, 0, targetWidth, targetHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        GLES20.glUseProgram(postProgramId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sourceTex)
        if (pSceneTexLoc >= 0) GLES20.glUniform1i(pSceneTexLoc, 0)

        // CRITICAL: ALWAYS bind sampler3D uLutTex to unit 1 (real LUT or 1x1x1 dummy).
        // Leaving sampler3D on unit 0 alongside sampler2D uSceneTex triggers GL_INVALID_OPERATION
        // and renders pure black on ARM Mali-G57 (v1.r54p1).
        val useLut = hasLutUploaded && lutTextureId != 0
        val boundLutId = if (useLut) lutTextureId else dummyLutTexId
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, boundLutId)
        if (pLutTexLoc >= 0) GLES20.glUniform1i(pLutTexLoc, 1)

        GLES20.glUniform2f(pCropLoc, cropX, cropY)
        GLES20.glUniform1f(pRotLoc, if (rotate90Ccw) 1f else 0f)
        GLES20.glUniform2f(pTexelSizeLoc, 1f / fboWidth.coerceAtLeast(1), 1f / fboHeight.coerceAtLeast(1))
        GLES20.glUniform1f(pCasLoc, cfg.casSharpness.coerceIn(0f, 1f))
        GLES20.glUniform1f(pShadowLiftLoc, cfg.shadowLift.coerceIn(0f, 1f))
        GLES20.glUniform1f(pDebandLoc, if (cfg.debanding) 1f else 0f)
        GLES20.glUniform1f(pLutIntLoc, cfg.lutIntensity.coerceIn(0f, 1f))
        GLES20.glUniform1f(pHasLutLoc, if (useLut) 1f else 0f)
        GLES20.glUniform1f(pTimeLoc, timeSec)

        drawQuadAttribs(pPosLoc, pTexLoc)

        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun drawQuadAttribs(posLoc: Int, texLoc: Int) {
        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

        quadTexCoords.position(0)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun ensureFbos(width: Int, height: Int, needHistory: Boolean) {
        if (width != fboWidth || height != fboHeight) {
            releaseFbos()
            val (f, t) = createFboWithTexture(width, height)
            sceneFbo = f
            sceneTex = t
            fboWidth = width
            fboHeight = height
            hasValidHistory = false
        } else if (sceneFbo == 0) {
            val (f, t) = createFboWithTexture(width, height)
            sceneFbo = f
            sceneTex = t
        }
        if (needHistory && histFboA == 0) {
            val (fa, ta) = createFboWithTexture(width, height)
            val (fb, tb) = createFboWithTexture(width, height)
            histFboA = fa
            histTexA = ta
            histFboB = fb
            histTexB = tb
            histReadIsA = true
            hasValidHistory = false
        }
    }

    private fun createFboWithTexture(width: Int, height: Int): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val tex = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            width,
            height,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            null
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val fboIds = IntArray(1)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        val fbo = fboIds[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            tex,
            0
        )
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            GLES20.glDeleteTextures(1, intArrayOf(tex), 0)
            return 0 to 0
        }
        return fbo to tex
    }

    private fun uploadLut3D(rgbFloats: FloatArray, size: Int) {
        val count = size * size * size
        if (rgbFloats.size < count * 3) return
        val rgbaBytes = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            val r = (rgbFloats[i * 3].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
            val g = (rgbFloats[i * 3 + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
            val b = (rgbFloats[i * 3 + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
            rgbaBytes.put(r)
            rgbaBytes.put(g)
            rgbaBytes.put(b)
            rgbaBytes.put(255.toByte())
        }
        rgbaBytes.position(0)

        if (lutTextureId == 0) {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            lutTextureId = ids[0]
        }
        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES20.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGBA8,
            size,
            size,
            size,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            rgbaBytes
        )
        GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        hasLutUploaded = true
    }

    private fun releaseFbos() {
        val fbos = intArrayOf(sceneFbo, histFboA, histFboB).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES20.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(sceneTex, histTexA, histTexB).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES20.glDeleteTextures(texs.size, texs, 0)
        sceneFbo = 0; sceneTex = 0
        histFboA = 0; histTexA = 0
        histFboB = 0; histTexB = 0
        fboWidth = 0; fboHeight = 0
        hasValidHistory = false
    }

    fun release() {
        released = true
        isRecording = false
        val handler = glHandler
        if (handler != null) {
            val latch = CountDownLatch(1)
            handler.post {
                runCatching {
                    cameraInputSurface?.release()
                    cameraInputSurface = null
                    cameraSurfaceTexture?.setOnFrameAvailableListener(null)
                    cameraSurfaceTexture?.release()
                    cameraSurfaceTexture = null

                    releaseFbos()
                    if (lutTextureId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0)
                        lutTextureId = 0
                        hasLutUploaded = false
                    }
                    if (dummyLutTexId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(dummyLutTexId), 0)
                        dummyLutTexId = 0
                    }
                    if (oesTextureId >= 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
                        oesTextureId = -1
                    }
                    if (programId != 0) {
                        GLES20.glDeleteProgram(programId)
                        programId = 0
                    }
                    if (temporalProgramId != 0) {
                        GLES20.glDeleteProgram(temporalProgramId)
                        temporalProgramId = 0
                    }
                    if (postProgramId != 0) {
                        GLES20.glDeleteProgram(postProgramId)
                        postProgramId = 0
                    }
                    val core = eglCore
                    if (core != null) {
                        core.releaseSurface(previewEglSurface)
                        core.releaseSurface(encoderEglSurface)
                        core.releaseSurface(dummySurface)
                        previewEglSurface = null
                        encoderEglSurface = null
                        dummySurface = null
                        core.release()
                        eglCore = null
                    }
                }
                latch.countDown()
            }
            latch.await(3, TimeUnit.SECONDS)
        }
        glThread?.quitSafely()
        glThread = null
        glHandler = null
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            error("GL link failed: $log")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("GL shader compile failed: $log")
        }
        return shader
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }
}
