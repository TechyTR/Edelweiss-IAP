#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {
constexpr char kEngineVersion[] = "IAP Vision Core 0.5.0-rgb-iris";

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

// Extracts an RGB radial/angular + color feature vector around a single eye center in RGBA buffer.
extern "C"
JNIEXPORT jfloatArray JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_extractRgbIrisFeature(
    JNIEnv* env, jobject /* thiz */,
    jobject rgbaBuf, jint width, jint height,
    jfloat normCenterX, jfloat normCenterY, jfloat radiusPx
) {
    if (rgbaBuf == nullptr || width <= 0 || height <= 0 || radiusPx < 4.0f) {
        return nullptr;
    }
    const auto* rgba = static_cast<const uint8_t*>(env->GetDirectBufferAddress(rgbaBuf));
    const jlong cap = env->GetDirectBufferCapacity(rgbaBuf);
    if (rgba == nullptr || cap < static_cast<jlong>(width) * height * 4) {
        return nullptr;
    }

    const float cx = normCenterX * static_cast<float>(width);
    const float cy = normCenterY * static_cast<float>(height);
    const float rInner = std::max(2.0f, radiusPx * 0.25f);
    const float rOuter = std::max(rInner + 2.0f, radiusPx * 0.85f);

    constexpr int kAngles = 16;
    constexpr int kRings = 3;
    std::vector<float> feat;
    feat.reserve(kAngles * kRings + 4);

    double sumR = 0.0, sumG = 0.0, sumB = 0.0;
    uint64_t colorSamples = 0;

    for (int ring = 0; ring < kRings; ++ring) {
        const float t = (kRings == 1) ? 0.5f : static_cast<float>(ring) / static_cast<float>(kRings - 1);
        const float rad = rInner + t * (rOuter - rInner);
        for (int a = 0; a < kAngles; ++a) {
            const float angle = (2.0f * 3.14159265358979323846f * static_cast<float>(a)) /
                                static_cast<float>(kAngles);
            const int px = static_cast<int>(std::lround(cx + std::cos(angle) * rad));
            const int py = static_cast<int>(std::lround(cy + std::sin(angle) * rad));
            if (px < 0 || px >= width || py < 0 || py >= height) {
                feat.push_back(0.0f);
                continue;
            }
            const int64_t idx = (static_cast<int64_t>(py) * width + px) * 4;
            const float r = static_cast<float>(rgba[idx + 0]) / 255.0f;
            const float g = static_cast<float>(rgba[idx + 1]) / 255.0f;
            const float b = static_cast<float>(rgba[idx + 2]) / 255.0f;
            const float luma = 0.299f * r + 0.587f * g + 0.114f * b;

            sumR += r;
            sumG += g;
            sumB += b;
            ++colorSamples;

            feat.push_back(luma);
        }
    }

    if (colorSamples > 0) {
        const float meanR = static_cast<float>(sumR / static_cast<double>(colorSamples));
        const float meanG = static_cast<float>(sumG / static_cast<double>(colorSamples));
        const float meanB = static_cast<float>(sumB / static_cast<double>(colorSamples));
        const float denom = std::max(1e-4f, meanR + meanG + meanB);
        feat.push_back(meanR / denom);
        feat.push_back(meanG / denom);
        feat.push_back(meanB / denom);
        feat.push_back((meanR + meanG + meanB) / 3.0f);
    } else {
        feat.insert(feat.end(), {0.33f, 0.33f, 0.33f, 0.0f});
    }

    // L2 normalize so cosine similarity is scale-invariant under RGB lighting shifts.
    double normSq = 0.0;
    for (float v : feat) {
        normSq += static_cast<double>(v) * static_cast<double>(v);
    }
    const float invNorm = (normSq > 1e-9) ? static_cast<float>(1.0 / std::sqrt(normSq)) : 0.0f;
    for (float& v : feat) {
        v *= invNorm;
    }

    jfloatArray out = env->NewFloatArray(static_cast<jsize>(feat.size()));
    if (out != nullptr) {
        env->SetFloatArrayRegion(out, 0, static_cast<jsize>(feat.size()), feat.data());
    }
    return out;
}

extern "C"
JNIEXPORT jlong JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_stepAdaptivePollMs(
    JNIEnv* /* env */, jobject /* thiz */,
    jlong elapsedMs, jint faceCount, jint irisPoints, jfloat qualityScore
) {
    if (g_state.cooldownUntilMs >= 0 && elapsedMs < g_state.cooldownUntilMs) {
        g_state.powerState = 4;  // COOLDOWN
        return 350;
    }
    g_state.cooldownUntilMs = -1;

    if (faceCount > 0) {
        g_state.lastFaceSeenMs = elapsedMs;
    } else if (g_state.lastFaceSeenMs < 0 || (elapsedMs - g_state.lastFaceSeenMs) >= 3500) {
        g_state.powerState = 0;  // IDLE
        g_state.verifyStartedMs = -1;
        return 450;
    }

    // Single-eye (irisPoints >= 1) is accepted immediately into fast verification.
    if (irisPoints < 1 || qualityScore < 0.38f) {
        g_state.powerState = 1;  // WATCH
        return 140;
    }

    if (g_state.verifyStartedMs < 0) {
        g_state.verifyStartedMs = elapsedMs;
    }
    if ((elapsedMs - g_state.verifyStartedMs) >= 900) {
        g_state.verifyStartedMs = -1;
        g_state.cooldownUntilMs = elapsedMs + 2200;
        g_state.powerState = 4;  // COOLDOWN
        return 300;
    }

    g_state.powerState = 2;  // VERIFY
    return 70;
}
