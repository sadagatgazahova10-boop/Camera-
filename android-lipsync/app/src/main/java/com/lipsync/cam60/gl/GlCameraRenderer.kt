package com.lipsync.cam60.gl

import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import com.lipsync.cam60.model.GlFilter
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
 */
class GlCameraRenderer(
    private val onGlInfo: (version: String, renderer: String) -> Unit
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

    private var oesTextureId: Int = -1
    private var cameraSurfaceTexture: SurfaceTexture? = null
    private var cameraInputSurface: Surface? = null

    private var programId: Int = 0
    private var aPositionLoc: Int = -1
    private var aTexCoordLoc: Int = -1
    private var uTexMatrixLoc: Int = -1
    private var uCropScaleLoc: Int = -1
    private var uFlipXLoc: Int = -1
    private var uRotate90CcwLoc: Int = -1
    private var uFilterIdLoc: Int = -1
    private var uIntensityLoc: Int = -1
    private var uTimeLoc: Int = -1
    private var uTexelSizeLoc: Int = -1

    private val stMatrix = FloatArray(16)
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

                val useEs3 = core.glVersionMajor >= 3
                programId = buildProgram(
                    if (useEs3) ShaderLibrary.VERTEX_ES3 else ShaderLibrary.VERTEX_ES2,
                    if (useEs3) ShaderLibrary.FRAGMENT_ES3 else ShaderLibrary.FRAGMENT_ES2
                )
                aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
                aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
                uTexMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
                uCropScaleLoc = GLES20.glGetUniformLocation(programId, "uCropScale")
                uFlipXLoc = GLES20.glGetUniformLocation(programId, "uFlipX")
                uRotate90CcwLoc = GLES20.glGetUniformLocation(programId, "uRotate90Ccw")
                uFilterIdLoc = GLES20.glGetUniformLocation(programId, "uFilterId")
                uIntensityLoc = GLES20.glGetUniformLocation(programId, "uIntensity")
                uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")
                uTexelSizeLoc = GLES20.glGetUniformLocation(programId, "uTexelSize")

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

    fun setCameraBufferSize(width: Int, height: Int) {
        streamWidth = width
        streamHeight = height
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

    fun updateOrientationAndMirror(flipX: Boolean, isPortraitRotated: Boolean = true) {
        shouldFlipX = flipX
        sensorPortraitRotated = isPortraitRotated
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

        val frameTsNs = st.timestamp
        val timeSec = (SystemClock.elapsedRealtime() - startTimeMs) / 1000f

        // 1. Render upright portrait preview surface (rotate90Ccw = false)
        previewEglSurface?.let { pSurf ->
            core.makeCurrent(pSurf)
            val (pw, ph) = core.querySurfaceSize(pSurf)
            val targetW = if (pw > 0) pw else previewWidth
            val targetH = if (ph > 0) ph else previewHeight
            drawQuad(targetW, targetH, timeSec, rotate90Ccw = false)
            core.swapBuffers(pSurf)
        }

        // 2. Render strictly landscape MediaCodec surface (1920x1080, rotate90Ccw = true; muxer orientationHint = 90)
        if (isRecording) {
            encoderEglSurface?.let { eSurf ->
                core.makeCurrent(eSurf)
                if (encoderFirstTimestampNs < 0L) {
                    encoderFirstTimestampNs = if (frameTsNs > 0L) frameTsNs else System.nanoTime()
                }
                val ptsNs = if (frameTsNs >= encoderFirstTimestampNs) frameTsNs else System.nanoTime()
                drawQuad(encoderWidth, encoderHeight, timeSec, rotate90Ccw = true)
                core.setPresentationTime(eSurf, ptsNs)
                core.swapBuffers(eSurf)
                onEncodedFrameReady?.invoke()
            }
        }
    }

    private fun drawQuad(targetWidth: Int, targetHeight: Int, timeSec: Float, rotate90Ccw: Boolean) {
        GLES20.glViewport(0, 0, targetWidth, targetHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        GLES20.glUseProgram(programId)

        // Upright source aspect ratio vs effective upright destination aspect ratio
        val srcW = if (sensorPortraitRotated) streamHeight.toFloat() else streamWidth.toFloat()
        val srcH = if (sensorPortraitRotated) streamWidth.toFloat() else streamHeight.toFloat()
        val srcAspect = (srcW / srcH.coerceAtLeast(1f)).coerceAtLeast(0.1f)

        val dstW = if (rotate90Ccw) targetHeight.toFloat() else targetWidth.toFloat()
        val dstH = if (rotate90Ccw) targetWidth.toFloat() else targetHeight.toFloat()
        val dstAspect = (dstW / dstH.coerceAtLeast(1f)).coerceAtLeast(0.1f)

        val cropX: Float
        val cropY: Float
        if (dstAspect > srcAspect) {
            cropX = 1f
            cropY = srcAspect / dstAspect
        } else {
            cropX = dstAspect / srcAspect
            cropY = 1f
        }

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uCropScaleLoc, cropX, cropY)
        GLES20.glUniform1f(uFlipXLoc, if (shouldFlipX) 1f else 0f)
        GLES20.glUniform1f(uRotate90CcwLoc, if (rotate90Ccw) 1f else 0f)
        GLES20.glUniform1i(uFilterIdLoc, activeFilterId)
        GLES20.glUniform1f(uIntensityLoc, filterIntensity)
        GLES20.glUniform1f(uTimeLoc, timeSec)
        GLES20.glUniform2f(uTexelSizeLoc, 1f / targetWidth.coerceAtLeast(1), 1f / targetHeight.coerceAtLeast(1))

        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

        quadTexCoords.position(0)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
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

                    if (oesTextureId >= 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
                        oesTextureId = -1
                    }
                    if (programId != 0) {
                        GLES20.glDeleteProgram(programId)
                        programId = 0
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
