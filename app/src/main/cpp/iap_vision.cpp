#include <jni.h>
#include <android/bitmap.h>
#include "iap_identity_core.h"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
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
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_engineVersion(
    JNIEnv* env, jobject /* thiz */
) {
    return env->NewStringUTF(kEngineVersion);
}

extern "C"
JNIEXPORT jfloat JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_frameLumaQualityDirect(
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
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_yuv420ToRgbaDirect(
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
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_extractRgbIrisFeature(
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
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_stepAdaptivePollMs(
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


extern "C"
JNIEXPORT jlong JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineCreate(
    JNIEnv* /* env */, jobject /* thiz */, jint capacity
) {
    const size_t safe_capacity = capacity > 0 ? static_cast<size_t>(capacity) : 32U;
    auto* engine = iap_proto_engine_new(safe_capacity);
    return reinterpret_cast<jlong>(engine);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineDestroy(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine != nullptr) iap_proto_engine_free(engine);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineEnroll(
    JNIEnv* env, jobject /* thiz */, jlong handle, jfloatArray vector
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine == nullptr || vector == nullptr) return JNI_FALSE;
    const jsize length = env->GetArrayLength(vector);
    if (length <= 0 || length > 512) return JNI_FALSE;
    jfloat* values = env->GetFloatArrayElements(vector, nullptr);
    if (values == nullptr) return JNI_FALSE;
    const uint8_t accepted = iap_proto_enroll(engine, values, static_cast<size_t>(length));
    env->ReleaseFloatArrayElements(vector, values, JNI_ABORT);
    return accepted ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jfloat JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineSimilarity(
    JNIEnv* env, jobject /* thiz */, jlong handle, jfloatArray vector
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine == nullptr || vector == nullptr) return -2.0f;
    const jsize length = env->GetArrayLength(vector);
    if (length <= 0 || length > 512) return -2.0f;
    jfloat* values = env->GetFloatArrayElements(vector, nullptr);
    if (values == nullptr) return -2.0f;
    float similarity = 0.0f;
    const uint8_t ok = iap_proto_similarity(
        engine, values, static_cast<size_t>(length), &similarity);
    env->ReleaseFloatArrayElements(vector, values, JNI_ABORT);
    return ok ? similarity : -2.0f;
}

extern "C"
JNIEXPORT jfloatArray JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_extractRgbIrisFeatureFromBitmap(
    JNIEnv* env, jobject /* thiz */, jobject bitmap,
    jfloat normCenterX, jfloat normCenterY, jfloat diameterPx
) {
    if (bitmap == nullptr || !std::isfinite(normCenterX) ||
        !std::isfinite(normCenterY) || !std::isfinite(diameterPx) ||
        normCenterX < 0.0f || normCenterX > 1.0f ||
        normCenterY < 0.0f || normCenterY > 1.0f || diameterPx < 8.0f) {
        return nullptr;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.width == 0 || info.height == 0 ||
        (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 &&
         info.format != ANDROID_BITMAP_FORMAT_RGB_565)) {
        return nullptr;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS ||
        pixels == nullptr) {
        return nullptr;
    }

    constexpr int kAngles = 16;
    constexpr int kRings = 3;
    std::vector<float> feature;
    feature.reserve(kAngles * kRings + 4);
    const float cx = normCenterX * static_cast<float>(info.width);
    const float cy = normCenterY * static_cast<float>(info.height);
    const float radius = diameterPx * 0.5f;
    const float inner = std::max(1.0f, radius * 0.25f);
    const float outer = std::max(inner + 1.0f, radius * 0.85f);
    double sumR = 0.0, sumG = 0.0, sumB = 0.0;
    int samples = 0;

    for (int ring = 0; ring < kRings; ++ring) {
        const float t = static_cast<float>(ring) / static_cast<float>(kRings - 1);
        const float rad = inner + t * (outer - inner);
        for (int angleIndex = 0; angleIndex < kAngles; ++angleIndex) {
            const float angle = 6.28318530718f * static_cast<float>(angleIndex) /
                                static_cast<float>(kAngles);
            const int x = static_cast<int>(std::lround(cx + std::cos(angle) * rad));
            const int y = static_cast<int>(std::lround(cy + std::sin(angle) * rad));
            if (x < 0 || y < 0 || x >= static_cast<int>(info.width) ||
                y >= static_cast<int>(info.height)) {
                feature.push_back(0.0f);
                continue;
            }

            uint8_t r = 0, g = 0, b = 0;
            if (info.format == ANDROID_BITMAP_FORMAT_RGBA_8888) {
                const auto* row = static_cast<const uint8_t*>(pixels) +
                                  static_cast<size_t>(y) * info.stride;
                const auto* px = row + static_cast<size_t>(x) * 4U;
                r = px[0]; g = px[1]; b = px[2];
            } else {
                const auto* row = static_cast<const uint8_t*>(pixels) +
                                  static_cast<size_t>(y) * info.stride;
                uint16_t px = 0;
                std::memcpy(&px, row + static_cast<size_t>(x) * 2U, sizeof(px));
                r = static_cast<uint8_t>(((px >> 11U) & 0x1FU) * 255U / 31U);
                g = static_cast<uint8_t>(((px >> 5U) & 0x3FU) * 255U / 63U);
                b = static_cast<uint8_t>((px & 0x1FU) * 255U / 31U);
            }

            const float rf = static_cast<float>(r) / 255.0f;
            const float gf = static_cast<float>(g) / 255.0f;
            const float bf = static_cast<float>(b) / 255.0f;
            feature.push_back(0.299f * rf + 0.587f * gf + 0.114f * bf);
            sumR += rf; sumG += gf; sumB += bf; ++samples;
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    if (samples == 0) return nullptr;
    const float meanR = static_cast<float>(sumR / samples);
    const float meanG = static_cast<float>(sumG / samples);
    const float meanB = static_cast<float>(sumB / samples);
    const float denom = std::max(1e-5f, meanR + meanG + meanB);
    feature.push_back(meanR / denom);
    feature.push_back(meanG / denom);
    feature.push_back(meanB / denom);
    feature.push_back((meanR + meanG + meanB) / 3.0f);

    double normSq = 0.0;
    for (float value : feature) normSq += static_cast<double>(value) * value;
    if (normSq <= 1e-12) return nullptr;
    const float invNorm = static_cast<float>(1.0 / std::sqrt(normSq));
    for (float& value : feature) value *= invNorm;

    jfloatArray output = env->NewFloatArray(static_cast<jsize>(feature.size()));
    if (output != nullptr) {
        env->SetFloatArrayRegion(output, 0, static_cast<jsize>(feature.size()), feature.data());
    }
    return output;
}


// Native implementation of the 8x64 radial iris texture descriptor.
// Avoids hundreds of Bitmap.getPixel JNI crossings per eye on the hot path.
extern "C"
JNIEXPORT jfloatArray JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_extractIrisTextureFromBitmap(
    JNIEnv* env, jobject /* thiz */, jobject bitmap,
    jfloat normCenterX, jfloat normCenterY, jfloat diameterPx, jfloat eyeQuality
) {
    constexpr int kRadialBins = 8;
    constexpr int kAngularBins = 64;
    constexpr int kFeatureSize = kRadialBins * kAngularBins;
    if (bitmap == nullptr || !std::isfinite(normCenterX) ||
        !std::isfinite(normCenterY) || !std::isfinite(diameterPx) ||
        !std::isfinite(eyeQuality) || normCenterX < 0.0f || normCenterX > 1.0f ||
        normCenterY < 0.0f || normCenterY > 1.0f || diameterPx < 36.0f) {
        return nullptr;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.width == 0 || info.height == 0 ||
        (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 &&
         info.format != ANDROID_BITMAP_FORMAT_RGB_565)) {
        return nullptr;
    }

    const float cx = normCenterX * static_cast<float>(info.width);
    const float cy = normCenterY * static_cast<float>(info.height);
    const float radius = diameterPx * 0.5f;
    if (cx - radius < 1.0f || cy - radius < 1.0f ||
        cx + radius >= static_cast<float>(info.width) - 1.0f ||
        cy + radius >= static_cast<float>(info.height) - 1.0f) {
        return nullptr;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS ||
        pixels == nullptr) {
        return nullptr;
    }

    const auto sampleLuma = [&](float x, float y) -> float {
        const int px = std::clamp(static_cast<int>(std::lround(x)), 0,
                                  static_cast<int>(info.width) - 1);
        const int py = std::clamp(static_cast<int>(std::lround(y)), 0,
                                  static_cast<int>(info.height) - 1);
        const auto* row = static_cast<const uint8_t*>(pixels) +
                          static_cast<size_t>(py) * info.stride;
        uint8_t r = 0, g = 0, b = 0;
        if (info.format == ANDROID_BITMAP_FORMAT_RGBA_8888) {
            const auto* p = row + static_cast<size_t>(px) * 4U;
            r = p[0]; g = p[1]; b = p[2];
        } else {
            uint16_t p = 0;
            std::memcpy(&p, row + static_cast<size_t>(px) * 2U, sizeof(p));
            r = static_cast<uint8_t>(((p >> 11U) & 0x1FU) * 255U / 31U);
            g = static_cast<uint8_t>(((p >> 5U) & 0x3FU) * 255U / 63U);
            b = static_cast<uint8_t>((p & 0x1FU) * 255U / 31U);
        }
        return 0.299f * static_cast<float>(r) +
               0.587f * static_cast<float>(g) +
               0.114f * static_cast<float>(b);
    };

    std::vector<float> feature(kFeatureSize + 1, 0.0f);
    double sum = 0.0;
    double sumSquares = 0.0;
    const float radialStep = (0.88f - 0.34f) /
                             static_cast<float>(kRadialBins + 1);
    for (int ring = 0; ring < kRadialBins; ++ring) {
        const float radiusRatio = 0.34f + radialStep * static_cast<float>(ring + 1);
        const float r = radius * radiusRatio;
        const float delta = std::max(1.2f, radius * 0.035f);
        for (int angleIndex = 0; angleIndex < kAngularBins; ++angleIndex) {
            const float angle = 6.28318530718f * static_cast<float>(angleIndex) /
                                static_cast<float>(kAngularBins);
            const float dx = std::cos(angle);
            const float dy = std::sin(angle);
            const float inner = sampleLuma(cx + dx * (r - delta), cy + dy * (r - delta));
            const float outer = sampleLuma(cx + dx * (r + delta), cy + dy * (r + delta));
            const float gradient = (outer - inner) / 255.0f;
            const int index = ring * kAngularBins + angleIndex;
            feature[static_cast<size_t>(index)] = gradient;
            sum += gradient;
            sumSquares += static_cast<double>(gradient) * gradient;
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    const double mean = sum / static_cast<double>(kFeatureSize);
    const double variance = std::max(
        0.0, sumSquares / static_cast<double>(kFeatureSize) - mean * mean);
    const float deviation = static_cast<float>(std::sqrt(variance));
    if (!std::isfinite(deviation) || deviation < 0.012f) return nullptr;

    double normalizedEnergy = 0.0;
    for (int i = 0; i < kFeatureSize; ++i) {
        float value = (feature[static_cast<size_t>(i)] - static_cast<float>(mean)) /
                      deviation;
        value = std::clamp(value, -3.0f, 3.0f);
        feature[static_cast<size_t>(i)] = value;
        normalizedEnergy += static_cast<double>(value) * value;
    }
    const float quality = std::clamp(deviation / 0.12f, 0.0f, 1.0f) *
                          std::clamp(eyeQuality, 0.0f, 1.0f);
    if (quality < 0.20f || !std::isfinite(normalizedEnergy)) return nullptr;
    feature[kFeatureSize] = quality;

    jfloatArray output = env->NewFloatArray(static_cast<jsize>(feature.size()));
    if (output != nullptr) {
        env->SetFloatArrayRegion(output, 0, static_cast<jsize>(feature.size()), feature.data());
    }
    return output;
}


extern "C"
JNIEXPORT jintArray JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineEvaluate(
    JNIEnv* env, jobject /* thiz */, jlong handle, jlong elapsedMs,
    jint faceCount, jint environmentCode,
    jboolean hasLeft, jfloat leftX, jfloat leftY, jfloat leftWidth, jfloat leftHeight,
    jfloat leftQuality, jfloat leftSimilarity,
    jboolean hasRight, jfloat rightX, jfloat rightY, jfloat rightWidth, jfloat rightHeight,
    jfloat rightQuality, jfloat rightSimilarity
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine == nullptr) return nullptr;

    const IapPrototypeOutput output = iap_proto_step(
        engine,
        elapsedMs < 0 ? 0U : static_cast<uint64_t>(elapsedMs),
        faceCount < 0 ? 0U : static_cast<uint32_t>(faceCount),
        environmentCode == 0 ? 0U : 1U,
        hasLeft == JNI_TRUE ? 1U : 0U,
        leftX, leftY, leftWidth, leftHeight,
        std::clamp(leftQuality, 0.0f, 1.0f),
        leftSimilarity, hasLeft == JNI_TRUE ? 1U : 0U,
        hasRight == JNI_TRUE ? 1U : 0U,
        rightX, rightY, rightWidth, rightHeight,
        std::clamp(rightQuality, 0.0f, 1.0f),
        rightSimilarity, hasRight == JNI_TRUE ? 1U : 0U
    );

    const jint values[4] = {
        static_cast<jint>(output.overall_decision),
        static_cast<jint>(output.left_decision),
        static_cast<jint>(output.right_decision),
        static_cast<jint>(output.state)
    };
    jintArray result = env->NewIntArray(4);
    if (result != nullptr) env->SetIntArrayRegion(result, 0, 4, values);
    return result;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineLearn(
    JNIEnv* env, jobject /* thiz */, jlong handle, jlong elapsedMs,
    jfloatArray vector, jfloat quality, jint environmentCode
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine == nullptr || vector == nullptr) return JNI_FALSE;

    const jsize length = env->GetArrayLength(vector);
    if (length <= 0 || length > 512 || !std::isfinite(quality)) return JNI_FALSE;

    jfloat* values = env->GetFloatArrayElements(vector, nullptr);
    if (values == nullptr) return JNI_FALSE;
    const uint8_t accepted = iap_proto_learn_sample(
        engine,
        elapsedMs < 0 ? 0U : static_cast<uint64_t>(elapsedMs),
        values,
        static_cast<size_t>(length),
        std::clamp(quality, 0.0f, 1.0f),
        environmentCode == 0 ? 0U : 1U
    );
    env->ReleaseFloatArrayElements(vector, values, JNI_ABORT);
    return accepted ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_nevruz_edelweiss_iap_core_vision_NativeBridge_identityEngineRemoveLearned(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle, jlong elapsedMs
) {
    auto* engine = reinterpret_cast<IapPrototypeEngine*>(handle);
    if (engine == nullptr || elapsedMs < 0) return JNI_FALSE;
    return iap_proto_remove_learned_sample(
        engine, static_cast<uint64_t>(elapsedMs)
    ) ? JNI_TRUE : JNI_FALSE;
}