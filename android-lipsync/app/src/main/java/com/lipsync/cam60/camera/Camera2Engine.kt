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
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.RggbChannelVector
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
import android.util.Rational
import android.util.Size
import android.view.Surface
import com.lipsync.cam60.gl.GlCameraRenderer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.CameraCapabilitiesPro
import com.lipsync.cam60.model.CameraDeviceReport
import com.lipsync.cam60.model.Cla6HalConfig
import com.lipsync.cam60.model.FpsMetrics
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.GpuEnhanceConfig
import com.lipsync.cam60.model.HalDiagnosticState
import com.lipsync.cam60.model.HalTagStatus
import com.lipsync.cam60.model.HfpsProfileId
import com.lipsync.cam60.model.IspTelemetry
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.ProPhotoConfig
import com.lipsync.cam60.model.ProWbPreset
import com.lipsync.cam60.model.ProbeAttemptRecord
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.VideoResolution
import com.lipsync.cam60.model.VulkanDeviceInfo
import com.lipsync.cam60.vulkan.VulkanBridge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.ln
import kotlin.math.pow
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
    private val onProCapabilities: (CameraCapabilitiesPro) -> Unit = {},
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

    private val glRenderer = GlCameraRenderer(
        onGlInfo = { ver, ren ->
            glVersionText = ver
            glRendererText = ren
            emitHalState()
        },
        onGlError = { msg ->
            addLog("GL: $msg", isError = true)
            emitHalState()
        }
    )

    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var burstYuvReader: ImageReader? = null
    private var probePrivateReader: ImageReader? = null
    private var probeYuvReader: ImageReader? = null
    private val videoRecorder = MediaCodecVideoRecorder(context)
    private var directEncoderSurface: Surface? = null
    private val photoWorker = Executors.newSingleThreadExecutor()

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
    private var gpuConfig: GpuEnhanceConfig = GpuEnhanceConfig()
    private var vulkanInfo: VulkanDeviceInfo = VulkanDeviceInfo()
    private var proPhotoConfig: ProPhotoConfig = ProPhotoConfig()
    private var currentProCaps: CameraCapabilitiesPro = CameraCapabilitiesPro()
    private var lastAutoIso: Int = 200
    private var lastAutoExposureNs: Long = 16_666_666L
    private var pendingPhotoResult: TotalCaptureResult? = null
    private var pendingRawImage: android.media.Image? = null
    private var pendingPhotoDngSaved: Boolean = false
    private var pendingPhotoCallback: ((uri: Uri?, width: Int, height: Int, sizeBytes: Long, dngSaved: Boolean, error: String?) -> Unit)? = null
    private val burstFrames = mutableListOf<ByteArray>()
    private var burstTargetCount: Int = 0
    private var burstFrameWidth: Int = 0
    private var burstFrameHeight: Int = 0
    private var burstActive: Boolean = false
    private var burstConfigSnapshot: GpuEnhanceConfig = GpuEnhanceConfig()
    private var activeVendorStatus: Map<String, String> = emptyMap()
    private var activeReqKeyNames: Set<String> = emptySet()
    private var activeSesKeyNames: Set<String> = emptySet()
    private var activeStreamSize: Size = Size(1920, 1080)
    private var sessionFallbackTo30: Boolean = false
    private var activeProfile: HfpsSessionProbe.ProfileSpec? = null
    private var sensorOrientation: Int = 270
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

    private fun usesGlPipeline(): Boolean =
        pipeline == RenderPipeline.GL || pipeline == RenderPipeline.VULKAN

    fun startThreadAndInspect() {
        if (cameraThread == null) {
            val thread = HandlerThread("LipSyncCamera2").apply { start() }
            cameraThread = thread
            val handler = Handler(thread.looper)
            cameraHandler = handler
            cameraExecutor = Executor { runnable -> handler.post(runnable) }
        }
        cachedReports = HalInspector.inspectAllCameras(cameraManager)
        vulkanInfo = VulkanBridge.init()
        addLog("Vulkan: ok=${vulkanInfo.available} gpu=${vulkanInfo.deviceName} api=${vulkanInfo.apiVersion} fp16=${vulkanInfo.supportsFp16} ahb=${vulkanInfo.supportsAhbZeroCopy}")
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
        if (usesGlPipeline()) {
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
        currentProCaps = inspectProCapabilities(chars, activeReqKeyNames, activeSesKeyNames)
        onProCapabilities(currentProCaps)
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

    private fun inspectProCapabilities(
        chars: CameraCharacteristics,
        reqNames: Set<String>,
        sesNames: Set<String>
    ): CameraCapabilitiesPro {
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizes = runCatching { map?.getOutputSizes(ImageFormat.RAW_SENSOR) }.getOrNull()
        val supportsRaw = caps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true &&
            !rawSizes.isNullOrEmpty()
        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
        val biggestJpeg = jpegSizes.maxByOrNull { it.width * it.height }
        val maxMp = if (biggestJpeg != null) (biggestJpeg.width.toLong() * biggestJpeg.height.toLong()) / 1_000_000.0 else 0.0
        val maxJpegLabel = when {
            maxMp >= 40.0 -> "50MP"
            maxMp >= 10.0 -> "${maxMp.roundToInt()}MP"
            else -> "JPG"
        }
        return CameraCapabilitiesPro(
            isoMin = isoRange?.lower ?: 100,
            isoMax = isoRange?.upper ?: 3200,
            shutterMinNs = expRange?.lower ?: 100_000L,
            shutterMaxNs = expRange?.upper ?: 1_000_000_000L,
            minFocusDistance = minFocus,
            supportsRaw = supportsRaw,
            supportsRemosaic50Mp = reqNames.contains(Cla6VendorKeys.KEY_REMOSAIC_ENABLE),
            supportsOis = reqNames.contains(Cla6VendorKeys.KEY_TRAN_OIS_MODE),
            supportsNightKit = reqNames.contains(Cla6VendorKeys.KEY_CAMKIT_NIGHT_MODE),
            supportsBlur = reqNames.contains(Cla6VendorKeys.KEY_SINGLE_BLUR_MODE),
            supportsInSensorZoom = reqNames.contains(Cla6VendorKeys.KEY_IN_SENSOR_ZOOM_MODE),
            supportsYuvNr = reqNames.contains(Cla6VendorKeys.KEY_SINGLE_YUV_NR_MODE) || sesNames.contains(Cla6VendorKeys.KEY_SINGLE_YUV_NR_MODE),
            supportsDualFlash = reqNames.contains(Cla6VendorKeys.KEY_FRONT_DUAL_FLASH_TEMP),
            supportsBeauty = reqNames.contains(Cla6VendorKeys.KEY_FACE_BEAUTY_MODE),
            supportsHumanLight = reqNames.contains(Cla6VendorKeys.KEY_HUMAN_LIGHT_MODE),
            supportsSkinOpt = reqNames.contains(Cla6VendorKeys.KEY_SKIN_OPT_MODE),
            maxJpegLabel = maxJpegLabel,
            maxJpegWidth = biggestJpeg?.width ?: 0,
            maxJpegHeight = biggestJpeg?.height ?: 0
        )
    }

    private fun chooseJpegSize(chars: CameraCharacteristics): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return Size(1920, 1080)
        val sizes = map.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
        if (halConfig.remosaic50MpEnabled) {
            sizes.filter { it.width >= 6000 }.maxByOrNull { it.width * it.height }?.let { return it }
            return sizes.maxByOrNull { it.width * it.height } ?: Size(4080, 3060)
        }
        return sizes
            .filter { it.width >= it.height && it.width <= 4096 && it.height <= 3072 }
            .maxByOrNull { it.width * it.height } ?: Size(1920, 1080)
    }

    private fun chooseRawSize(chars: CameraCharacteristics): Size? {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
        return runCatching {
            map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
        }.getOrNull()
    }

    private fun chooseBurstYuvSize(chars: CameraCharacteristics, mode: PhotoComputeMode): Size? {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
        val sizes = runCatching { map.getOutputSizes(ImageFormat.YUV_420_888)?.toList() }.getOrNull().orEmpty()
        if (sizes.isEmpty()) return null
        val maxW = if (mode == PhotoComputeMode.SUPER_RES_2X) 1920 else 2560
        return sizes
            .filter { it.width >= it.height && it.width in 1024..maxW }
            .maxByOrNull { it.width * it.height }
            ?: sizes.filter { it.width >= it.height && it.width <= 3264 }.maxByOrNull { it.width * it.height }
            ?: sizes.firstOrNull()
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
            if (photoModeActive && rawReader != null) {
                addLog("RAW_SENSOR отклонён HAL — переключение на JPEG", isError = true)
                proPhotoConfig = proPhotoConfig.copy(rawDngEnabled = false)
                currentProCaps = currentProCaps.copy(supportsRaw = false)
                onProCapabilities(currentProCaps)
                onError("RAW DNG не поддержан этой камерой — только JPG")
                startProbeSequence()
                return
            }
            if (photoModeActive && burstYuvReader != null) {
                addLog("YUV burst поток отклонён HAL — переключение на обычный JPEG", isError = true)
                gpuConfig = gpuConfig.copy(photoComputeMode = PhotoComputeMode.SINGLE)
                onError("Мульти-кадр недоступен на этой камере — сохраню 1 кадр")
                startProbeSequence()
                return
            }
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
        if (usesGlPipeline()) {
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
            glRenderer.updateGpuEnhance(gpuConfig, VulkanBridge.buildLutData(gpuConfig.lutPreset))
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

        // 2. Video encoder or Photo JPEG (+ optional RAW_SENSOR / YUV Burst) stream
        if (photoModeActive) {
            val jSize = chooseJpegSize(chars)
            jpegReader = ImageReader.newInstance(jSize.width, jSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader ->
                    reader.acquireLatestImage()?.let { handleCapturedJpeg(it) }
                }, handler)
            }
            allOutputSurfaces += jpegReader!!.surface

            if (gpuConfig.photoComputeMode != PhotoComputeMode.SINGLE) {
                chooseBurstYuvSize(chars, gpuConfig.photoComputeMode)?.let { ySize ->
                    burstYuvReader = ImageReader.newInstance(ySize.width, ySize.height, ImageFormat.YUV_420_888, 6).apply {
                        setOnImageAvailableListener({ reader ->
                            reader.acquireNextImage()?.let { handleCapturedBurstYuv(it) }
                        }, handler)
                    }
                    allOutputSurfaces += burstYuvReader!!.surface
                    addLog("Burst YUV поток: ${ySize.width}×${ySize.height} (${gpuConfig.photoComputeMode.shortLabel})")
                }
            }

            if (proPhotoConfig.rawDngEnabled && currentProCaps.supportsRaw) {
                chooseRawSize(chars)?.let { rSize ->
                    rawReader = ImageReader.newInstance(rSize.width, rSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                        setOnImageAvailableListener({ reader ->
                            reader.acquireLatestImage()?.let { handleCapturedRaw(it) }
                        }, handler)
                    }
                    allOutputSurfaces += rawReader!!.surface
                }
            }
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
            if (s.isValid && s !== jpegReader?.surface && s !== rawReader?.surface && s !== burstYuvReader?.surface) {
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
        if (photoModeActive) {
            applyManualProControls(builder, chars, isStillCapture = false)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (aeAfLocked) CaptureRequest.CONTROL_AF_MODE_AUTO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
        }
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
                    if (iso > 0 && !proPhotoConfig.hasManualExposure) lastAutoIso = iso
                    if (expNs > 0L && !proPhotoConfig.hasManualExposure) lastAutoExposureNs = expNs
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
            if (usesGlPipeline()) {
                // GL/Vulkan renders upright portrait rotated 90° CCW into strictly landscape 1920x1080 MediaCodec;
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
                addLog("Старт ${pipeline.shortLabel} ${encW}×${encH}@${effectiveFps}fps (hint=90°), ${audioMode.shortLabel}, sync=${syncOffsetMs}мс")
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

        if (usesGlPipeline()) {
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

    // ---- Pro Photo Controls & Still Capture ----

    private fun applyManualProControls(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        isStillCapture: Boolean
    ) {
        val pro = proPhotoConfig
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        // AE / ISO / Shutter
        if (pro.hasManualExposure && isoRange != null && expRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.CONTROL_AE_LOCK, false)
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0)
            val safeIso = (pro.isoValue ?: lastAutoIso).coerceIn(isoRange.lower, isoRange.upper)
            val safeExp = (pro.shutterNs ?: lastAutoExposureNs).coerceIn(expRange.lower, expRange.upper)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
        }

        // White Balance / Kelvin
        when (pro.wbPreset) {
            ProWbPreset.AUTO -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
                builder.set(
                    CaptureRequest.COLOR_CORRECTION_MODE,
                    if (isStillCapture) CaptureRequest.COLOR_CORRECTION_MODE_HIGH_QUALITY
                    else CaptureRequest.COLOR_CORRECTION_MODE_FAST
                )
            }
            ProWbPreset.DAYLIGHT -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            }
            ProWbPreset.CLOUDY -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            }
            ProWbPreset.INCANDESCENT -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            }
            ProWbPreset.FLUORESCENT -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            }
            ProWbPreset.MANUAL -> {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
                runCatching {
                    builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                    builder.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, IDENTITY_TRANSFORM)
                    builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(pro.manualKelvin))
                }
            }
        }

        // Manual Focus
        if (pro.focusDistanceNorm != null && minFocus > 0.01f) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, (pro.focusDistanceNorm * minFocus).coerceIn(0f, minFocus))
        } else {
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (aeAfLocked) CaptureRequest.CONTROL_AF_MODE_AUTO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }
    }

    private fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        val temp = kelvin.coerceIn(2800, 7500) / 100.0
        val red = if (temp <= 66.0) 1.0 else (1.292936 * (temp - 60.0).pow(-0.1332047592)).coerceIn(0.6, 1.5)
        val green = if (temp <= 66.0) {
            (0.3900815787 * ln(temp) - 0.6318414437).coerceIn(0.65, 1.1)
        } else {
            (1.1298908609 * (temp - 60.0).pow(-0.0755148492)).coerceIn(0.75, 1.1)
        }
        val blue = when {
            temp >= 66.0 -> 1.0
            temp <= 19.0 -> 0.5
            else -> (0.5432067891 * ln(temp - 10.0) - 1.1962540891).coerceIn(0.45, 1.2)
        }
        val rGain = (2.0 * (1.0 / red)).toFloat().coerceIn(1.0f, 3.2f)
        val gGain = (1.0 / green).toFloat().coerceIn(0.9f, 1.4f)
        val bGain = (2.0 * (1.0 / blue)).toFloat().coerceIn(1.0f, 3.5f)
        return RggbChannelVector(rGain, gGain, gGain, bGain)
    }

    fun updateProPhotoConfig(config: ProPhotoConfig) {
        val oldRaw = proPhotoConfig.rawDngEnabled
        proPhotoConfig = config
        if (cameraDevice == null || isRecordingState) return
        if (photoModeActive && oldRaw != config.rawDngEnabled && currentProCaps.supportsRaw) {
            cameraHandler?.post { startProbeSequence() }
        } else if (photoModeActive) {
            applyRepeatingParam { builder, chars ->
                applyManualProControls(builder, chars, isStillCapture = false)
            }
        }
    }

    fun takePhoto(
        onResult: (uri: Uri?, width: Int, height: Int, sizeBytes: Long, dngSaved: Boolean, error: String?) -> Unit
    ) {
        val session = captureSession
        val device = cameraDevice
        val reader = jpegReader
        val chars = currentCharacteristics
        if (session == null || device == null || reader == null || chars == null) {
            onResult(null, 0, 0, 0L, false, "Камера не готова к фото")
            return
        }
        pendingPhotoCallback = onResult
        pendingPhotoResult = null
        pendingPhotoDngSaved = false
        pendingRawImage?.close()
        pendingRawImage = null
        val yuvReader = burstYuvReader
        val computeMode = gpuConfig.photoComputeMode
        if (computeMode != PhotoComputeMode.SINGLE && yuvReader != null) {
            takeBurstPhoto(session, device, yuvReader, chars, computeMode)
            return
        }
        val wantRaw = proPhotoConfig.rawDngEnabled && currentProCaps.supportsRaw && rawReader != null

        cameraHandler?.post {
            runCatching {
                val capture = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                capture.addTarget(reader.surface)
                if (wantRaw) {
                    rawReader?.surface?.let { capture.addTarget(it) }
                }
                capture.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                capture.set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                capture.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation % 360)

                // Apply manual Pro exposure / WB / Kelvin / MF controls
                applyManualProControls(capture, chars, isStillCapture = true)

                // High-detail still capture processing (aligned with user's 3DNR off sharpness preference)
                runCatching {
                    val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
                    val desiredNr = if (halConfig.nr3dOff) CaptureRequest.NOISE_REDUCTION_MODE_OFF else CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                    if (nrModes?.contains(desiredNr) == true) {
                        capture.set(CaptureRequest.NOISE_REDUCTION_MODE, desiredNr)
                    }
                    val edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
                    val desiredEdge = if (halConfig.nr3dOff) CaptureRequest.EDGE_MODE_HIGH_QUALITY else CaptureRequest.EDGE_MODE_FAST
                    if (edgeModes?.contains(desiredEdge) == true) {
                        capture.set(CaptureRequest.EDGE_MODE, desiredEdge)
                    }
                    val caModes = chars.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES)
                    if (caModes?.contains(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY) == true) {
                        capture.set(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
                    }
                }

                // Zoom on still capture
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { capture.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio) }
                } else {
                    val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                    if (activeArray != null && zoomRatio > 1.01f) {
                        val cropW = (activeArray.width() / zoomRatio).toInt()
                        val cropH = (activeArray.height() / zoomRatio).toInt()
                        val left = (activeArray.width() - cropW) / 2
                        val top = (activeArray.height() - cropH) / 2
                        capture.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
                    }
                }

                val hasHwFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val torchActive = (torchEnabled || halConfig.torchDutyPercent > 0 || halConfig.flashLuminanceValue > 0) && hasHwFlash
                if (torchActive) {
                    capture.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                }

                // CRITICAL: Apply all verified CLA6 photo vendor keys (50MP remosaic, YuvNR, Night, Bokeh, OIS, DualFlash, etc.)
                activeVendorStatus = Cla6VendorKeys.applyConfig(
                    builder = capture,
                    chars = chars,
                    cameraId = currentCameraId,
                    config = halConfig,
                    isFront = isFront,
                    isLipSyncMode = false,
                    isSlowMo120 = false,
                    isPhotoMode = true,
                    isSessionParams = false
                )
                addLog("Фото снимок: remosaic=${halConfig.remosaic50MpEnabled}, raw=$wantRaw, iso=${proPhotoConfig.isoValue ?: "A"}, s=${proPhotoConfig.shutterNs ?: "A"}, wb=${proPhotoConfig.wbPreset.label}")

                session.capture(
                    capture.build(),
                    object : CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureCompleted(
                            session: CameraCaptureSession,
                            request: CaptureRequest,
                            result: TotalCaptureResult
                        ) {
                            pendingPhotoResult = result
                            tryFlushPendingRaw()
                        }
                    },
                    cameraHandler
                )
            }.onFailure { t ->
                pendingPhotoCallback?.invoke(null, 0, 0, 0L, false, t.message)
                pendingPhotoCallback = null
            }
        }
    }

    private fun handleCapturedRaw(image: android.media.Image) {
        pendingRawImage?.close()
        pendingRawImage = image
        tryFlushPendingRaw()
    }

    private fun tryFlushPendingRaw() {
        val raw = pendingRawImage ?: return
        val res = pendingPhotoResult ?: return
        val chars = currentCharacteristics ?: return
        pendingRawImage = null
        runCatching {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val name = "CAM60_RAW_$timeStamp.dng"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LipSyncCam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    val dng = DngCreator(chars, res)
                    try {
                        dng.writeImage(out, raw)
                    } finally {
                        dng.close()
                    }
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                pendingPhotoDngSaved = true
                addLog("RAW DNG сохранён: $name")
            }
        }.onFailure { t ->
            addLog("RAW DNG err: ${t.message}", isError = true)
        }.also {
            raw.close()
        }
    }

    private fun takeBurstPhoto(
        session: CameraCaptureSession,
        device: CameraDevice,
        yuvReader: ImageReader,
        chars: CameraCharacteristics,
        mode: PhotoComputeMode
    ) {
        val count = mode.burstCount.coerceIn(2, 4)
        burstConfigSnapshot = gpuConfig
        synchronized(burstFrames) {
            burstFrames.clear()
            burstTargetCount = count
            burstFrameWidth = 0
            burstFrameHeight = 0
            burstActive = true
        }
        cameraHandler?.post {
            runCatching {
                val expRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-6, 6)
                val evBrackets = when (mode) {
                    PhotoComputeMode.HDR_BURST -> listOf(
                        (-2).coerceIn(expRange.lower, expRange.upper),
                        0.coerceIn(expRange.lower, expRange.upper),
                        1.coerceIn(expRange.lower, expRange.upper)
                    )
                    else -> List(count) { exposureIndex }
                }

                val requests = evBrackets.map { evIdx ->
                    device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                        addTarget(yuvReader.surface)
                        set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                        if (mode == PhotoComputeMode.HDR_BURST) {
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evIdx)
                            set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        } else {
                            applyManualProControls(this, chars, isStillCapture = true)
                        }
                        runCatching {
                            val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
                            val desiredNr = CaptureRequest.NOISE_REDUCTION_MODE_OFF
                            if (nrModes?.contains(desiredNr) == true) {
                                set(CaptureRequest.NOISE_REDUCTION_MODE, desiredNr)
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching { set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio) }
                        }
                        Cla6VendorKeys.applyConfig(
                            builder = this,
                            chars = chars,
                            cameraId = currentCameraId,
                            config = halConfig,
                            isFront = isFront,
                            isLipSyncMode = false,
                            isSlowMo120 = false,
                            isPhotoMode = true,
                            isSessionParams = false
                        )
                    }.build()
                }
                addLog("Захват серии ${mode.shortLabel} (${requests.size} кадров)")
                session.captureBurst(requests, null, cameraHandler)
            }.onFailure { t ->
                synchronized(burstFrames) {
                    burstActive = false
                    burstFrames.clear()
                }
                addLog("Burst err: ${t.message}", isError = true)
                pendingPhotoCallback?.invoke(null, 0, 0, 0L, false, t.message)
                pendingPhotoCallback = null
            }
        }
    }

    private fun handleCapturedBurstYuv(image: android.media.Image) {
        val rot = sensorOrientation % 360
        val converted = try {
            MultiFramePhotoProcessor.yuvImageToRgba(image, rot)
        } finally {
            image.close()
        } ?: return

        var readyFrames: List<ByteArray>? = null
        var fw = 0
        var fh = 0
        var cfgSnap = gpuConfig
        synchronized(burstFrames) {
            if (!burstActive) return
            if (burstFrameWidth == 0) {
                burstFrameWidth = converted.second
                burstFrameHeight = converted.third
            }
            if (converted.second == burstFrameWidth && converted.third == burstFrameHeight) {
                burstFrames.add(converted.first)
            }
            if (burstFrames.size >= burstTargetCount) {
                readyFrames = burstFrames.toList()
                fw = burstFrameWidth
                fh = burstFrameHeight
                cfgSnap = burstConfigSnapshot
                burstFrames.clear()
                burstActive = false
            }
        }

        val frames = readyFrames ?: return
        val cb = pendingPhotoCallback
        pendingPhotoCallback = null
        photoWorker.execute {
            val res = MultiFramePhotoProcessor.processBurstAndSave(context, frames, fw, fh, cfgSnap)
            if (res.uri != null) {
                addLog("Сохранено ${cfgSnap.photoComputeMode.shortLabel}: ${res.width}×${res.height}")
            } else {
                addLog("Burst save err: ${res.error}", isError = true)
            }
            cb?.invoke(res.uri, res.width, res.height, res.sizeBytes, false, res.error)
        }
    }

    private fun handleCapturedJpeg(image: android.media.Image) {
        val cb = pendingPhotoCallback
        pendingPhotoCallback = null
        val imgW = image.width
        val imgH = image.height
        val dngFlag = pendingPhotoDngSaved
        val cfgSnap = gpuConfig
        try {
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)

            if (cfgSnap.hasPhotoGpuPost && VulkanBridge.isLibraryLoaded()) {
                photoWorker.execute {
                    val processed = MultiFramePhotoProcessor.processSingleJpegBytes(bytes, cfgSnap)
                    if (processed != null) {
                        val res = MultiFramePhotoProcessor.saveRgbaAsJpeg(
                            context, processed.first, processed.second, processed.third, "CAM60_GPU"
                        )
                        cb?.invoke(res.uri, res.width, res.height, res.sizeBytes, dngFlag, res.error)
                    } else {
                        saveRawJpegBytes(bytes, imgW, imgH, dngFlag, cb)
                    }
                }
            } else {
                saveRawJpegBytes(bytes, imgW, imgH, dngFlag, cb)
            }
        } catch (t: Throwable) {
            cb?.invoke(null, 0, 0, 0L, false, t.message)
        } finally {
            image.close()
        }
    }

    private fun saveRawJpegBytes(
        bytes: ByteArray,
        imgW: Int,
        imgH: Int,
        dngFlag: Boolean,
        cb: ((uri: Uri?, width: Int, height: Int, sizeBytes: Long, dngSaved: Boolean, error: String?) -> Unit)?
    ) {
        runCatching {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val prefix = if (halConfig.remosaic50MpEnabled && imgW >= 6000) "CAM60_50MP" else "CAM60_IMG"
            val name = "${prefix}_$timeStamp.jpg"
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
                cb?.invoke(uri, imgW, imgH, bytes.size.toLong(), dngFlag, null)
            } else {
                cb?.invoke(null, 0, 0, 0L, false, "Не удалось сохранить фото")
            }
        }.onFailure { t ->
            cb?.invoke(null, 0, 0, 0L, false, t.message)
        }
    }

    companion object {
        private val IDENTITY_TRANSFORM = ColorSpaceTransform(
            arrayOf(
                Rational(1, 1), Rational(0, 1), Rational(0, 1),
                Rational(0, 1), Rational(1, 1), Rational(0, 1),
                Rational(0, 1), Rational(0, 1), Rational(1, 1)
            )
        )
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

    fun updateGpuConfig(newConfig: GpuEnhanceConfig) {
        val oldMode = gpuConfig.photoComputeMode
        val oldLut = gpuConfig.lutPreset
        gpuConfig = newConfig
        val lutData = if (oldLut != newConfig.lutPreset || newConfig.lutPreset != com.lipsync.cam60.model.GpuLutPreset.NONE) {
            VulkanBridge.buildLutData(newConfig.lutPreset)
        } else {
            null
        }
        glRenderer.updateGpuEnhance(newConfig, lutData)
        if (photoModeActive && oldMode != newConfig.photoComputeMode && !isRecordingState && cameraDevice != null) {
            cameraHandler?.post { startProbeSequence() }
        }
    }

    fun updateGyroEis(offsetX: Float, offsetY: Float, rollRad: Float) {
        glRenderer.updateGyroEis(offsetX, offsetY, rollRad)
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
            val keepManualFocus = photoModeActive && proPhotoConfig.focusDistanceNorm != null
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (keepManualFocus) CaptureRequest.CONTROL_AF_MODE_OFF
                else if (lockAeAf) CaptureRequest.CONTROL_AF_MODE_AUTO
                else if (photoModeActive) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )

            runCatching {
                if (!keepManualFocus) {
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
                }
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
            vulkanInfo = vulkanInfo,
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
        runCatching { rawReader?.close() }
        rawReader = null
        runCatching { burstYuvReader?.close() }
        burstYuvReader = null
        synchronized(burstFrames) {
            burstActive = false
            burstFrames.clear()
        }
        runCatching { pendingRawImage?.close() }
        pendingRawImage = null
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
