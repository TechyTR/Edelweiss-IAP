#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>

namespace {
constexpr char kEngineVersion[] = "IAP Vision Core 0.4.0-adaptive";

inline uint8_t clamp_u8(int v) {
    return static_cast<uint8_t>(std::clamp(v, 0, 255));
}

struct NativeAdaptiveState {
    int powerState = 0;  // 0:IDLE, 1:WATCH, 2:VERIFY, 3:LEARN, 4:COOLDOWN
    int64_t lastFaceSeenMs = -1;
    int64_t verifyStartedMs = -1;
    int64_t cooldownUntilMs = -1;
};

NativeAdaptiveState g_state;
}  // namespace

extern "C"
JNIEXPORT jstring JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_engineVersion(
    JNIEnv* env, jobject /* thiz */
) {
    return env->NewStringUTF(kEngineVersion);
}

extern "C"
JNIEXPORT jfloat JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_frameLumaQualityDirect(
    JNIEnv* env, jobject /* thiz */, jobject yBuffer,
    jint width, jint height, jint rowStride, jint pixelStride, jint step
) {
    if (yBuffer == nullptr || width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) {
        return 0.0f;
    }
    auto* base = static_cast<const uint8_t*>(env->GetDirectBufferAddress(yBuffer));
    const jlong capacity = env->GetDirectBufferCapacity(yBuffer);
    if (base == nullptr || capacity <= 0) return 0.0f;

    const int strideStep = std::max(1, step);
    double sum = 0.0;
    double sumSq = 0.0;
    uint64_t samples = 0;

    for (int y = 0; y < height; y += strideStep) {
        const int64_t rowOffset = static_cast<int64_t>(y) * rowStride;
        for (int x = 0; x < width; x += strideStep) {
            const int64_t idx = rowOffset + static_cast<int64_t>(x) * pixelStride;
            if (idx < 0 || idx >= capacity) continue;
            const double v = static_cast<double>(base[idx]);
            sum += v;
            sumSq += v * v;
            ++samples;
        }
    }

    if (samples < 64) return 0.0f;
    const double mean = sum / static_cast<double>(samples);
    const double variance = std::max(
        0.0, sumSq / static_cast<double>(samples) - mean * mean);
    const double contrast = std::sqrt(variance);

    const double exposure = std::clamp(1.0 - std::abs(mean - 128.0) / 128.0, 0.0, 1.0);
    const double detail = std::clamp(contrast / 64.0, 0.0, 1.0);
    return static_cast<jfloat>(exposure * detail);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_yuv420ToRgbaDirect(
    JNIEnv* env, jobject /* thiz */,
    jobject yBuf, jint yRowStride, jint yPixelStride,
    jobject uBuf, jint uRowStride, jint uPixelStride,
    jobject vBuf, jint vRowStride, jint vPixelStride,
    jobject outRgbaBuf, jint width, jint height
) {
    if (!yBuf || !uBuf || !vBuf || !outRgbaBuf || width <= 0 || height <= 0) {
        return JNI_FALSE;
    }
    const auto* yPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(yBuf));
    const auto* uPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(uBuf));
    const auto* vPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(vBuf));
    auto* rgbaPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(outRgbaBuf));
    const jlong outCap = env->GetDirectBufferCapacity(outRgbaBuf);

    if (!yPtr || !uPtr || !vPtr || !rgbaPtr) return JNI_FALSE;
    const jlong needed = static_cast<jlong>(width) * height * 4;
    if (outCap < needed) return JNI_FALSE;

    for (int y = 0; y < height; ++y) {
        const int uvY = y >> 1;
        const int64_t yRow = static_cast<int64_t>(y) * yRowStride;
        const int64_t uRow = static_cast<int64_t>(uvY) * uRowStride;
        const int64_t vRow = static_cast<int64_t>(uvY) * vRowStride;
        const int64_t outRow = static_cast<int64_t>(y) * width * 4;

        for (int x = 0; x < width; ++x) {
            const int uvX = x >> 1;
            const int Y = static_cast<int>(yPtr[yRow + static_cast<int64_t>(x) * yPixelStride]) - 16;
            const int U = static_cast<int>(uPtr[uRow + static_cast<int64_t>(uvX) * uPixelStride]) - 128;
            const int V = static_cast<int>(vPtr[vRow + static_cast<int64_t>(uvX) * vPixelStride]) - 128;

            const int c298 = 298 * std::max(0, Y);
            const int r = (c298 + 409 * V + 128) >> 8;
            const int g = (c298 - 100 * U - 208 * V + 128) >> 8;
            const int b = (c298 + 516 * U + 128) >> 8;

            const int64_t dst = outRow + static_cast<int64_t>(x) * 4;
            rgbaPtr[dst + 0] = clamp_u8(r);
            rgbaPtr[dst + 1] = clamp_u8(g);
            rgbaPtr[dst + 2] = clamp_u8(b);
            rgbaPtr[dst + 3] = 255;
        }
    }
    return JNI_TRUE;
}

// Updates the adaptive power state machine and returns the recommended next poll interval (ms).
extern "C"
JNIEXPORT jlong JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_stepAdaptivePollMs(
    JNIEnv* /* env */, jobject /* thiz */,
    jlong elapsedMs, jint faceCount, jint irisPoints, jfloat qualityScore
) {
    if (g_state.cooldownUntilMs >= 0 && elapsedMs < g_state.cooldownUntilMs) {
        g_state.powerState = 4;  // COOLDOWN
        return 450;
    }
    g_state.cooldownUntilMs = -1;

    if (faceCount > 0) {
        g_state.lastFaceSeenMs = elapsedMs;
    } else if (g_state.lastFaceSeenMs < 0 || (elapsedMs - g_state.lastFaceSeenMs) >= 4000) {
        g_state.powerState = 0;  // IDLE
        g_state.verifyStartedMs = -1;
        return 500;
    }

    if (irisPoints < 1 || qualityScore < 0.45f) {
        g_state.powerState = 1;  // WATCH
        return 180;
    }

    if (g_state.verifyStartedMs < 0) {
        g_state.verifyStartedMs = elapsedMs;
    }
    if ((elapsedMs - g_state.verifyStartedMs) >= 1500) {
        g_state.verifyStartedMs = -1;
        g_state.cooldownUntilMs = elapsedMs + 3000;
        g_state.powerState = 4;  // COOLDOWN
        return 350;
    }

    g_state.powerState = 2;  // VERIFY
    return 90;
}
