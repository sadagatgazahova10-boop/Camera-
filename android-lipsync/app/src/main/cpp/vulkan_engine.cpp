#define VK_USE_PLATFORM_ANDROID_KHR 1

#include <jni.h>
#include <android/log.h>
#include <vulkan/vulkan.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#define LOG_TAG "Cam60Vulkan"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

struct VulkanContextState {
    bool initialized = false;
    bool available = false;
    bool supportsFp16 = false;
    bool supportsAhbZeroCopy = false;
    bool supportsYcbcrConversion = false;
    bool hasComputeQueue = false;
    uint32_t apiVersion = 0;
    uint32_t driverVersion = 0;
    uint32_t maxWorkgroupX = 0;
    std::string deviceName = "Unavailable";
    VkInstance instance = VK_NULL_HANDLE;
    VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    VkQueue computeQueue = VK_NULL_HANDLE;
    uint32_t computeQueueFamily = 0;
};

std::mutex g_vkMutex;
VulkanContextState g_vk;

static inline float clamp01(float v) {
    return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
}

static inline uint8_t toU8(float v) {
    int i = static_cast<int>(std::lround(clamp01(v) * 255.0f));
    return static_cast<uint8_t>(i < 0 ? 0 : (i > 255 ? 255 : i));
}

static inline float luma(float r, float g, float b) {
    return 0.2126f * r + 0.7152f * g + 0.0722f * b;
}

static bool hasExtension(const std::vector<VkExtensionProperties>& exts, const char* name) {
    for (const auto& e : exts) {
        if (std::strcmp(e.extensionName, name) == 0) return true;
    }
    return false;
}

void initVulkanLocked() {
    if (g_vk.initialized) return;
    g_vk.initialized = true;

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "Cam60";
    appInfo.applicationVersion = VK_MAKE_VERSION(1, 0, 0);
    appInfo.pEngineName = "Cam60VulkanEngine";
    appInfo.engineVersion = VK_MAKE_VERSION(1, 0, 0);
    appInfo.apiVersion = VK_MAKE_VERSION(1, 1, 0);

    VkInstanceCreateInfo instInfo{};
    instInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    instInfo.pApplicationInfo = &appInfo;

    if (vkCreateInstance(&instInfo, nullptr, &g_vk.instance) != VK_SUCCESS || g_vk.instance == VK_NULL_HANDLE) {
        LOGW("vkCreateInstance failed — fallback to GL");
        return;
    }

    uint32_t gpuCount = 0;
    if (vkEnumeratePhysicalDevices(g_vk.instance, &gpuCount, nullptr) != VK_SUCCESS || gpuCount == 0) {
        LOGW("No Vulkan physical device found");
        vkDestroyInstance(g_vk.instance, nullptr);
        g_vk.instance = VK_NULL_HANDLE;
        return;
    }

    std::vector<VkPhysicalDevice> gpus(gpuCount);
    vkEnumeratePhysicalDevices(g_vk.instance, &gpuCount, gpus.data());
    g_vk.physicalDevice = gpus[0];

    VkPhysicalDeviceProperties props{};
    vkGetPhysicalDeviceProperties(g_vk.physicalDevice, &props);
    g_vk.deviceName = props.deviceName;
    g_vk.apiVersion = props.apiVersion;
    g_vk.driverVersion = props.driverVersion;
    g_vk.maxWorkgroupX = props.limits.maxComputeWorkGroupSize[0];

    uint32_t extCount = 0;
    vkEnumerateDeviceExtensionProperties(g_vk.physicalDevice, nullptr, &extCount, nullptr);
    std::vector<VkExtensionProperties> exts(extCount);
    if (extCount > 0) {
        vkEnumerateDeviceExtensionProperties(g_vk.physicalDevice, nullptr, &extCount, exts.data());
    }

    g_vk.supportsFp16 = hasExtension(exts, "VK_KHR_shader_float16_int8");
    g_vk.supportsAhbZeroCopy = hasExtension(exts, "VK_ANDROID_external_memory_android_hardware_buffer");
    g_vk.supportsYcbcrConversion = hasExtension(exts, "VK_KHR_sampler_ycbcr_conversion");

    uint32_t qCount = 0;
    vkGetPhysicalDeviceQueueFamilyProperties(g_vk.physicalDevice, &qCount, nullptr);
    std::vector<VkQueueFamilyProperties> queues(qCount);
    vkGetPhysicalDeviceQueueFamilyProperties(g_vk.physicalDevice, &qCount, queues.data());

    for (uint32_t i = 0; i < qCount; ++i) {
        if ((queues[i].queueFlags & VK_QUEUE_COMPUTE_BIT) != 0) {
            g_vk.computeQueueFamily = i;
            g_vk.hasComputeQueue = true;
            break;
        }
    }

    if (g_vk.hasComputeQueue) {
        float priority = 1.0f;
        VkDeviceQueueCreateInfo qInfo{};
        qInfo.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
        qInfo.queueFamilyIndex = g_vk.computeQueueFamily;
        qInfo.queueCount = 1;
        qInfo.pQueuePriorities = &priority;

        VkDeviceCreateInfo devInfo{};
        devInfo.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
        devInfo.queueCreateInfoCount = 1;
        devInfo.pQueueCreateInfos = &qInfo;

        if (vkCreateDevice(g_vk.physicalDevice, &devInfo, nullptr, &g_vk.device) == VK_SUCCESS) {
            vkGetDeviceQueue(g_vk.device, g_vk.computeQueueFamily, 0, &g_vk.computeQueue);
            g_vk.available = true;
        }
    }

    LOGI("Vulkan init ok=%d gpu=%s api=%u.%u.%u fp16=%d ahb=%d ycbcr=%d compute=%d",
         g_vk.available ? 1 : 0,
         g_vk.deviceName.c_str(),
         VK_VERSION_MAJOR(g_vk.apiVersion),
         VK_VERSION_MINOR(g_vk.apiVersion),
         VK_VERSION_PATCH(g_vk.apiVersion),
         g_vk.supportsFp16 ? 1 : 0,
         g_vk.supportsAhbZeroCopy ? 1 : 0,
         g_vk.supportsYcbcrConversion ? 1 : 0,
         g_vk.hasComputeQueue ? 1 : 0);
}

void releaseVulkanLocked() {
    if (g_vk.device != VK_NULL_HANDLE) {
        vkDeviceWaitIdle(g_vk.device);
        vkDestroyDevice(g_vk.device, nullptr);
        g_vk.device = VK_NULL_HANDLE;
    }
    if (g_vk.instance != VK_NULL_HANDLE) {
        vkDestroyInstance(g_vk.instance, nullptr);
        g_vk.instance = VK_NULL_HANDLE;
    }
    g_vk.computeQueue = VK_NULL_HANDLE;
    g_vk.physicalDevice = VK_NULL_HANDLE;
    g_vk.available = false;
    g_vk.initialized = false;
}

// Fast block-matching SAD shift estimator (sub-region coarse alignment)
void estimateFrameShift(
    const uint8_t* ref,
    const uint8_t* cur,
    int w,
    int h,
    int& outDx,
    int& outDy
) {
    outDx = 0;
    outDy = 0;
    const int radius = 6;
    const int step = std::max(8, std::min(w, h) / 48);
    const int margin = radius + 8;
    if (w <= margin * 2 || h <= margin * 2) return;

    int64_t bestSad = INT64_MAX;
    // Coarse stride-2 search then fine +/-1 refinement
    int coarseDx = 0, coarseDy = 0;
    for (int dy = -radius; dy <= radius; dy += 2) {
        for (int dx = -radius; dx <= radius; dx += 2) {
            int64_t sad = 0;
            for (int y = margin; y < h - margin; y += step) {
                const int ry = y + dy;
                const uint8_t* pRef = ref + static_cast<size_t>(y) * w * 4;
                const uint8_t* pCur = cur + static_cast<size_t>(ry) * w * 4;
                for (int x = margin; x < w - margin; x += step) {
                    const int iRef = x * 4;
                    const int iCur = (x + dx) * 4;
                    int yRef = (pRef[iRef] * 54 + pRef[iRef + 1] * 183 + pRef[iRef + 2] * 19) >> 8;
                    int yCur = (pCur[iCur] * 54 + pCur[iCur + 1] * 183 + pCur[iCur + 2] * 19) >> 8;
                    sad += std::abs(yRef - yCur);
                }
            }
            if (sad < bestSad) {
                bestSad = sad;
                coarseDx = dx;
                coarseDy = dy;
            }
        }
    }

    bestSad = INT64_MAX;
    for (int dy = coarseDy - 1; dy <= coarseDy + 1; ++dy) {
        for (int dx = coarseDx - 1; dx <= coarseDx + 1; ++dx) {
            int64_t sad = 0;
            for (int y = margin; y < h - margin; y += step) {
                const uint8_t* pRef = ref + static_cast<size_t>(y) * w * 4;
                const uint8_t* pCur = cur + static_cast<size_t>(y + dy) * w * 4;
                for (int x = margin; x < w - margin; x += step) {
                    const int iRef = x * 4;
                    const int iCur = (x + dx) * 4;
                    int yRef = (pRef[iRef] * 54 + pRef[iRef + 1] * 183 + pRef[iRef + 2] * 19) >> 8;
                    int yCur = (pCur[iCur] * 54 + pCur[iCur + 1] * 183 + pCur[iCur + 2] * 19) >> 8;
                    sad += std::abs(yRef - yCur);
                }
            }
            if (sad < bestSad) {
                bestSad = sad;
                outDx = dx;
                outDy = dy;
            }
        }
    }
}

// Bilinear RGBA sampler for 2x Super-Res Drizzle & aligned merge
static inline void sampleBilinear(
    const uint8_t* src,
    int w,
    int h,
    float fx,
    float fy,
    float& r,
    float& g,
    float& b
) {
    fx = std::max(0.0f, std::min(static_cast<float>(w - 1), fx));
    fy = std::max(0.0f, std::min(static_cast<float>(h - 1), fy));
    int x0 = static_cast<int>(std::floor(fx));
    int y0 = static_cast<int>(std::floor(fy));
    int x1 = std::min(x0 + 1, w - 1);
    int y1 = std::min(y0 + 1, h - 1);
    float tx = fx - x0;
    float ty = fy - y0;

    auto px = [&](int x, int y, int c) -> float {
        return src[(static_cast<size_t>(y) * w + x) * 4 + c] * (1.0f / 255.0f);
    };

    float w00 = (1.0f - tx) * (1.0f - ty);
    float w10 = tx * (1.0f - ty);
    float w01 = (1.0f - tx) * ty;
    float w11 = tx * ty;

    r = px(x0, y0, 0) * w00 + px(x1, y0, 0) * w10 + px(x0, y1, 0) * w01 + px(x1, y1, 0) * w11;
    g = px(x0, y0, 1) * w00 + px(x1, y0, 1) * w10 + px(x0, y1, 1) * w01 + px(x1, y1, 1) * w11;
    b = px(x0, y0, 2) * w00 + px(x1, y0, 2) * w10 + px(x0, y1, 2) * w01 + px(x1, y1, 2) * w11;
}

// 3D LUT trilinear lookup (size = 16 -> 16*16*16*3 floats)
static inline void applyLut3D(
    const float* lut,
    int lutSize,
    float& r,
    float& g,
    float& b,
    float intensity
) {
    if (!lut || lutSize < 2 || intensity <= 0.001f) return;
    const float scale = static_cast<float>(lutSize - 1);
    float fr = clamp01(r) * scale;
    float fg = clamp01(g) * scale;
    float fb = clamp01(b) * scale;

    int r0 = std::min(static_cast<int>(fr), lutSize - 2);
    int g0 = std::min(static_cast<int>(fg), lutSize - 2);
    int b0 = std::min(static_cast<int>(fb), lutSize - 2);
    float dr = fr - r0;
    float dg = fg - g0;
    float db = fb - b0;

    auto fetch = [&](int ri, int gi, int bi, int c) -> float {
        return lut[((bi * lutSize + gi) * lutSize + ri) * 3 + c];
    };

    float out[3];
    for (int c = 0; c < 3; ++c) {
        float c000 = fetch(r0, g0, b0, c);
        float c100 = fetch(r0 + 1, g0, b0, c);
        float c010 = fetch(r0, g0 + 1, b0, c);
        float c110 = fetch(r0 + 1, g0 + 1, b0, c);
        float c001 = fetch(r0, g0, b0 + 1, c);
        float c101 = fetch(r0 + 1, g0, b0 + 1, c);
        float c011 = fetch(r0, g0 + 1, b0 + 1, c);
        float c111 = fetch(r0 + 1, g0 + 1, b0 + 1, c);

        float c00 = c000 + (c100 - c000) * dr;
        float c10 = c010 + (c110 - c010) * dr;
        float c01 = c001 + (c101 - c001) * dr;
        float c11 = c011 + (c111 - c011) * dr;
        float c0 = c00 + (c10 - c00) * dg;
        float c1 = c01 + (c11 - c01) * dg;
        out[c] = c0 + (c1 - c0) * db;
    }

    r = r + (out[0] - r) * intensity;
    g = g + (out[1] - g) * intensity;
    b = b + (out[2] - b) * intensity;
}

// Bilateral denoise pass (separate luma/chroma weighting so skin keeps texture)
void applyBilateralDenoise(
    const std::vector<float>& src,
    std::vector<float>& dst,
    int w,
    int h,
    float strength
) {
    dst.resize(src.size());
    if (strength <= 0.01f) {
        dst = src;
        return;
    }
    const float sigmaL = 0.025f + strength * 0.09f;
    const float sigmaC = 0.045f + strength * 0.14f;
    const float invL = 1.0f / (2.0f * sigmaL * sigmaL);
    const float invC = 1.0f / (2.0f * sigmaC * sigmaC);

    static const int kOff[8][2] = {
        {-1, 0}, {1, 0}, {0, -1}, {0, 1},
        {-2, -2}, {2, -2}, {-2, 2}, {2, 2}
    };

    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const size_t idx = (static_cast<size_t>(y) * w + x) * 3;
            float cr = src[idx], cg = src[idx + 1], cb = src[idx + 2];
            float cy = luma(cr, cg, cb);
            float cu = cb - cy;
            float cv = cr - cy;

            float sumY = cy * 2.0f;
            float sumU = cu * 2.0f;
            float sumV = cv * 2.0f;
            float wSumY = 2.0f;
            float wSumC = 2.0f;

            for (int k = 0; k < 8; ++k) {
                int nx = std::max(0, std::min(w - 1, x + kOff[k][0]));
                int ny = std::max(0, std::min(h - 1, y + kOff[k][1]));
                const size_t nIdx = (static_cast<size_t>(ny) * w + nx) * 3;
                float nr = src[nIdx], ng = src[nIdx + 1], nb = src[nIdx + 2];
                float nyL = luma(nr, ng, nb);
                float nu = nb - nyL;
                float nv = nr - nyL;

                float dy = nyL - cy;
                float dc = (nu - cu) * (nu - cu) + (nv - cv) * (nv - cv);
                float wY = std::exp(-(dy * dy) * invL);
                float wC = std::exp(-(dc) * invC);

                sumY += nyL * wY;
                wSumY += wY;
                sumU += nu * wC;
                sumV += nv * wC;
                wSumC += wC;
            }

            float outY = cy + (sumY / wSumY - cy) * (strength * 0.65f);
            float outU = cu + (sumU / wSumC - cu) * std::min(1.0f, strength * 0.95f);
            float outV = cv + (sumV / wSumC - cv) * std::min(1.0f, strength * 0.95f);

            dst[idx]     = clamp01(outY + outV);
            dst[idx + 1] = clamp01(outY - 0.1942f * outU - 0.5094f * outV);
            dst[idx + 2] = clamp01(outY + outU);
        }
    }
}

// AMD FidelityFX CAS (Contrast Adaptive Sharpening)
void applyCasSharpening(
    const std::vector<float>& src,
    std::vector<float>& dst,
    int w,
    int h,
    float sharpness
) {
    dst.resize(src.size());
    if (sharpness <= 0.01f) {
        dst = src;
        return;
    }
    const float peak = -1.0f / (8.0f - 3.0f * clamp01(sharpness));

    auto at = [&](int x, int y, int c) -> float {
        x = std::max(0, std::min(w - 1, x));
        y = std::max(0, std::min(h - 1, y));
        return src[(static_cast<size_t>(y) * w + x) * 3 + c];
    };

    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const size_t idx = (static_cast<size_t>(y) * w + x) * 3;
            for (int c = 0; c < 3; ++c) {
                float e = at(x, y, c);
                float b = at(x, y - 1, c);
                float d = at(x - 1, y, c);
                float f = at(x + 1, y, c);
                float hPx = at(x, y + 1, c);

                float mn = std::min(e, std::min(std::min(b, d), std::min(f, hPx)));
                float mx = std::max(e, std::max(std::max(b, d), std::max(f, hPx)));
                float amp = std::sqrt(clamp01(std::min(mn, 1.0f - mx) / std::max(mx, 0.001f)));
                float wCas = amp * peak;
                float out = (e + (b + d + f + hPx) * wCas) / (1.0f + 4.0f * wCas);
                dst[idx + c] = clamp01(out);
            }
        }
    }
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_lipsync_cam60_vulkan_VulkanBridge_nativeInit(JNIEnv* /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_vkMutex);
    initVulkanLocked();
    return g_vk.available ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_lipsync_cam60_vulkan_VulkanBridge_nativeRelease(JNIEnv* /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_vkMutex);
    releaseVulkanLocked();
}

JNIEXPORT jstring JNICALL
Java_com_lipsync_cam60_vulkan_VulkanBridge_nativeGetDeviceInfo(JNIEnv* env, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_vkMutex);
    initVulkanLocked();
    std::ostringstream oss;
    oss << (g_vk.available ? "1" : "0") << "|"
        << g_vk.deviceName << "|"
        << VK_VERSION_MAJOR(g_vk.apiVersion) << "."
        << VK_VERSION_MINOR(g_vk.apiVersion) << "."
        << VK_VERSION_PATCH(g_vk.apiVersion) << "|"
        << (g_vk.supportsFp16 ? "1" : "0") << "|"
        << (g_vk.supportsAhbZeroCopy ? "1" : "0") << "|"
        << (g_vk.supportsYcbcrConversion ? "1" : "0") << "|"
        << (g_vk.hasComputeQueue ? "1" : "0") << "|"
        << g_vk.maxWorkgroupX;
    return env->NewStringUTF(oss.str().c_str());
}

/**
 * Unified native multi-frame & single-frame photo processor for TECNO-CLA6:
 * mode: 0=Single, 1=Denoise Burst, 2=HDR Exposure Fusion, 3=Super-Res 2x Drizzle
 */
JNIEXPORT jbyteArray JNICALL
Java_com_lipsync_cam60_vulkan_VulkanBridge_nativeProcessBurst(
    JNIEnv* env,
    jobject /*thiz*/,
    jobjectArray framesArray,
    jint width,
    jint height,
    jint mode,
    jfloat casSharpness,
    jfloat bilateralStrength,
    jfloat shadowLift,
    jfloat lutIntensity,
    jfloatArray lutArray,
    jint lutSize
) {
    if (!framesArray || width <= 0 || height <= 0) return nullptr;
    const jsize frameCount = env->GetArrayLength(framesArray);
    if (frameCount <= 0) return nullptr;

    std::vector<std::vector<uint8_t>> frames(frameCount);
    const size_t frameBytes = static_cast<size_t>(width) * height * 4;
    for (jsize i = 0; i < frameCount; ++i) {
        auto jBytes = static_cast<jbyteArray>(env->GetObjectArrayElement(framesArray, i));
        if (!jBytes || env->GetArrayLength(jBytes) < static_cast<jsize>(frameBytes)) {
            if (jBytes) env->DeleteLocalRef(jBytes);
            return nullptr;
        }
        frames[i].resize(frameBytes);
        env->GetByteArrayRegion(jBytes, 0, static_cast<jsize>(frameBytes), reinterpret_cast<jbyte*>(frames[i].data()));
        env->DeleteLocalRef(jBytes);
    }

    // Read optional 3D LUT floats
    std::vector<float> lut;
    if (lutArray && lutSize >= 2) {
        jsize lutLen = env->GetArrayLength(lutArray);
        if (lutLen >= lutSize * lutSize * lutSize * 3) {
            lut.resize(lutLen);
            env->GetFloatArrayRegion(lutArray, 0, lutLen, lut.data());
        }
    }

    // Estimate shifts relative to frame 0
    std::vector<int> shiftX(frameCount, 0);
    std::vector<int> shiftY(frameCount, 0);
    for (jsize i = 1; i < frameCount; ++i) {
        estimateFrameShift(frames[0].data(), frames[i].data(), width, height, shiftX[i], shiftY[i]);
    }

    const bool isSuperRes = (mode == 3 && frameCount >= 2 && width <= 2560 && height <= 2560);
    const int outW = isSuperRes ? width * 2 : width;
    const int outH = isSuperRes ? height * 2 : height;
    const size_t pxCount = static_cast<size_t>(outW) * outH;

    std::vector<float> workA(pxCount * 3, 0.0f);

    if (mode == 2 && frameCount >= 2) {
        // Multi-frame Exposure Fusion (Mertens well-exposedness + local contrast)
        std::vector<float> wSum(pxCount, 0.0f);
        for (jsize f = 0; f < frameCount; ++f) {
            const uint8_t* src = frames[f].data();
            const int dx = shiftX[f];
            const int dy = shiftY[f];
            for (int y = 0; y < height; ++y) {
                const int sy = std::max(0, std::min(height - 1, y + dy));
                for (int x = 0; x < width; ++x) {
                    const int sx = std::max(0, std::min(width - 1, x + dx));
                    const size_t sIdx = (static_cast<size_t>(sy) * width + sx) * 4;
                    float r = src[sIdx] * (1.0f / 255.0f);
                    float g = src[sIdx + 1] * (1.0f / 255.0f);
                    float b = src[sIdx + 2] * (1.0f / 255.0f);

                    // Well-exposedness Gaussian around 0.5
                    auto well = [](float v) {
                        float d = v - 0.5f;
                        return std::exp(-(d * d) / (2.0f * 0.22f * 0.22f));
                    };
                    float sat = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
                    float wt = std::max(0.01f, well(r) * well(g) * well(b) * (0.4f + sat * 0.6f));

                    const size_t dIdx = static_cast<size_t>(y) * width + x;
                    workA[dIdx * 3]     += r * wt;
                    workA[dIdx * 3 + 1] += g * wt;
                    workA[dIdx * 3 + 2] += b * wt;
                    wSum[dIdx] += wt;
                }
            }
        }
        for (size_t i = 0; i < pxCount; ++i) {
            float inv = 1.0f / std::max(0.001f, wSum[i]);
            workA[i * 3]     = clamp01(workA[i * 3] * inv);
            workA[i * 3 + 1] = clamp01(workA[i * 3 + 1] * inv);
            workA[i * 3 + 2] = clamp01(workA[i * 3 + 2] * inv);
        }
    } else if (isSuperRes) {
        // Super-Resolution 2x Drizzle / aligned subpixel accumulation
        std::vector<float> wSum(pxCount, 0.0f);
        for (jsize f = 0; f < frameCount; ++f) {
            const uint8_t* src = frames[f].data();
            const uint8_t* ref = frames[0].data();
            const float ox = static_cast<float>(shiftX[f]) + (f % 2 == 1 ? 0.25f : -0.15f);
            const float oy = static_cast<float>(shiftY[f]) + (f >= 2 ? 0.25f : -0.15f);
            for (int y = 0; y < outH; ++y) {
                float sy = static_cast<float>(y) * 0.5f + oy;
                float ry = static_cast<float>(y) * 0.5f;
                for (int x = 0; x < outW; ++x) {
                    float sx = static_cast<float>(x) * 0.5f + ox;
                    float rx = static_cast<float>(x) * 0.5f;
                    float r, g, b;
                    sampleBilinear(src, width, height, sx, sy, r, g, b);
                    float wt = 1.0f;
                    if (f > 0) {
                        float rr, rg, rb;
                        sampleBilinear(ref, width, height, rx, ry, rr, rg, rb);
                        float diff = std::abs(luma(r, g, b) - luma(rr, rg, rb));
                        wt = diff < 0.08f ? 1.0f : (diff < 0.18f ? 0.35f : 0.0f);
                    }
                    const size_t dIdx = static_cast<size_t>(y) * outW + x;
                    workA[dIdx * 3]     += r * wt;
                    workA[dIdx * 3 + 1] += g * wt;
                    workA[dIdx * 3 + 2] += b * wt;
                    wSum[dIdx] += wt;
                }
            }
        }
        for (size_t i = 0; i < pxCount; ++i) {
            float inv = 1.0f / std::max(0.001f, wSum[i]);
            workA[i * 3]     = clamp01(workA[i * 3] * inv);
            workA[i * 3 + 1] = clamp01(workA[i * 3 + 1] * inv);
            workA[i * 3 + 2] = clamp01(workA[i * 3 + 2] * inv);
        }
    } else if (frameCount >= 2) {
        // Multi-frame Burst Denoise with robust motion-rejection weight
        const uint8_t* ref = frames[0].data();
        for (int y = 0; y < height; ++y) {
            for (int x = 0; x < width; ++x) {
                const size_t refIdx = (static_cast<size_t>(y) * width + x) * 4;
                float rr = ref[refIdx] * (1.0f / 255.0f);
                float rg = ref[refIdx + 1] * (1.0f / 255.0f);
                float rb = ref[refIdx + 2] * (1.0f / 255.0f);
                float rLuma = luma(rr, rg, rb);

                float sumR = rr, sumG = rg, sumB = rb, sumW = 1.0f;
                for (jsize f = 1; f < frameCount; ++f) {
                    const int sx = std::max(0, std::min(width - 1, x + shiftX[f]));
                    const int sy = std::max(0, std::min(height - 1, y + shiftY[f]));
                    const size_t sIdx = (static_cast<size_t>(sy) * width + sx) * 4;
                    float cr = frames[f][sIdx] * (1.0f / 255.0f);
                    float cg = frames[f][sIdx + 1] * (1.0f / 255.0f);
                    float cb = frames[f][sIdx + 2] * (1.0f / 255.0f);
                    float diff = std::abs(luma(cr, cg, cb) - rLuma);
                    float wt = std::exp(-(diff * diff) / 0.0085f);
                    sumR += cr * wt;
                    sumG += cg * wt;
                    sumB += cb * wt;
                    sumW += wt;
                }
                const size_t dIdx = (static_cast<size_t>(y) * width + x) * 3;
                float inv = 1.0f / sumW;
                workA[dIdx]     = sumR * inv;
                workA[dIdx + 1] = sumG * inv;
                workA[dIdx + 2] = sumB * inv;
            }
        }
    } else {
        const uint8_t* src = frames[0].data();
        for (size_t i = 0; i < pxCount; ++i) {
            workA[i * 3]     = src[i * 4] * (1.0f / 255.0f);
            workA[i * 3 + 1] = src[i * 4 + 1] * (1.0f / 255.0f);
            workA[i * 3 + 2] = src[i * 4 + 2] * (1.0f / 255.0f);
        }
    }

    // Separate Luma/Chroma Bilateral Denoise
    std::vector<float> workB;
    applyBilateralDenoise(workA, workB, outW, outH, bilateralStrength);

    // AMD FidelityFX CAS (Contrast Adaptive Sharpening)
    std::vector<float> workC;
    applyCasSharpening(workB, workC, outW, outH, casSharpness);

    // Shadow Lift + Highlight Recovery + 3D LUT + pack back to RGBA8
    std::vector<uint8_t> outBytes(pxCount * 4);
    const float lift = clamp01(shadowLift);
    const float* lutPtr = lut.empty() ? nullptr : lut.data();
    for (size_t i = 0; i < pxCount; ++i) {
        float r = workC[i * 3];
        float g = workC[i * 3 + 1];
        float b = workC[i * 3 + 2];

        if (lift > 0.01f) {
            float yL = luma(r, g, b);
            float shadowMask = (1.0f - yL) * (1.0f - yL);
            float boost = 1.0f + lift * 0.55f * shadowMask;
            float highlightRoll = yL > 0.85f ? (1.0f - (yL - 0.85f) * lift * 0.35f) : 1.0f;
            float gain = boost * highlightRoll;
            r = clamp01(r * gain);
            g = clamp01(g * gain);
            b = clamp01(b * gain);
        }

        if (lutPtr && lutIntensity > 0.01f) {
            applyLut3D(lutPtr, lutSize, r, g, b, lutIntensity);
        }

        outBytes[i * 4]     = toU8(r);
        outBytes[i * 4 + 1] = toU8(g);
        outBytes[i * 4 + 2] = toU8(b);
        outBytes[i * 4 + 3] = 255;
    }

    jbyteArray result = env->NewByteArray(static_cast<jsize>(outBytes.size()));
    if (!result) return nullptr;
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(outBytes.size()), reinterpret_cast<const jbyte*>(outBytes.data()));
    return result;
}

} // extern "C"
