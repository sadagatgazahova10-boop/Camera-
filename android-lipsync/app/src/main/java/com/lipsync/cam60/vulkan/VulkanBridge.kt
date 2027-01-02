package com.lipsync.cam60.vulkan

import android.content.Context
import android.util.Log
import com.lipsync.cam60.model.GpuEnhanceConfig
import com.lipsync.cam60.model.GpuLutPreset
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.VulkanDeviceInfo
import kotlin.math.pow

/**
 * JNI bridge to libcam60vulkan.so (Vulkan 1.3 driver probe on Mali-G57 MC2 +
 * native C++17 multi-frame burst photo processor with CAS, bilateral NR, HDR fusion,
 * 2x Super-Res drizzle, shadow lift, and 3D LUT trilinear lookup).
 */
object VulkanBridge {
    private const val TAG = "Cam60Vulkan"
    const val LUT_SIZE = 16

    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("cam60vulkan")
        true
    }.onFailure { t ->
        Log.w(TAG, "libcam60vulkan load failed: ${t.message}")
    }.getOrDefault(false)

    @Volatile
    private var cachedInfo: VulkanDeviceInfo? = null

    private external fun nativeInit(): Boolean
    private external fun nativeRelease()
    private external fun nativeGetDeviceInfo(): String
    private external fun nativeProcessBurst(
        framesArray: Array<ByteArray>,
        width: Int,
        height: Int,
        mode: Int,
        casSharpness: Float,
        bilateralStrength: Float,
        shadowLift: Float,
        lutIntensity: Float,
        lutArray: FloatArray?,
        lutSize: Int
    ): ByteArray?

    fun isLibraryLoaded(): Boolean = libraryLoaded

    fun init(): VulkanDeviceInfo {
        cachedInfo?.let { return it }
        if (!libraryLoaded) {
            return VulkanDeviceInfo(deviceName = "libcam60vulkan недоступна").also { cachedInfo = it }
        }
        val info = runCatching {
            nativeInit()
            parseDeviceInfo(nativeGetDeviceInfo())
        }.getOrElse { t ->
            Log.w(TAG, "Vulkan init error: ${t.message}")
            VulkanDeviceInfo(deviceName = "Fallback GL")
        }
        cachedInfo = info
        return info
    }

    fun getDeviceInfo(): VulkanDeviceInfo = cachedInfo ?: init()

    fun release() {
        if (!libraryLoaded) return
        runCatching { nativeRelease() }
        cachedInfo = null
    }

    /**
     * Runs native multi-frame / single-frame computational pipeline on tightly-packed RGBA8 frames.
     * mode: 0=Single, 1=Denoise Burst, 2=HDR Exposure Fusion, 3=Super-Res 2x Drizzle
     */
    fun processBurst(
        frames: Array<ByteArray>,
        width: Int,
        height: Int,
        config: GpuEnhanceConfig
    ): Triple<ByteArray, Int, Int>? {
        if (!libraryLoaded || frames.isEmpty() || width <= 0 || height <= 0) return null
        val lut = buildLutData(config.lutPreset)
        val out = runCatching {
            nativeProcessBurst(
                framesArray = frames,
                width = width,
                height = height,
                mode = config.photoComputeMode.id,
                casSharpness = config.casSharpness.coerceIn(0f, 1f),
                bilateralStrength = config.bilateralDenoise.coerceIn(0f, 1f),
                shadowLift = config.shadowLift.coerceIn(0f, 1f),
                lutIntensity = if (lut != null) config.lutIntensity.coerceIn(0f, 1f) else 0f,
                lutArray = lut,
                lutSize = if (lut != null) LUT_SIZE else 0
            )
        }.onFailure { t ->
            Log.e(TAG, "nativeProcessBurst failed: ${t.message}")
        }.getOrNull() ?: return null

        val isSuperRes = config.photoComputeMode == PhotoComputeMode.SUPER_RES_2X &&
            frames.size >= 2 && width <= 2560 && height <= 2560
        val outW = if (isSuperRes) width * 2 else width
        val outH = if (isSuperRes) height * 2 else height
        val expected = outW.toLong() * outH.toLong() * 4L
        if (out.size.toLong() < expected) return null
        return Triple(out, outW, outH)
    }

    private fun parseDeviceInfo(raw: String): VulkanDeviceInfo {
        val parts = raw.split("|")
        if (parts.size < 8) return VulkanDeviceInfo(deviceName = raw.ifBlank { "—" })
        return VulkanDeviceInfo(
            available = parts[0] == "1",
            deviceName = parts[1].ifBlank { "—" },
            apiVersion = parts[2].ifBlank { "—" },
            supportsFp16 = parts[3] == "1",
            supportsAhbZeroCopy = parts[4] == "1",
            supportsYcbcr = parts[5] == "1",
            hasComputeQueue = parts[6] == "1",
            maxWorkgroupX = parts[7].toIntOrNull() ?: 0
        )
    }

    /**
     * Generates a 16x16x16x3 RGB float 3D LUT matching the layout expected by both
     * OpenGL ES 3.0 GL_TEXTURE_3D (R-fastest, G-middle, B-slowest) and vulkan_engine.cpp.
     */
    fun buildLutData(preset: GpuLutPreset): FloatArray? {
        if (preset == GpuLutPreset.NONE) return null
        val n = LUT_SIZE
        val data = FloatArray(n * n * n * 3)
        val inv = 1f / (n - 1).toFloat()
        var idx = 0
        for (bi in 0 until n) {
            val b0 = bi * inv
            for (gi in 0 until n) {
                val g0 = gi * inv
                for (ri in 0 until n) {
                    val r0 = ri * inv
                    val (r, g, b) = gradePixel(preset, r0, g0, b0)
                    data[idx++] = r.coerceIn(0f, 1f)
                    data[idx++] = g.coerceIn(0f, 1f)
                    data[idx++] = b.coerceIn(0f, 1f)
                }
            }
        }
        return data
    }

    /**
     * Parses a standard Adobe/DaVinci .cube 3D LUT file.
     * Returns Pair(lutSize, rgbFloatArray) or null if invalid.
     */
    fun parseCubeLut(text: String): Pair<Int, FloatArray>? {
        var size = 0
        val values = ArrayList<Float>(16 * 16 * 16 * 3)
        for (rawLine in text.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            if (line.startsWith("LUT_3D_SIZE")) {
                size = line.substringAfter("LUT_3D_SIZE").trim().toIntOrNull() ?: 0
                continue
            }
            if (line.startsWith("TITLE") || line.startsWith("DOMAIN_")) continue
            val tokens = line.split(Regex("\\s+"))
            if (tokens.size == 3) {
                val r = tokens[0].toFloatOrNull() ?: continue
                val g = tokens[1].toFloatOrNull() ?: continue
                val b = tokens[2].toFloatOrNull() ?: continue
                values.add(r.coerceIn(0f, 1f))
                values.add(g.coerceIn(0f, 1f))
                values.add(b.coerceIn(0f, 1f))
            }
        }
        if (size < 2 || values.size < size * size * size * 3) return null
        return size to values.subList(0, size * size * size * 3).toFloatArray()
    }

    private fun sCurve(v: Float, amount: Float): Float {
        val c = v.coerceIn(0f, 1f)
        val s = c * c * (3f - 2f * c)
        return c + (s - c) * amount
    }

    private fun gradePixel(preset: GpuLutPreset, r0: Float, g0: Float, b0: Float): Triple<Float, Float, Float> {
        val luma = 0.2126f * r0 + 0.7152f * g0 + 0.0722f * b0
        return when (preset) {
            GpuLutPreset.NONE -> Triple(r0, g0, b0)
            GpuLutPreset.STUDIO_CLEAN -> {
                // Balanced neutral contrast, clean skin highlights, subtle shadow clarity
                val r = sCurve(r0, 0.26f) * 1.015f
                val g = sCurve(g0, 0.24f) * 1.005f
                val b = sCurve(b0, 0.24f) * 0.995f
                val sat = 1.06f
                Triple(luma + (r - luma) * sat, luma + (g - luma) * sat, luma + (b - luma) * sat)
            }
            GpuLutPreset.PORTRA_400 -> {
                // Creamy highlights, warm midtones, lifted matte shadows
                var r = (r0.pow(0.94f) * 1.045f + 0.018f)
                var g = (g0.pow(0.97f) * 1.005f + 0.015f)
                var b = (b0.pow(1.02f) * 0.945f + 0.022f)
                r = sCurve(r, 0.18f)
                g = sCurve(g, 0.18f)
                b = sCurve(b, 0.15f)
                val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
                val sat = 0.94f
                Triple(y + (r - y) * sat, y + (g - y) * sat, y + (b - y) * sat)
            }
            GpuLutPreset.FUJI_CLASSIC -> {
                // Subtle teal shadows, crisp greens, restrained warm reds
                var r = sCurve(r0, 0.34f) * (1.0f + (luma - 0.45f) * 0.08f)
                var g = sCurve(g0, 0.30f) * 1.01f
                var b = sCurve(b0, 0.28f) * (1.0f + (0.45f - luma) * 0.12f)
                val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
                val sat = 0.88f
                r = y + (r - y) * sat + 0.008f
                g = y + (g - y) * sat + 0.012f
                b = y + (b - y) * sat + 0.016f
                Triple(r, g, b)
            }
            GpuLutPreset.LEICA_MONO -> {
                // High-microcontrast Leica silver monochrome
                val m = (0.299f * r0 + 0.587f * g0 + 0.114f * b0).coerceIn(0f, 1f)
                val c = sCurve((m - 0.5f) * 1.24f + 0.5f, 0.32f)
                Triple(c * 0.995f, c, c * 1.005f)
            }
            GpuLutPreset.CINEMA_TEAL -> {
                // Teal shadows + warm golden skin highlights
                val shadowW = (1f - luma).coerceIn(0f, 1f)
                val highW = luma.coerceIn(0f, 1f)
                var r = sCurve(r0, 0.38f) - 0.045f * shadowW + 0.065f * highW
                var g = sCurve(g0, 0.34f) + 0.015f * shadowW + 0.012f * highW
                var b = sCurve(b0, 0.32f) + 0.075f * shadowW - 0.055f * highW
                val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
                Triple(y + (r - y) * 1.08f, y + (g - y) * 1.05f, y + (b - y) * 1.06f)
            }
        }
    }
}

object GpuEnhancePrefs {
    private const val PREFS = "cam60_gpu_prefs"

    fun load(context: Context): GpuEnhanceConfig {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lutId = sp.getInt("lutPreset", GpuLutPreset.NONE.id)
        val photoModeId = sp.getInt("photoComputeMode", PhotoComputeMode.SINGLE.id)
        return GpuEnhanceConfig(
            casSharpness = sp.getFloat("casSharpness", 0.25f).coerceIn(0f, 1f),
            temporalDenoise = sp.getFloat("temporalDenoise", 0f).coerceIn(0f, 1f),
            shadowLift = sp.getFloat("shadowLift", 0.12f).coerceIn(0f, 1f),
            bilateralDenoise = sp.getFloat("bilateralDenoise", 0.20f).coerceIn(0f, 1f),
            debanding = sp.getBoolean("debanding", true),
            gyroEis = sp.getBoolean("gyroEis", false),
            lutPreset = GpuLutPreset.entries.firstOrNull { it.id == lutId } ?: GpuLutPreset.NONE,
            lutIntensity = sp.getFloat("lutIntensity", 0.85f).coerceIn(0f, 1f),
            photoComputeMode = PhotoComputeMode.entries.firstOrNull { it.id == photoModeId } ?: PhotoComputeMode.SINGLE,
            burstFrameCount = sp.getInt("burstFrameCount", 4).coerceIn(2, 6)
        )
    }

    fun save(context: Context, cfg: GpuEnhanceConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("casSharpness", cfg.casSharpness)
            .putFloat("temporalDenoise", cfg.temporalDenoise)
            .putFloat("shadowLift", cfg.shadowLift)
            .putFloat("bilateralDenoise", cfg.bilateralDenoise)
            .putBoolean("debanding", cfg.debanding)
            .putBoolean("gyroEis", cfg.gyroEis)
            .putInt("lutPreset", cfg.lutPreset.id)
            .putFloat("lutIntensity", cfg.lutIntensity)
            .putInt("photoComputeMode", cfg.photoComputeMode.id)
            .putInt("burstFrameCount", cfg.burstFrameCount)
            .apply()
    }
}
