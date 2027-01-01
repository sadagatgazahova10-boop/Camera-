package com.lipsync.cam60.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import com.lipsync.cam60.gl.GlCameraRenderer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.CameraDeviceReport
import com.lipsync.cam60.model.Cla6HalConfig
import com.lipsync.cam60.model.FpsMetrics
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.HalDiagnosticState
import com.lipsync.cam60.model.HalTagStatus
import com.lipsync.cam60.model.HfpsProfileId
import com.lipsync.cam60.model.IspTelemetry
import com.lipsync.cam60.model.ProbeAttemptRecord
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.VideoResolution
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * Production Camera2 engine tuned for TECNO Camon 30S Pro (TECNO-CLA6, Android 16 / API 36, mt6789):
 * - ALL stream surfaces, SurfaceTexture buffers, and MediaCodec sizes are strictly landscape
 *   (1920x1080 for 1080p, 1280x720 for 720p). Portrait 9:16 is handled only via GL matrix / orientationHint.
 * - Uses SessionConfiguration(SESSION_REGULAR, outputConfigs, executor, callback) with TEMPLATE_RECORD
 *   sessionParameters (hfpsMode=1, autoFPSMode=0, recordState=0/1, optional streamVipFlip=0, Range(60,60)).
 * - Automatically disables VIDEO_STABILIZATION_MODE and LENS_OPTICAL_STABILIZATION_MODE and sets StreamUseCase=0.
 * - Runs HfpsSessionProbe (A -> B -> C -> D -> E), caches winning profile, and logs every step under tag "LipSync60".
 */
class Camera2Engine(
    private val context: Context,
    private val onFpsUpdate: (FpsMetrics) -> Unit,
    private val onTelemetryUpdate: (IspTelemetry) -> Unit,
    private val onFpsDropWarning: (String?) -> Unit,
    private val onHalUpdate: (HalDiagnosticState) -> Unit,
    private val onCameraCapabilities: (hasFlash: Boolean, maxZoom: Float, expMin: Int, expMax: Int, expStep: Float) -> Unit,
    private val onError: (String) -> Unit,
    private val onReadyChanged: (Boolean) -> Unit
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraExecutor: Executor? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var currentCharacteristics: CameraCharacteristics? = null
    private var currentCameraId: String = "1"
    private var isOpeningCamera = false

    private var previewViewSurface: Surface? = null
    private var previewViewWidth: Int = 1080
    private var previewViewHeight: Int = 1920
    private var isProbing: Boolean = false
    private var lastSurfaceWidth: Int = 0
    private var lastSurfaceHeight: Int = 0

    private val glRenderer = GlCameraRenderer { ver, ren ->
        glVersionText = ver
        glRendererText = ren
        emitHalState()
    }

    private var jpegReader: ImageReader? = null
    private var probePrivateReader: ImageReader? = null
    private var probeYuvReader: ImageReader? = null
    private val videoRecorder = MediaCodecVideoRecorder(context)
    private var directEncoderSurface: Surface? = null

    private val fpsMeter = FpsMeter()
    private var lastFpsEmitMs = 0L

    // Active configuration
    private var isFront: Boolean = true
    private var resolution: VideoResolution = VideoResolution.HD_1080
    private var targetFps: Int = 60
    private var pipeline: RenderPipeline = RenderPipeline.GL
    private var torchEnabled: Boolean = false
    private var mirrorFront: Boolean = true
    private var activeFilter: GlFilter = GlFilter.ORIGINAL
    private var filterIntensity: Float = 0.8f
    private var zoomRatio: Float = 1.0f
    private var exposureIndex: Int = 0
    private var aeAfLocked: Boolean = false
    private var isRecordingState: Boolean = false
    private var photoModeActive: Boolean = false
    private var lipSyncModeActive: Boolean = true
    private var slowMo120Active: Boolean = false
    private var halConfig: Cla6HalConfig = Cla6HalConfig()
    private var activeVendorStatus: Map<String, String> = emptyMap()
    private var activeReqKeyNames: Set<String> = emptySet()
    private var activeSesKeyNames: Set<String> = emptySet()
    private var activeStreamSize: Size = Size(1920, 1080)
    private var sessionFallbackTo30: Boolean = false
    private var activeProfile: HfpsSessionProbe.ProfileSpec? = null
    private var sensorOrientation: Int = 270
    private var pendingPhotoCallback: ((Uri?, String?) -> Unit)? = null
    private var sessionGeneration: Int = 0
    private var lastFpsDropWarning: String? = null

    // Diagnostics
    private var cachedReports: List<CameraDeviceReport> = emptyList()
    private var hfpsStatus = HalTagStatus.UNKNOWN
    private var autoFpsStatus = HalTagStatus.UNKNOWN
    private var recordStateStatus = HalTagStatus.UNKNOWN
    private var vipFlipStatus = HalTagStatus.UNKNOWN
    private var lastHalMessage = "Инициализация…"
    private var glVersionText = "—"
    private var glRendererText = "—"
    private val eventLogs = ArrayDeque<String>(60)
    private val probeHistory = mutableListOf<ProbeAttemptRecord>()

    private var activeRepeatingBuilder: CaptureRequest.Builder? = null

    fun startThreadAndInspect() {
        if (cameraThread == null) {
            val thread = HandlerThread("LipSyncCamera2").apply { start() }
            cameraThread = thread
            val handler = Handler(thread.looper)
            cameraHandler = handler
            cameraExecutor = Executor { runnable -> handler.post(runnable) }
        }
        cachedReports = HalInspector.inspectAllCameras(cameraManager)
        addLog("Камер: ${cachedReports.size} (${cachedReports.joinToString { "ID${it.cameraId}:${it.hardwareLevel}" }})")
        emitHalState()
    }

    fun setPreviewSurface(surface: Surface?, width: Int, height: Int) {
        val surfaceChanged = surface !== previewViewSurface || width != lastSurfaceWidth || height != lastSurfaceHeight
        previewViewSurface = surface
        previewViewWidth = width.coerceAtLeast(1)
        previewViewHeight = height.coerceAtLeast(1)
        lastSurfaceWidth = width
        lastSurfaceHeight = height
        if (pipeline == RenderPipeline.GL) {
            glRenderer.setPreviewSurface(surface, width, height)
        }
        if (surface != null && surfaceChanged && cameraDevice != null && captureSession == null && !isProbing) {
            cameraHandler?.post {
                if (cameraDevice != null && captureSession == null && !isProbing) {
                    startProbeSequence()
                }
            }
        }
    }

    fun openCamera(front: Boolean = isFront) {
        isFront = front
        startThreadAndInspect()
        val targetId = resolveCameraId(front)
        if (targetId == null) {
            onError("Камера не найдена")
            return
        }
        cameraHandler?.post {
            if (isOpeningCamera) return@post
            closeCameraInternal(releaseGl = false)
            openCameraInternal(targetId)
        }
    }

    private fun resolveCameraId(front: Boolean): String? {
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())
        val preferred = if (front) "1" else "0"
        if (ids.contains(preferred)) {
            val facing = runCatching {
                cameraManager.getCameraCharacteristics(preferred).get(CameraCharacteristics.LENS_FACING)
            }.getOrNull()
            if ((front && facing == CameraCharacteristics.LENS_FACING_FRONT) ||
                (!front && facing == CameraCharacteristics.LENS_FACING_BACK)
            ) {
                return preferred
            }
        }
        val desiredFacing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        return ids.firstOrNull { id ->
            runCatching {
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
            }.getOrDefault(false)
        } ?: ids.firstOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal(cameraId: String) {
        isOpeningCamera = true
        currentCameraId = cameraId
        sessionFallbackTo30 = false
        activeProfile = null
        fpsMeter.reset()
        onReadyChanged(false)

        val chars = runCatching { cameraManager.getCameraCharacteristics(cameraId) }.getOrNull()
        if (chars == null) {
            isOpeningCamera = false
            onError("Не удалось прочитать характеристики Device $cameraId")
            return
        }
        currentCharacteristics = chars
        activeReqKeyNames = Cla6VendorKeys.availableRequestKeyNames(chars)
        activeSesKeyNames = Cla6VendorKeys.availableSessionKeyNames(chars)
        sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: if (isFront) 270 else 90
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val maxZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
        } else {
            chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
        }
        val expRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-12, 12)
        val expStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.33f
        exposureIndex = exposureIndex.coerceIn(expRange.lower, expRange.upper)
        zoomRatio = zoomRatio.coerceIn(1f, maxZoom)
        onCameraCapabilities(hasFlash, maxZoom, expRange.lower, expRange.upper, expStep)
        updateGlMirrorState()

        addLog("Открытие Device $cameraId (${if (isFront) "FRONT" else "BACK"}, flash=$hasFlash, orient=$sensorOrientation°)")

        runCatching {
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    isOpeningCamera = false
                    cameraDevice = camera
                    addLog("Device $cameraId открыт")
                    startProbeSequence()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    isOpeningCamera = false
                    addLog("Device $cameraId отключён")
                    camera.close()
                    cameraDevice = null
                    onReadyChanged(false)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    isOpeningCamera = false
                    val msg = "Ошибка Device $cameraId (код $error)"
                    addLog(msg, isError = true)
                    camera.close()
                    cameraDevice = null
                    onReadyChanged(false)
                    this@Camera2Engine.onError(msg)
                }
            }, cameraHandler)
        }.onFailure { t ->
            isOpeningCamera = false
            val msg = "openCamera failed: ${t.message}"
            addLog(msg, isError = true)
            onError(msg)
        }
    }

    /**
     * Always picks strictly landscape dimensions: 1920x1080 (for 1080p) or 1280x720 (for 720p).
     */
    private fun chooseLandscapeStreamSize(chars: CameraCharacteristics, desired: VideoResolution): Size {
        val target = desired.landscapeSize() // strictly 1920x1080 or 1280x720
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return target
        val sizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        if (sizes.isEmpty()) return target
        sizes.firstOrNull { it.width == target.width && it.height == target.height }?.let { return it }
        val targetRatio = target.width.toFloat() / target.height.toFloat()
        return sizes
            .filter { it.width >= it.height && it.width >= 640 }
            .minByOrNull { s ->
                val ratioDiff = kotlin.math.abs(s.width.toFloat() / s.height.toFloat() - targetRatio)
                val areaDiff = kotlin.math.abs(s.width * s.height - target.width * target.height) / 1_000_000f
                ratioDiff * 4f + areaDiff
            } ?: target
    }

    private fun chooseJpegSize(chars: CameraCharacteristics): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return Size(1920, 1080)
        val sizes = map.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
        if (halConfig.remosaic50MpEnabled) {
            // Try 50 MP (8160x6120) if present in available HD stream configs or standard JPEG sizes
            sizes.filter { it.width >= 6000 }.maxByOrNull { it.width * it.height }?.let { return it }
            return sizes.maxByOrNull { it.width * it.height } ?: Size(4080, 3060)
        }
        return sizes
            .filter { it.width >= it.height && it.width <= 4096 && it.height <= 3072 }
            .maxByOrNull { it.width * it.height } ?: Size(1920, 1080)
    }

    private fun startProbeSequence() {
        val chars = currentCharacteristics ?: return
        val streamSize = chooseLandscapeStreamSize(chars, resolution)
        activeStreamSize = streamSize
        val wants60 = targetFps >= 55 && !photoModeActive

        // Always allow probe profiles A/B/C to supply a properly sized 1920x1080 PRIVATE/VIDEO_ENCODE surface
        val hasEncoderSlot = true
        val plan = HfpsSessionProbe.buildProbePlan(
            cameraId = currentCameraId,
            pipeline = pipeline,
            width = streamSize.width,
            height = streamSize.height,
            wants60 = wants60,
            characteristics = chars,
            hasEncoderSurface = hasEncoderSlot
        )

        val gen = ++sessionGeneration
        isProbing = true
        addLog("Запуск HfpsSessionProbe (${plan.joinToString("→") { it.id.title }}) ${streamSize.width}×${streamSize.height} ${pipeline.shortLabel}")
        tryNextProfile(plan, index = 0, gen = gen, streamSize = streamSize)
    }

    private fun tryNextProfile(
        plan: List<HfpsSessionProbe.ProfileSpec>,
        index: Int,
        gen: Int,
        streamSize: Size
    ) {
        if (gen != sessionGeneration) return
        val device = cameraDevice ?: run {
            isProbing = false
            return
        }
        val chars = currentCharacteristics ?: run {
            isProbing = false
            return
        }
        val handler = cameraHandler ?: run {
            isProbing = false
            return
        }
        val executor = cameraExecutor ?: run {
            isProbing = false
            return
        }

        if (index >= plan.size) {
            isProbing = false
            lastHalMessage = "Все профили A–E отклонены HAL"
            addLog(lastHalMessage, isError = true)
            emitHalState()
            onError("Ошибка конфигурации сессии Camera2")
            return
        }

        val spec = plan[index]
        closeSessionAndProbeReaders()
        fpsMeter.reset()
        activeProfile = spec

        val allOutputSurfaces = mutableListOf<Surface>()
        val repeatingTargets = mutableListOf<Surface>()

        // 1. Primary preview stream (strictly landscape 1920x1080 or 1280x720)
        if (pipeline == RenderPipeline.GL) {
            val oesSurface = glRenderer.initialize(streamSize.width, streamSize.height)
            previewViewSurface?.let { glRenderer.setPreviewSurface(it, previewViewWidth, previewViewHeight) }
            if (oesSurface == null) {
                HfpsSessionProbe.recordAttempt(probeHistory, spec.id, false, "GL SurfaceTexture null", "—")
                tryNextProfile(plan, index + 1, gen, streamSize)
                return
            }
            allOutputSurfaces += oesSurface
            repeatingTargets += oesSurface
            glRenderer.updateFilter(activeFilter, filterIntensity)
            updateGlMirrorState()
        } else {
            val pSurf = previewViewSurface
            if (pSurf == null || !pSurf.isValid) {
                isProbing = false
                return
            }
            allOutputSurfaces += pSurf
            repeatingTargets += pSurf
        }

        // 2. Video encoder stream (0x22 IMPLEMENTATION_DEFINED, VIDEO_ENCODE usage, strictly landscape)
        if (photoModeActive) {
            val jSize = chooseJpegSize(chars)
            jpegReader = ImageReader.newInstance(jSize.width, jSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader ->
                    reader.acquireLatestImage()?.let { handleCapturedJpeg(it) }
                }, handler)
            }
            allOutputSurfaces += jpegReader!!.surface
        } else if (spec.includeEncoderSurface) {
            val realEnc = directEncoderSurface?.takeIf { it.isValid }
            if (realEnc != null && pipeline == RenderPipeline.DIRECT) {
                allOutputSurfaces += realEnc
                repeatingTargets += realEnc
            } else {
                // Sized 1920x1080 PRIVATE surface matching stock Stream[5] (0x22, VIDEO_ENCODE)
                val privateReader = runCatching {
                    ImageReader.newInstance(
                        streamSize.width,
                        streamSize.height,
                        ImageFormat.PRIVATE,
                        3,
                        HardwareBuffer.USAGE_VIDEO_ENCODE
                    )
                }.getOrElse {
                    ImageReader.newInstance(streamSize.width, streamSize.height, ImageFormat.PRIVATE, 3)
                }
                privateReader.setOnImageAvailableListener({ r ->
                    runCatching { r.acquireLatestImage()?.close() }
                }, handler)
                probePrivateReader = privateReader
                allOutputSurfaces += privateReader.surface
            }
        }

        // 3. Optional YUV_420_888 stream (Profile B — exact replica of stock com.transsion.camera Stream[7])
        if (!photoModeActive && spec.includeYuvStream) {
            val yuvReader = ImageReader.newInstance(streamSize.width, streamSize.height, ImageFormat.YUV_420_888, 2)
            yuvReader.setOnImageAvailableListener({ r ->
                runCatching { r.acquireLatestImage()?.close() }
            }, handler)
            probeYuvReader = yuvReader
            allOutputSurfaces += yuvReader.surface
        }

        // Build OutputConfigurations with StreamUseCase = 0 (DEFAULT)
        val outputConfigs = allOutputSurfaces.map { surface ->
            OutputConfiguration(surface).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching {
                        setStreamUseCase(CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_DEFAULT.toLong())
                    }
                }
            }
        }

        val template = if (photoModeActive) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD
        val paramsBuilder = runCatching { device.createCaptureRequest(template) }.getOrNull()
        val keySummary = if (paramsBuilder != null) {
            configureRequestBuilder(
                builder = paramsBuilder,
                chars = chars,
                spec = spec,
                recordingFlag = isRecordingState,
                updateDiagnostics = true,
                isSessionParams = true
            )
        } else {
            "paramsBuilder=null"
        }

        val sessionConfig = SessionConfiguration(
            SessionConfiguration.SESSION_REGULAR,
            outputConfigs,
            executor,
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (gen != sessionGeneration || cameraDevice !== device) {
                        runCatching { session.close() }
                        return
                    }
                    isProbing = false
                    captureSession = session
                    sessionFallbackTo30 = spec.id == HfpsProfileId.E_FALLBACK_30 && targetFps >= 55 && !photoModeActive
                    if (spec.targetFps >= 55) {
                        HfpsSessionProbe.rememberWinningProfile(
                            currentCameraId, pipeline, streamSize.width, streamSize.height, spec.id
                        )
                    }
                    HfpsSessionProbe.recordAttempt(
                        probeHistory,
                        spec.id,
                        succeeded = true,
                        detail = "onConfigured ${streamSize.width}×${streamSize.height} streams=${allOutputSurfaces.size}",
                        keySummary = keySummary
                    )
                    lastHalMessage = if (sessionFallbackTo30) {
                        "Fallback 30 fps (A–D отклонены)"
                    } else {
                        "Профиль ${spec.id.title} (${spec.id.summary}) • ${streamSize.width}×${streamSize.height}"
                    }
                    addLog(lastHalMessage)
                    startRepeating(session, repeatingTargets, spec)
                    emitHalState()
                    onReadyChanged(true)
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    if (gen != sessionGeneration) return
                    runCatching { session.close() }
                    HfpsSessionProbe.recordAttempt(
                        probeHistory,
                        spec.id,
                        succeeded = false,
                        detail = "onConfigureFailed (${streamSize.width}×${streamSize.height}, streams=${allOutputSurfaces.size})",
                        keySummary = keySummary
                    )
                    emitHalState()
                    tryNextProfile(plan, index + 1, gen, streamSize)
                }
            }
        )

        if (paramsBuilder != null) {
            runCatching { sessionConfig.sessionParameters = paramsBuilder.build() }
                .onFailure { t -> addLog("sessionParameters build err: ${t.message}", isError = true) }
        }

        runCatching {
            device.createCaptureSession(sessionConfig)
        }.onFailure { t ->
            if (gen != sessionGeneration) return@onFailure
            HfpsSessionProbe.recordAttempt(
                probeHistory,
                spec.id,
                succeeded = false,
                detail = "${t.javaClass.simpleName}: ${t.message}",
                keySummary = keySummary
            )
            emitHalState()
            tryNextProfile(plan, index + 1, gen, streamSize)
        }
    }

    private fun startRepeating(
        session: CameraCaptureSession,
        targets: List<Surface>,
        spec: HfpsSessionProbe.ProfileSpec
    ) {
        val device = cameraDevice ?: return
        val chars = currentCharacteristics ?: return
        val template = if (photoModeActive) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD
        val builder = runCatching { device.createCaptureRequest(template) }.getOrNull() ?: return

        targets.forEach { s ->
            if (s.isValid && s !== jpegReader?.surface) {
                builder.addTarget(s)
            }
        }
        configureRequestBuilder(
            builder = builder,
            chars = chars,
            spec = spec,
            recordingFlag = isRecordingState,
            updateDiagnostics = false,
            isSessionParams = false
        )
        activeRepeatingBuilder = builder

        runCatching {
            session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
        }.onFailure { t ->
            addLog("setRepeatingRequest err: ${t.message}", isError = true)
        }
    }

    private fun configureRequestBuilder(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        spec: HfpsSessionProbe.ProfileSpec,
        recordingFlag: Boolean,
        updateDiagnostics: Boolean,
        isSessionParams: Boolean
    ): String {
        val availableRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val has120AeRange = availableRanges?.any { it.lower == 120 && it.upper == 120 } == true
        // SMVR 120 fps is strictly 720p-only and only when HAL advertises [120, 120] AE range.
        val wants120 = slowMo120Active && !photoModeActive && resolution == VideoResolution.HD_720 && targetFps >= 100 && has120AeRange
        val wants60 = !wants120 && spec.targetFps >= 55 && !photoModeActive
        val fpsRange = when {
            wants120 -> Range(120, 120)
            wants60 -> Range(60, 60)
            else -> {
                availableRanges?.firstOrNull { it.lower == 30 && it.upper == 30 }
                    ?: availableRanges?.maxByOrNull { it.upper }
                    ?: Range(30, 30)
            }
        }

        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        builder.set(
            CaptureRequest.CONTROL_AF_MODE,
            if (aeAfLocked) CaptureRequest.CONTROL_AF_MODE_AUTO
            else if (photoModeActive) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
        )
        builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
        val hasHwFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val torchActive = (torchEnabled || halConfig.torchDutyPercent > 0 || halConfig.flashLuminanceValue > 0) && hasHwFlash
        builder.set(
            CaptureRequest.FLASH_MODE,
            if (torchActive) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
        )

        // Force all stabilization OFF (Device 1 has no EIS on 60 fps)
        runCatching {
            builder.set(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )
        }
        runCatching {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }

        // Zoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio) }
        } else {
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null && zoomRatio > 1.01f) {
                val cropW = (activeArray.width() / zoomRatio).toInt()
                val cropH = (activeArray.height() / zoomRatio).toInt()
                val left = (activeArray.width() - cropW) / 2
                val top = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }

        // CRITICAL: Proven 60 fps baseline vendor keys
        val hfpsReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_HFPS_MODE, if (wants60) 1 else 0, spec.keyValueType
        )
        val autoFpsReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_AUTO_FPS_MODE, 0, spec.keyValueType
        )
        val recStateReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_RECORD_STATE, if (recordingFlag) 1 else 0, spec.keyValueType
        )
        val vipFlipReport = if (spec.includeVipFlip && VendorKeys.hasRequestKey(chars, VendorKeys.KEY_STREAM_VIP_FLIP)) {
            VendorKeys.setIntVendorKey(builder, chars, VendorKeys.KEY_STREAM_VIP_FLIP, 0, spec.keyValueType)
        } else {
            null
        }

        // Extended TECNO-CLA6 vendor keys (Section A/B/C; safely guarded per camera)
        val extraReports = Cla6VendorKeys.applyConfig(
            builder = builder,
            chars = chars,
            cameraId = currentCameraId,
            config = halConfig,
            isFront = isFront,
            isLipSyncMode = lipSyncModeActive,
            isSlowMo120 = wants120,
            isPhotoMode = photoModeActive,
            isSessionParams = isSessionParams
        )
        if (!isSessionParams || activeVendorStatus.isEmpty()) {
            activeVendorStatus = extraReports
        }

        if (updateDiagnostics) {
            hfpsStatus = mapApplyResult(hfpsReport.result)
            autoFpsStatus = mapApplyResult(autoFpsReport.result)
            recordStateStatus = mapApplyResult(recStateReport.result)
            if (vipFlipReport != null) vipFlipStatus = mapApplyResult(vipFlipReport.result)
        }

        return buildString {
            append("ae=$fpsRange")
            append(", hfps=${hfpsReport.result}(${hfpsReport.detail})")
            append(", autoFPS=${autoFpsReport.result}")
            append(", rec=${recStateReport.result}")
            if (wants120) append(", smvr=${extraReports["smvrMode"] ?: "n/a"}")
            if (vipFlipReport != null) append(", vipFlip=${vipFlipReport.result}")
            extraReports["3dnrmode"]?.let { append(", 3dnr=$it") }
            extraReports["eyeDetection"]?.let { append(", eye=$it") }
        }
    }

    private fun mapApplyResult(res: VendorKeys.ApplyResult): HalTagStatus = when (res) {
        VendorKeys.ApplyResult.ARRAY_OK -> HalTagStatus.ACCEPTED
        VendorKeys.ApplyResult.SCALAR_OK -> HalTagStatus.FALLBACK_SCALAR
        VendorKeys.ApplyResult.UNSUPPORTED -> HalTagStatus.UNSUPPORTED
        VendorKeys.ApplyResult.FAILED -> HalTagStatus.REJECTED
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
            val aeRange = result.get(CaptureResult.CONTROL_AE_TARGET_FPS_RANGE)
            val aeText = aeRange?.let { "[${it.lower}, ${it.upper}]" }
            val metrics = fpsMeter.onFrameAndUpdate(ts, aeText)

            val now = SystemClock.elapsedRealtime()
            if (now - lastFpsEmitMs >= 260L) {
                lastFpsEmitMs = now
                currentCharacteristics?.let { chars ->
                    // Read-only ISP telemetry (Section D)
                    val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
                    val expNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
                    val lux = Cla6VendorKeys.readIntResultSafe(result, chars, Cla6VendorKeys.RES_AE_LUX_INDEX)
                    val cct = Cla6VendorKeys.readIntResultSafe(result, chars, Cla6VendorKeys.RES_AWB_CCT)
                    val colorTemp = Cla6VendorKeys.readIntResultSafe(result, chars, Cla6VendorKeys.RES_COLOR_TEMP_VALUE)
                    val bright = Cla6VendorKeys.readIntResultSafe(result, chars, Cla6VendorKeys.RES_BRIGHTNESS_VALUE)
                    val aeAvg = Cla6VendorKeys.readIntResultSafe(result, chars, Cla6VendorKeys.RES_AE_AVG_BRIGHTNESS)
                    onTelemetryUpdate(
                        IspTelemetry(
                            fps = metrics.liveFps,
                            iso = iso,
                            exposureTimeNs = expNs,
                            aeLuxIndex = lux,
                            awbCctK = cct,
                            colorTempK = colorTemp,
                            brightnessValue = bright,
                            aeAvgBrightness = aeAvg
                        )
                    )

                    if (targetFps >= 55 && !sessionFallbackTo30 && metrics.sampleCount >= 18) {
                        val hfpsEcho = VendorKeys.readIntResult(result, chars, VendorKeys.KEY_HFPS_MODE)
                        if (metrics.liveFps >= 55f) {
                            if (hfpsStatus == HalTagStatus.PARTIAL) hfpsStatus = HalTagStatus.ACCEPTED
                            if (lastFpsDropWarning != null) {
                                lastFpsDropWarning = null
                                onFpsDropWarning(null)
                            }
                        } else if (metrics.liveFps in 10f..54.5f) {
                            if (metrics.liveFps <= 36f) {
                                hfpsStatus = HalTagStatus.PARTIAL
                            }
                            if (halConfig.hasExperimentalEnabled() && !slowMo120Active) {
                                val warn = "FPS упал до ${"%.1f".format(metrics.liveFps)} из-за экспериментального ключа"
                                if (lastFpsDropWarning != warn) {
                                    lastFpsDropWarning = warn
                                    onFpsDropWarning(warn)
                                    addLog(warn, isError = true)
                                }
                            }
                            lastHalMessage = "Профиль ${activeProfile?.id?.title ?: "?"}: ${"%.1f".format(metrics.liveFps)} fps (AE=${aeText ?: "?"}, hfpsEcho=${hfpsEcho ?: "?"})"
                        }
                    }
                }
                onFpsUpdate(metrics)
                emitHalState()
            }
        }
    }

    // ---- Recording (strictly landscape MediaCodec sizes!) ----

    fun startRecording(
        audioMode: AudioMode,
        mediaProjection: MediaProjection?,
        syncOffsetMs: Int,
        onAudioLevel: (Float) -> Unit = {},
        onSilenceDetected: () -> Unit = {}
    ): Boolean {
        if (isRecordingState) return false
        val sessionFpsCap = if ((activeProfile?.targetFps ?: 60) >= 100) 120 else 60
        val effectiveFps = if (sessionFallbackTo30) 30 else targetFps.coerceAtMost(sessionFpsCap)
        val encW = activeStreamSize.width
        val encH = activeStreamSize.height
        val bitrate = when {
            resolution == VideoResolution.HD_1080 && effectiveFps >= 55 -> 18_000_000
            resolution == VideoResolution.HD_1080 -> 14_000_000
            effectiveFps >= 55 -> 10_000_000
            else -> 8_000_000
        }

        return try {
            if (pipeline == RenderPipeline.GL) {
                // GL renders upright portrait rotated 90° CCW into strictly landscape 1920x1080 MediaCodec;
                // orientationHint = 90 restores crisp upright 1080x1920 in every player / Instagram / Snapchat!
                val encSurface = videoRecorder.start(
                    width = encW,
                    height = encH,
                    fps = effectiveFps,
                    bitrateBps = bitrate,
                    orientationHintDeg = 90,
                    audioMode = audioMode,
                    mediaProjection = mediaProjection,
                    syncOffsetMs = syncOffsetMs,
                    onAudioLevel = onAudioLevel,
                    onSilenceDetected = onSilenceDetected
                )
                glRenderer.attachEncoderSurface(encSurface, encW, encH) {}
                isRecordingState = true
                updateRecordStateVendorTag(1)
                addLog("Старт GL ${encW}×${encH}@${effectiveFps}fps (hint=90°), ${audioMode.shortLabel}, sync=${syncOffsetMs}мс")
                true
            } else {
                val orientationHint = sensorOrientation % 360
                val encSurface = videoRecorder.start(
                    width = encW,
                    height = encH,
                    fps = effectiveFps,
                    bitrateBps = bitrate,
                    orientationHintDeg = orientationHint,
                    audioMode = audioMode,
                    mediaProjection = mediaProjection,
                    syncOffsetMs = syncOffsetMs,
                    onAudioLevel = onAudioLevel,
                    onSilenceDetected = onSilenceDetected
                )
                directEncoderSurface = encSurface
                isRecordingState = true
                addLog("Старт Direct ${encW}×${encH}@${effectiveFps}fps (hint=$orientationHint°), ${audioMode.shortLabel}, sync=${syncOffsetMs}мс")
                cameraHandler?.post { startProbeSequence() }
                true
            }
        } catch (t: Throwable) {
            isRecordingState = false
            videoRecorder.abort()
            directEncoderSurface = null
            onError("Не удалось начать запись: ${t.message}")
            addLog("Ошибка старта записи: ${t.message}", isError = true)
            false
        }
    }

    fun stopRecording(): MediaCodecVideoRecorder.RecordingResult? {
        if (!isRecordingState) return null
        isRecordingState = false

        if (pipeline == RenderPipeline.GL) {
            updateRecordStateVendorTag(0)
            glRenderer.detachEncoderSurface()
        } else {
            directEncoderSurface = null
            cameraHandler?.post { startProbeSequence() }
        }

        val result = videoRecorder.stopAndSaveToGallery()
        if (result != null) {
            addLog("Сохранено: ${result.displayName} • ${result.analysis.width}×${result.analysis.height} • ${"%.1f".format(result.analysis.measuredFps)} fps • ${MediaAnalyzer.formatSizeMb(result.analysis.sizeBytes)}")
        } else {
            addLog("Запись отменена или файл пуст", isError = true)
        }
        return result
    }

    private fun updateRecordStateVendorTag(value: Int) {
        val session = captureSession ?: return
        val builder = activeRepeatingBuilder ?: return
        val chars = currentCharacteristics ?: return
        val pref = activeProfile?.keyValueType ?: VendorKeys.KeyValueType.INT_ARRAY_FIRST
        cameraHandler?.post {
            VendorKeys.setIntVendorKey(builder, chars, VendorKeys.KEY_RECORD_STATE, value, pref)
            runCatching { session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler) }
        }
    }

    // ---- Photo Capture ----

    fun takePhoto(onResult: (Uri?, String?) -> Unit) {
        val session = captureSession
        val device = cameraDevice
        val reader = jpegReader
        if (session == null || device == null || reader == null) {
            onResult(null, "Камера не готова к фото")
            return
        }
        pendingPhotoCallback = onResult
        cameraHandler?.post {
            runCatching {
                val capture = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                capture.addTarget(reader.surface)
                capture.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                capture.set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                capture.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation % 360)
                capture.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
                if (torchEnabled && currentCharacteristics?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                    capture.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                }
                session.capture(capture.build(), null, cameraHandler)
            }.onFailure { t ->
                pendingPhotoCallback?.invoke(null, t.message)
                pendingPhotoCallback = null
            }
        }
    }

    private fun handleCapturedJpeg(image: android.media.Image) {
        val cb = pendingPhotoCallback
        pendingPhotoCallback = null
        try {
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val name = "LIPSYNC_IMG_$timeStamp.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LipSyncCam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                cb?.invoke(uri, null)
            } else {
                cb?.invoke(null, "Не удалось сохранить фото")
            }
        } catch (t: Throwable) {
            cb?.invoke(null, t.message)
        } finally {
            image.close()
        }
    }

    // ---- Dynamic Controls ----

    fun updateVideoConfig(
        newResolution: VideoResolution,
        newFps: Int,
        newPipeline: RenderPipeline,
        isPhotoMode: Boolean,
        isLipSyncMode: Boolean = lipSyncModeActive,
        isSlowMo120: Boolean = slowMo120Active
    ) {
        val effectiveFps = if (isSlowMo120 && newResolution == VideoResolution.HD_720) 120 else if (newFps >= 100) 60 else newFps
        val effectiveSlowMo = isSlowMo120 && newResolution == VideoResolution.HD_720 && effectiveFps >= 100
        val changed = newResolution != resolution ||
            effectiveFps != targetFps ||
            newPipeline != pipeline ||
            isPhotoMode != photoModeActive ||
            effectiveSlowMo != slowMo120Active
        resolution = newResolution
        targetFps = effectiveFps
        pipeline = newPipeline
        photoModeActive = isPhotoMode
        lipSyncModeActive = isLipSyncMode
        slowMo120Active = effectiveSlowMo
        if (changed && !isRecordingState && cameraDevice != null) {
            cameraHandler?.post { startProbeSequence() }
            emitHalState()
        }
    }

    fun updateHalConfig(newConfig: Cla6HalConfig) {
        val old = halConfig
        halConfig = newConfig
        val sessionKeyChanged = old.antiVideoMode != newConfig.antiVideoMode ||
            old.zoomEisMode != newConfig.zoomEisMode ||
            old.singleYuvNrMode != newConfig.singleYuvNrMode ||
            old.remosaic50MpEnabled != newConfig.remosaic50MpEnabled
        if (cameraDevice == null || isRecordingState) return
        if (sessionKeyChanged) {
            cameraHandler?.post { startProbeSequence() }
        } else {
            applyRepeatingParam { builder, chars ->
                val hasHwFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val torchActive = (torchEnabled || newConfig.torchDutyPercent > 0 || newConfig.flashLuminanceValue > 0) && hasHwFlash
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    if (torchActive) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                )
                activeVendorStatus = Cla6VendorKeys.applyConfig(
                    builder = builder,
                    chars = chars,
                    cameraId = currentCameraId,
                    config = newConfig,
                    isFront = isFront,
                    isLipSyncMode = lipSyncModeActive,
                    isSlowMo120 = slowMo120Active && !photoModeActive,
                    isPhotoMode = photoModeActive,
                    isSessionParams = false
                )
            }
            emitHalState()
        }
    }

    fun setFilter(filter: GlFilter, intensity: Float) {
        activeFilter = filter
        filterIntensity = intensity
        glRenderer.updateFilter(filter, intensity)
    }

    fun setMirrorFront(mirror: Boolean) {
        mirrorFront = mirror
        updateGlMirrorState()
    }

    private fun updateGlMirrorState() {
        val flipX = isFront && !mirrorFront
        glRenderer.updateOrientationAndMirror(flipX = flipX, isPortraitRotated = true)
    }

    fun setTorch(enabled: Boolean) {
        torchEnabled = enabled
        applyRepeatingParam { builder, chars ->
            if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    if (enabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                )
            }
        }
    }

    fun setZoom(zoom: Float) {
        val chars = currentCharacteristics ?: return
        val maxZ = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
        } else {
            chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
        }
        zoomRatio = zoom.coerceIn(1f, maxZ)
        applyRepeatingParam { builder, c ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio) }
            } else {
                val active = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                if (active != null) {
                    val cropW = (active.width() / zoomRatio).toInt()
                    val cropH = (active.height() / zoomRatio).toInt()
                    val left = (active.width() - cropW) / 2
                    val top = (active.height() - cropH) / 2
                    builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
                }
            }
        }
    }

    fun setExposureIndex(index: Int) {
        val chars = currentCharacteristics ?: return
        val range = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-12, 12)
        exposureIndex = index.coerceIn(range.lower, range.upper)
        applyRepeatingParam { builder, _ ->
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
        }
    }

    fun focusAt(normX: Float, normY: Float, lockAeAf: Boolean) {
        val session = captureSession ?: return
        val builder = activeRepeatingBuilder ?: return
        val chars = currentCharacteristics ?: return
        val active = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        aeAfLocked = lockAeAf

        cameraHandler?.post {
            val sx = when (sensorOrientation) {
                270 -> ((1f - normY) * active.width()).roundToInt()
                90 -> (normY * active.width()).roundToInt()
                else -> (normX * active.width()).roundToInt()
            }.coerceIn(0, active.width() - 1)
            val sy = when (sensorOrientation) {
                270 -> (if (isFront) normX else 1f - normX) * active.height()
                90 -> ((1f - normX) * active.height())
                else -> normY * active.height()
            }.roundToInt().coerceIn(0, active.height() - 1)

            val half = (minOf(active.width(), active.height()) * 0.08f).toInt().coerceAtLeast(40)
            val rect = Rect(
                (sx - half).coerceAtLeast(active.left),
                (sy - half).coerceAtLeast(active.top),
                (sx + half).coerceAtMost(active.right),
                (sy + half).coerceAtMost(active.bottom)
            )
            val mr = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX))
            if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0) {
                builder.set(CaptureRequest.CONTROL_AF_REGIONS, mr)
            }
            if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0) {
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, mr)
            }
            builder.set(CaptureRequest.CONTROL_AE_LOCK, lockAeAf)
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, lockAeAf)
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (lockAeAf) CaptureRequest.CONTROL_AF_MODE_AUTO else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )

            runCatching {
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
                session.capture(builder.build(), null, cameraHandler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
            }
        }
    }

    fun unlockAeAf() {
        aeAfLocked = false
        applyRepeatingParam { builder, _ ->
            builder.set(CaptureRequest.CONTROL_AE_LOCK, false)
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (photoModeActive) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, null)
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, null)
        }
    }

    private fun applyRepeatingParam(block: (CaptureRequest.Builder, CameraCharacteristics) -> Unit) {
        val session = captureSession ?: return
        val builder = activeRepeatingBuilder ?: return
        val chars = currentCharacteristics ?: return
        cameraHandler?.post {
            runCatching {
                block(builder, chars)
                session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
            }
        }
    }

    fun getCurrentDiagnostics(): HalDiagnosticState {
        val historyCopy = synchronized(probeHistory) { probeHistory.toList() }
        return HalDiagnosticState(
            devices = cachedReports,
            activeCameraId = currentCameraId,
            pipeline = pipeline,
            targetFps = targetFps,
            activeProfile = activeProfile?.id,
            hfpsStatus = hfpsStatus,
            autoFpsStatus = autoFpsStatus,
            recordStateStatus = recordStateStatus,
            vipFlipStatus = vipFlipStatus,
            sessionFallbackTo30 = sessionFallbackTo30,
            lastHalMessage = lastHalMessage,
            probeHistory = historyCopy,
            fpsMetrics = fpsMeter.snapshot(),
            glesVersion = glVersionText,
            glRenderer = glRendererText,
            logs = synchronized(eventLogs) { eventLogs.toList() },
            activeVendorKeysStatus = activeVendorStatus,
            availableRequestKeyNames = activeReqKeyNames,
            availableSessionKeyNames = activeSesKeyNames
        )
    }

    private fun emitHalState() {
        onHalUpdate(getCurrentDiagnostics())
    }

    private fun addLog(message: String, isError: Boolean = false) {
        if (isError) Log.e(HfpsSessionProbe.TAG, message) else Log.i(HfpsSessionProbe.TAG, message)
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(eventLogs) {
            if (eventLogs.size >= 60) eventLogs.removeFirst()
            eventLogs.addLast("$stamp  $message")
        }
    }

    fun pauseAndClose() {
        if (isRecordingState) {
            stopRecording()
        }
        sessionGeneration++
        cameraHandler?.post {
            closeCameraInternal(releaseGl = true)
        }
    }

    fun release() {
        sessionGeneration++
        if (isRecordingState) {
            videoRecorder.abort()
            isRecordingState = false
        }
        closeCameraInternal(releaseGl = true)
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
        cameraExecutor = null
    }

    private fun closeSessionAndProbeReaders() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        activeRepeatingBuilder = null
        runCatching { probePrivateReader?.close() }
        probePrivateReader = null
        runCatching { probeYuvReader?.close() }
        probeYuvReader = null
        runCatching { jpegReader?.close() }
        jpegReader = null
    }

    private fun closeCameraInternal(releaseGl: Boolean) {
        isProbing = false
        onReadyChanged(false)
        closeSessionAndProbeReaders()
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        if (releaseGl) {
            glRenderer.release()
        }
    }
}
