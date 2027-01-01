package com.lipsync.cam60.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.media.MediaCodec
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import com.lipsync.cam60.gl.GlCameraRenderer
import com.lipsync.cam60.model.CameraDeviceReport
import com.lipsync.cam60.model.FpsMetrics
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.HalDiagnosticState
import com.lipsync.cam60.model.HalTagStatus
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.VideoResolution
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * Full Camera2 engine optimized for TECNO Camon 30S Pro (MediaTek Helio G100, CLA6-RU):
 * - Opens Front Camera (Device 1) by default
 * - Applies hfpsMode=1, autoFPSMode=0, recordState=0/1, Range(60, 60) in BOTH
 *   SessionConfiguration.sessionParameters AND every TEMPLATE_RECORD CaptureRequest
 * - Supports seamless GL (OpenGL ES 3.2 filters -> MediaCodec) and Direct (Camera2 -> MediaCodec)
 * - Auto-falls back to [30, 30] if HAL rejects 60 fps session configuration
 * - Tracks honest FPS strictly via CaptureResult.SENSOR_TIMESTAMP
 */
class Camera2Engine(
    private val context: Context,
    private val onFpsUpdate: (FpsMetrics) -> Unit,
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

    private val glRenderer = GlCameraRenderer { ver, ren ->
        glVersionText = ver
        glRendererText = ren
        emitHalState()
    }
    private var jpegReader: ImageReader? = null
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
    private var activeStreamSize: Size = Size(1920, 1080)
    private var sessionFallbackTo30: Boolean = false
    private var sensorOrientation: Int = 270
    private var pendingPhotoCallback: ((Uri?, String?) -> Unit)? = null

    // Diagnostics state
    private var cachedReports: List<CameraDeviceReport> = emptyList()
    private var hfpsStatus = HalTagStatus.UNKNOWN
    private var autoFpsStatus = HalTagStatus.UNKNOWN
    private var recordStateStatus = HalTagStatus.UNKNOWN
    private var lastHalMessage = "Инициализация…"
    private var glVersionText = "—"
    private var glRendererText = "—"
    private val eventLogs = ArrayDeque<String>(40)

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
        addLog("Найдено камер: ${cachedReports.size} (${cachedReports.joinToString { "ID${it.cameraId}:${it.hardwareLevel}" }})")
        emitHalState()
    }

    fun setPreviewSurface(surface: Surface?, width: Int, height: Int) {
        previewViewSurface = surface
        previewViewWidth = width.coerceAtLeast(1)
        previewViewHeight = height.coerceAtLeast(1)
        if (pipeline == RenderPipeline.GL) {
            glRenderer.setPreviewSurface(surface, width, height)
        }
        if (surface != null && cameraDevice != null && captureSession == null) {
            createSession(fallbackTo30 = sessionFallbackTo30)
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
        // Prefer exact Device 1 for front, Device 0 for back when matching facing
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
        fpsMeter.reset()
        onReadyChanged(false)

        val characteristics = runCatching { cameraManager.getCameraCharacteristics(cameraId) }.getOrNull()
        if (characteristics == null) {
            isOpeningCamera = false
            onError("Не удалось прочитать характеристики камеры $cameraId")
            return
        }
        currentCharacteristics = characteristics
        sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: if (isFront) 270 else 90
        val hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val maxZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: 4f
        } else {
            characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
        }
        val expRange = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-12, 12)
        val expStep = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.33f
        exposureIndex = exposureIndex.coerceIn(expRange.lower, expRange.upper)
        zoomRatio = zoomRatio.coerceIn(1f, maxZoom)
        onCameraCapabilities(hasFlash, maxZoom, expRange.lower, expRange.upper, expStep)

        updateGlMirrorState()
        addLog("Открытие камеры ID=$cameraId (${if (isFront) "FRONT" else "BACK"}, flash=$hasFlash, orient=$sensorOrientation°)")

        runCatching {
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    isOpeningCamera = false
                    cameraDevice = camera
                    addLog("Камера ID=$cameraId открыта")
                    createSession(fallbackTo30 = false)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    isOpeningCamera = false
                    addLog("Камера ID=$cameraId отключена")
                    camera.close()
                    cameraDevice = null
                    onReadyChanged(false)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    isOpeningCamera = false
                    val msg = "Ошибка камеры $cameraId (код $error)"
                    addLog(msg)
                    camera.close()
                    cameraDevice = null
                    onReadyChanged(false)
                    this@Camera2Engine.onError(msg)
                }
            }, cameraHandler)
        }.onFailure { t ->
            isOpeningCamera = false
            val msg = "Не удалось открыть камеру: ${t.message}"
            addLog(msg)
            onError(msg)
        }
    }

    private fun chooseStreamSize(chars: CameraCharacteristics, desired: VideoResolution): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return desired.landscapeSize()
        val target = desired.landscapeSize()
        val sizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        if (sizes.isEmpty()) return target
        // Exact match first (1920x1080 or 1280x720)
        sizes.firstOrNull { it.width == target.width && it.height == target.height }?.let { return it }
        // Closest 16:9 landscape resolution
        val targetRatio = target.width.toFloat() / target.height.toFloat()
        return sizes
            .filter { it.width >= 640 && it.height >= 480 }
            .minByOrNull { s ->
                val ratioDiff = kotlin.math.abs(s.width.toFloat() / s.height.toFloat() - targetRatio)
                val areaDiff = kotlin.math.abs(s.width * s.height - target.width * target.height) / 1_000_000f
                ratioDiff * 4f + areaDiff
            } ?: target
    }

    private fun chooseJpegSize(chars: CameraCharacteristics): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return Size(1920, 1080)
        val sizes = map.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
        return sizes
            .filter { it.width <= 4096 && it.height <= 3072 }
            .maxByOrNull { it.width * it.height } ?: Size(1920, 1080)
    }

    private fun createSession(fallbackTo30: Boolean) {
        val device = cameraDevice ?: return
        val chars = currentCharacteristics ?: return
        val handler = cameraHandler ?: return
        val executor = cameraExecutor ?: return

        closeSessionOnly()
        sessionFallbackTo30 = fallbackTo30
        fpsMeter.reset()

        val streamSize = chooseStreamSize(chars, resolution)
        activeStreamSize = streamSize
        val targetFpsEffective = if (fallbackTo30) 30 else targetFps

        val surfaces = mutableListOf<Surface>()

        if (pipeline == RenderPipeline.GL) {
            val oesSurface = glRenderer.initialize(streamSize.width, streamSize.height)
            previewViewSurface?.let {
                glRenderer.setPreviewSurface(it, previewViewWidth, previewViewHeight)
            }
            if (oesSurface != null) {
                surfaces += oesSurface
            }
            glRenderer.updateFilter(activeFilter, filterIntensity)
            updateGlMirrorState()
        } else {
            val pSurface = previewViewSurface ?: return
            surfaces += pSurface
            directEncoderSurface?.takeIf { it.isValid }?.let {
                surfaces += it
            }
        }

        if (photoModeActive) {
            val jSize = chooseJpegSize(chars)
            jpegReader?.close()
            jpegReader = ImageReader.newInstance(jSize.width, jSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    handleCapturedJpeg(image)
                }, handler)
            }
            surfaces += jpegReader!!.surface
        }

        if (surfaces.isEmpty()) return

        val outputConfigs = surfaces.map { OutputConfiguration(it) }
        val template = if (photoModeActive) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD
        val paramsBuilder = runCatching { device.createCaptureRequest(template) }.getOrNull()

        if (paramsBuilder != null) {
            configureRequestBuilder(
                builder = paramsBuilder,
                chars = chars,
                effectiveFps = targetFpsEffective,
                recordingFlag = isRecordingState,
                includeTargets = false
            )
        }

        val sessionConfig = SessionConfiguration(
            SessionConfiguration.SESSION_REGULAR,
            outputConfigs,
            executor,
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice !== device) {
                        runCatching { session.close() }
                        return
                    }
                    captureSession = session
                    val modeTag = if (targetFpsEffective >= 55) "60fps (hfpsMode=1)" else "30fps"
                    lastHalMessage = if (fallbackTo30) {
                        "HAL отклонил 60 fps → fallback 30 fps"
                    } else {
                        "Сессия настроена: ${streamSize.width}×${streamSize.height} @ $modeTag (${pipeline.shortLabel})"
                    }
                    addLog(lastHalMessage)
                    startRepeating(session, surfaces, targetFpsEffective)
                    emitHalState()
                    onReadyChanged(true)
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    addLog("onConfigureFailed для $targetFpsEffective fps (${pipeline.shortLabel})")
                    if (!fallbackTo30 && targetFps >= 55) {
                        hfpsStatus = HalTagStatus.REJECTED
                        lastHalMessage = "HAL отклонил sessionParameters 60 fps — откат на 30 fps"
                        addLog(lastHalMessage)
                        emitHalState()
                        createSession(fallbackTo30 = true)
                    } else {
                        lastHalMessage = "Ошибка конфигурации сессии Camera2"
                        emitHalState()
                        onError(lastHalMessage)
                    }
                }
            }
        )

        if (paramsBuilder != null) {
            sessionConfig.sessionParameters = paramsBuilder.build()
        }

        runCatching {
            device.createCaptureSession(sessionConfig)
        }.onFailure { t ->
            addLog("Исключение createCaptureSession: ${t.message}")
            if (!fallbackTo30 && targetFps >= 55) {
                hfpsStatus = HalTagStatus.REJECTED
                emitHalState()
                createSession(fallbackTo30 = true)
            } else {
                onError("Не удалось создать сессию камеры: ${t.message}")
            }
        }
    }

    private fun startRepeating(
        session: CameraCaptureSession,
        surfaces: List<Surface>,
        effectiveFps: Int
    ) {
        val device = cameraDevice ?: return
        val chars = currentCharacteristics ?: return
        val template = if (photoModeActive) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD
        val builder = runCatching { device.createCaptureRequest(template) }.getOrNull() ?: return

        surfaces.forEach { s ->
            // Do not attach JPEG ImageReader to repeating request!
            if (s !== jpegReader?.surface) {
                builder.addTarget(s)
            }
        }
        configureRequestBuilder(
            builder = builder,
            chars = chars,
            effectiveFps = effectiveFps,
            recordingFlag = isRecordingState,
            includeTargets = true
        )
        activeRepeatingBuilder = builder

        runCatching {
            session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
        }.onFailure { t ->
            addLog("Ошибка setRepeatingRequest: ${t.message}")
        }
    }

    private fun configureRequestBuilder(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        effectiveFps: Int,
        recordingFlag: Boolean,
        includeTargets: Boolean
    ) {
        val wants60 = effectiveFps >= 55 && !photoModeActive
        val fpsRange = if (wants60) {
            Range(60, 60)
        } else {
            val available = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            available?.firstOrNull { it.lower == 30 && it.upper == 30 }
                ?: available?.maxByOrNull { it.upper }
                ?: Range(30, 30)
        }

        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        builder.set(
            CaptureRequest.CONTROL_AF_MODE,
            if (aeAfLocked) CaptureRequest.CONTROL_AF_MODE_AUTO
            else if (photoModeActive) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
        )
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureIndex)
        builder.set(
            CaptureRequest.FLASH_MODE,
            if (torchEnabled && chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                CaptureRequest.FLASH_MODE_TORCH
            } else {
                CaptureRequest.FLASH_MODE_OFF
            }
        )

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

        // Disable EIS/stabilization hints when forcing 60 fps (HAL has no hfps EIS)
        if (wants60) {
            runCatching {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }
        }

        // MediaTek / Transsion vendor tags for 1080p 60 fps unlock on TECNO Camon 30S Pro
        val hfpsReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_HFPS_MODE, if (wants60) 1 else 0
        )
        val autoFpsReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_AUTO_FPS_MODE, 0
        )
        val recStateReport = VendorKeys.setIntVendorKey(
            builder, chars, VendorKeys.KEY_RECORD_STATE, if (recordingFlag) 1 else 0
        )

        if (includeTargets) {
            hfpsStatus = mapApplyResult(hfpsReport.result, wants60)
            autoFpsStatus = mapApplyResult(autoFpsReport.result, wants60 = false)
            recordStateStatus = mapApplyResult(recStateReport.result, wants60 = false)
            addLog("hfps=${hfpsReport.result} (${hfpsReport.detail}), autoFPS=${autoFpsReport.result}, recState=${recStateReport.result}")
        }
    }

    private fun mapApplyResult(res: VendorKeys.ApplyResult, wants60: Boolean): HalTagStatus {
        return when (res) {
            VendorKeys.ApplyResult.ARRAY_OK -> if (wants60) HalTagStatus.ACCEPTED else HalTagStatus.ACCEPTED
            VendorKeys.ApplyResult.SCALAR_FALLBACK_OK -> HalTagStatus.FALLBACK_SCALAR
            VendorKeys.ApplyResult.UNSUPPORTED -> HalTagStatus.UNSUPPORTED
            VendorKeys.ApplyResult.FAILED -> HalTagStatus.REJECTED
        }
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
                // Check HAL feedback for hfpsMode & actual fps
                currentCharacteristics?.let { chars ->
                    if (targetFps >= 55 && !sessionFallbackTo30 && metrics.sampleCount >= 18) {
                        val hfpsEcho = VendorKeys.readIntResult(result, chars, VendorKeys.KEY_HFPS_MODE)
                        if (metrics.liveFps >= 52f) {
                            if (hfpsStatus == HalTagStatus.PARTIAL) hfpsStatus = HalTagStatus.ACCEPTED
                        } else if (metrics.liveFps in 10f..36f) {
                            hfpsStatus = HalTagStatus.PARTIAL
                            lastHalMessage = "HAL держит ${"%.1f".format(metrics.liveFps)} fps (AE=${aeText ?: "?"}, hfpsEcho=${hfpsEcho ?: "?"})"
                        }
                    }
                }
                onFpsUpdate(metrics)
                emitHalState()
            }
        }
    }

    // ---- Recording ----

    fun startRecording(includeAudio: Boolean): Boolean {
        if (isRecordingState) return false
        val effectiveFps = if (sessionFallbackTo30) 30 else targetFps
        val bitrate = when {
            resolution == VideoResolution.HD_1080 && effectiveFps >= 55 -> 18_000_000
            resolution == VideoResolution.HD_1080 -> 14_000_000
            effectiveFps >= 55 -> 10_000_000
            else -> 8_000_000
        }

        return try {
            if (pipeline == RenderPipeline.GL) {
                // GL renders upright portrait 1080x1920 directly into MediaCodec -> orientationHint = 0!
                val encSurface = videoRecorder.start(
                    width = resolution.portraitWidth,
                    height = resolution.portraitHeight,
                    fps = effectiveFps,
                    bitrateBps = bitrate,
                    orientationHintDeg = 0,
                    includeAudio = includeAudio
                )
                glRenderer.attachEncoderSurface(
                    encSurface,
                    resolution.portraitWidth,
                    resolution.portraitHeight
                ) {}
                isRecordingState = true
                updateRecordStateVendorTag(1)
                addLog("Старт записи GL ${resolution.portraitWidth}×${resolution.portraitHeight}@${effectiveFps}fps, ${bitrate / 1_000_000}Мбит/с, audio=$includeAudio")
                true
            } else {
                // Direct Camera2 -> MediaCodec input surface (landscape sensor buffer + rotation hint)
                val orientationHint = if (isFront) {
                    (sensorOrientation + 0) % 360
                } else {
                    sensorOrientation % 360
                }
                val encSurface = videoRecorder.start(
                    width = activeStreamSize.width,
                    height = activeStreamSize.height,
                    fps = effectiveFps,
                    bitrateBps = bitrate,
                    orientationHintDeg = orientationHint,
                    includeAudio = includeAudio
                )
                directEncoderSurface = encSurface
                isRecordingState = true
                addLog("Старт записи DIRECT ${activeStreamSize.width}×${activeStreamSize.height}@${effectiveFps}fps, hint=${orientationHint}°")
                cameraHandler?.post { createSession(fallbackTo30 = sessionFallbackTo30) }
                true
            }
        } catch (t: Throwable) {
            isRecordingState = false
            videoRecorder.abort()
            directEncoderSurface = null
            onError("Не удалось начать запись: ${t.message}")
            addLog("Ошибка старта записи: ${t.message}")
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
            cameraHandler?.post { createSession(fallbackTo30 = sessionFallbackTo30) }
        }

        val result = videoRecorder.stopAndSaveToGallery()
        if (result != null) {
            addLog("Сохранено: ${result.displayName} • ${result.analysis.width}×${result.analysis.height} • ${"%.1f".format(result.analysis.measuredFps)} fps • ${MediaAnalyzer.formatSizeMb(result.analysis.sizeBytes)}")
        } else {
            addLog("Запись отменена или файл пуст")
        }
        return result
    }

    private fun updateRecordStateVendorTag(value: Int) {
        val session = captureSession ?: return
        val builder = activeRepeatingBuilder ?: return
        val chars = currentCharacteristics ?: return
        cameraHandler?.post {
            VendorKeys.setIntVendorKey(builder, chars, VendorKeys.KEY_RECORD_STATE, value)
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
                val jpegOrient = if (isFront) (sensorOrientation + 0) % 360 else sensorOrientation % 360
                capture.set(CaptureRequest.JPEG_ORIENTATION, jpegOrient)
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

    fun updateVideoConfig(newResolution: VideoResolution, newFps: Int, newPipeline: RenderPipeline, isPhotoMode: Boolean) {
        val changed = newResolution != resolution ||
            newFps != targetFps ||
            newPipeline != pipeline ||
            isPhotoMode != photoModeActive
        resolution = newResolution
        targetFps = newFps
        pipeline = newPipeline
        photoModeActive = isPhotoMode
        if (changed && !isRecordingState) {
            cameraHandler?.post { createSession(fallbackTo30 = false) }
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
        // Android Camera2 SurfaceTexture stMatrix mirrors front camera natively for selfie preview.
        // Flipping X when mirrorFront == false restores non-mirrored image in BOTH preview and MP4.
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
            // Map normalized portrait tap (0..1) into sensor active array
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

            // Trigger AF once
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
        return HalDiagnosticState(
            devices = cachedReports,
            activeCameraId = currentCameraId,
            pipeline = pipeline,
            targetFps = targetFps,
            hfpsStatus = hfpsStatus,
            autoFpsStatus = autoFpsStatus,
            recordStateStatus = recordStateStatus,
            sessionFallbackTo30 = sessionFallbackTo30,
            lastHalMessage = lastHalMessage,
            fpsMetrics = fpsMeter.snapshot(),
            glesVersion = glVersionText,
            glRenderer = glRendererText,
            logs = eventLogs.toList()
        )
    }

    private fun emitHalState() {
        onHalUpdate(getCurrentDiagnostics())
    }

    private fun addLog(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(eventLogs) {
            if (eventLogs.size >= 40) eventLogs.removeFirst()
            eventLogs.addLast("$stamp  $message")
        }
    }

    fun pauseAndClose() {
        if (isRecordingState) {
            stopRecording()
        }
        cameraHandler?.post {
            closeCameraInternal(releaseGl = true)
        }
    }

    fun release() {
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

    private fun closeSessionOnly() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        activeRepeatingBuilder = null
    }

    private fun closeCameraInternal(releaseGl: Boolean) {
        onReadyChanged(false)
        closeSessionOnly()
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { jpegReader?.close() }
        jpegReader = null
        if (releaseGl) {
            glRenderer.release()
        }
    }
}
