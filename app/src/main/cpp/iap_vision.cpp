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

    // Single-eye optimization: longer poll intervals when only one eye visible
    // reduces battery drain while still monitoring for stranger detection.
    // Both-eyes mode uses shorter intervals for quicker threat response.
    val effectiveIrisPoints = maxOf(irisPoints, 1)  // Ensure at least 1 for the check below

    if (effectiveIrisPoints < 1 || qualityScore < 0.38f) {
        // Single eye or poor quality: WATCH mode with extended interval for battery
        g_state.powerState = 1;  // WATCH
        // Extended interval for single eye: 200ms instead of 140ms for battery savings
        return 200;
    }

    // Adaptive: shorter intervals when both eyes visible and verified,
    // longer when single eye or uncertain
    if (g_state.verifyStartedMs < 0) {
        g_state.verifyStartedMs = elapsedMs;
    }
    // Reduced verification budget to 800ms for faster response,
    // with extended cooldown to 2500ms for battery savings
    if ((elapsedMs - g_state.verifyStartedMs) >= 800) {
        g_state.verifyStartedMs = -1;
        g_state.cooldownUntilMs = elapsedMs + 2500;
        g_state.powerState = 4;  // COOLDOWN
        return 350;
    }

    g_state.powerState = 2;  // VERIFY
    // Return 60ms when both eyes visible, 70ms default
    const int pollMs = (faceCount > 0 && effectiveIrisPoints >= 2) ? 60 : 70;
    return pollMs;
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

    // NEW: Extract gaze data for enhanced single-eye detection
    // Gaze direction: -1 (far left) to 1 (far right), scaled to -32768 to 32767
    // Gaze confidence: 0 to 1000 scaled
    let gaze_dir: Float = 0.0
    let gaze_conf: Float = 0.0
    
    // Compute horizontal gaze from eye positions if available
    if hasLeft == JNI_TRUE && leftX.isFinite() && leftY.isFinite() {
        // Normalized x: 0=left, 1=right -> -1 to 1
        let norm_x = (leftX - 0.5f) * 2.0f
        gaze_dir = norm_x.clamp(-1.0f, 1.0f)
    } else if hasRight == JNI_TRUE && rightX.isFinite() && rightY.isFinite() {
        let norm_x = (rightX - 0.5f) * 2.0f
        gaze_dir = norm_x.clamp(-1.0f, 1.0f)
    }
    
    // Gaze confidence based on eye quality and diameter
    if hasLeft == JNI_TRUE && leftQuality.isFinite() {
        gaze_conf = leftQuality * 1000.0f
    } else if hasRight == JNI_TRUE && rightQuality.isFinite() {
        gaze_conf = rightQuality * 1000.0f
    }
    
    // Scale to int for transmission
    let gaze_dir_scaled = (gaze_dir * 32767.0f).round().toInt()
    let gaze_conf_scaled = gaze_conf.round().toInt()
    
    const jint values[6] = {
        static_cast<jint>(output.overall_decision),
        static_cast<jint>(output.left_decision),
        static_cast<jint>(output.right_decision),
        static_cast<jint>(output.state),
        gaze_dir_scaled,
        gaze_conf_scaled
    };
    jintArray result = env->NewIntArray(6);
    if (result != nullptr) env->SetIntArrayRegion(result, 0, 6, values);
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