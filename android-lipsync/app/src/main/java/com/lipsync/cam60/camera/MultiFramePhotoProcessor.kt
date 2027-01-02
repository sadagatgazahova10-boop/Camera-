package com.lipsync.cam60.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.Image
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.lipsync.cam60.model.GpuEnhanceConfig
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.vulkan.VulkanBridge
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Converts Camera2 YUV_420_888 burst frames (or single JPEG bytes) to tightly packed RGBA8,
 * runs the native libcam60vulkan.so computational pipeline (SAD alignment, Burst Denoise,
 * HDR Mertens Fusion, 2x Super-Res Drizzle, Bilateral NR, AMD CAS, Shadow Lift, 3D LUT),
 * and saves JPEG 98 output to DCIM/LipSyncCam.
 */
object MultiFramePhotoProcessor {
    private const val TAG = "Cam60PhotoGpu"

    data class ProcessedPhotoResult(
        val uri: Uri?,
        val width: Int,
        val height: Int,
        val sizeBytes: Long,
        val error: String?
    )

    /**
     * Converts an ImageFormat.YUV_420_888 Image to tightly packed RGBA8 ByteArray
     * rotated upright according to rotationDeg (0/90/180/270).
     */
    fun yuvImageToRgba(image: Image, rotationDeg: Int): Triple<ByteArray, Int, Int>? {
        val srcW = image.width
        val srcH = image.height
        val planes = image.planes
        if (planes.size < 3 || srcW <= 0 || srcH <= 0) return null

        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yBytes = ByteArray(yBuf.remaining()).also { yBuf.get(it) }
        val uBytes = ByteArray(uBuf.remaining()).also { uBuf.get(it) }
        val vBytes = ByteArray(vBuf.remaining()).also { vBuf.get(it) }

        val rot = ((rotationDeg % 360) + 360) % 360
        val outW = if (rot == 90 || rot == 270) srcH else srcW
        val outH = if (rot == 90 || rot == 270) srcW else srcH
        val rgba = ByteArray(outW * outH * 4)

        for (sy in 0 until srcH) {
            val uvRow = sy shr 1
            for (sx in 0 until srcW) {
                val yIdx = sy * yRowStride + sx * yPixelStride
                val uvCol = sx shr 1
                val uIdx = uvRow * uRowStride + uvCol * uPixelStride
                val vIdx = uvRow * vRowStride + uvCol * vPixelStride
                if (yIdx >= yBytes.size || uIdx >= uBytes.size || vIdx >= vBytes.size) continue

                val yVal = (yBytes[yIdx].toInt() and 0xFF)
                val uVal = (uBytes[uIdx].toInt() and 0xFF) - 128
                val vVal = (vBytes[vIdx].toInt() and 0xFF) - 128

                var r = yVal + ((1436 * vVal) shr 10)
                var g = yVal - ((352 * uVal + 731 * vVal) shr 10)
                var b = yVal + ((1815 * uVal) shr 10)
                if (r < 0) r = 0 else if (r > 255) r = 255
                if (g < 0) g = 0 else if (g > 255) g = 255
                if (b < 0) b = 0 else if (b > 255) b = 255

                val dx: Int
                val dy: Int
                when (rot) {
                    90 -> {
                        dx = srcH - 1 - sy
                        dy = sx
                    }
                    180 -> {
                        dx = srcW - 1 - sx
                        dy = srcH - 1 - sy
                    }
                    270 -> {
                        dx = sy
                        dy = srcW - 1 - sx
                    }
                    else -> {
                        dx = sx
                        dy = sy
                    }
                }
                val dIdx = (dy * outW + dx) * 4
                rgba[dIdx] = r.toByte()
                rgba[dIdx + 1] = g.toByte()
                rgba[dIdx + 2] = b.toByte()
                rgba[dIdx + 3] = 255.toByte()
            }
        }
        return Triple(rgba, outW, outH)
    }

    fun processBurstAndSave(
        context: Context,
        frames: List<ByteArray>,
        width: Int,
        height: Int,
        config: GpuEnhanceConfig
    ): ProcessedPhotoResult {
        if (frames.isEmpty() || width <= 0 || height <= 0) {
            return ProcessedPhotoResult(null, 0, 0, 0L, "Пустая серия кадров")
        }
        return runCatching {
            val started = System.currentTimeMillis()
            val processed = VulkanBridge.processBurst(frames.toTypedArray(), width, height, config)
            val (finalBytes, outW, outH) = processed ?: Triple(frames[0], width, height)
            val elapsedMs = System.currentTimeMillis() - started
            Log.i(TAG, "Burst ${config.photoComputeMode.shortLabel} ${frames.size}f ${width}x$height -> ${outW}x$outH in ${elapsedMs}ms")

            val prefix = when (config.photoComputeMode) {
                PhotoComputeMode.HDR_BURST -> "CAM60_HDR"
                PhotoComputeMode.DENOISE_BURST -> "CAM60_NR4"
                PhotoComputeMode.SUPER_RES_2X -> "CAM60_SR2X"
                PhotoComputeMode.SINGLE -> "CAM60_GPU"
            }
            saveRgbaAsJpeg(context, finalBytes, outW, outH, prefix)
        }.getOrElse { t ->
            Log.e(TAG, "processBurstAndSave error: ${t.message}")
            ProcessedPhotoResult(null, 0, 0, 0L, t.message)
        }
    }

    /**
     * Applies native GPU/Vulkan photo post-processing (CAS, Bilateral NR, Shadow Lift, 3D LUT)
     * to a single JPEG image when any post-process parameter is active.
     */
    fun processSingleJpegBytes(
        jpegBytes: ByteArray,
        config: GpuEnhanceConfig
    ): Triple<ByteArray, Int, Int>? {
        if (!config.hasPhotoGpuPost || !VulkanBridge.isLibraryLoaded()) return null
        return runCatching {
            val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return null
            // Keep memory safe for very large 50MP frames — still process up to ~20MP
            val safeBmp = if (decoded.width.toLong() * decoded.height.toLong() > 24_000_000L) {
                val scale = 0.5f
                val m = Matrix().apply { postScale(scale, scale) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val w = safeBmp.width
            val h = safeBmp.height
            val argb = if (safeBmp.config == Bitmap.Config.ARGB_8888) safeBmp else safeBmp.copy(Bitmap.Config.ARGB_8888, false)
            val buf = ByteBuffer.allocateDirect(w * h * 4)
            argb.copyPixelsToBuffer(buf)
            val rgba = ByteArray(w * h * 4)
            buf.rewind()
            buf.get(rgba)
            if (argb !== safeBmp) argb.recycle()
            safeBmp.recycle()

            val singleCfg = config.copy(photoComputeMode = PhotoComputeMode.SINGLE)
            VulkanBridge.processBurst(arrayOf(rgba), w, h, singleCfg)
        }.onFailure { t ->
            Log.w(TAG, "processSingleJpegBytes fallback to raw JPEG: ${t.message}")
        }.getOrNull()
    }

    fun saveRgbaAsJpeg(
        context: Context,
        rgba: ByteArray,
        width: Int,
        height: Int,
        prefix: String
    ): ProcessedPhotoResult {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
        return try {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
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
                var sizeBytes = 0L
                resolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 98, out)
                }
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    sizeBytes = afd.length.coerceAtLeast(0L)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                ProcessedPhotoResult(uri, width, height, sizeBytes, null)
            } else {
                ProcessedPhotoResult(null, 0, 0, 0L, "Не удалось сохранить фото")
            }
        } finally {
            bmp.recycle()
        }
    }
}
