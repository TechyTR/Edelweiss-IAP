#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>

namespace {
constexpr char kEngineVersion[] = "IAP Vision Core 0.2.0";
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_engineVersion(
    JNIEnv* env, jobject /* thiz */
) {
    return env->NewStringUTF(kEngineVersion);
}

// Fast luminance quality heuristic for rejecting unusable dark/flat frames.
// This is not face recognition and must not be used as an identity score.
extern "C"
JNIEXPORT jfloat JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_frameLumaQuality(
    JNIEnv* env, jobject /* thiz */, jbyteArray luma
) {
    if (luma == nullptr) return 0.0f;
    const jsize length = env->GetArrayLength(luma);
    if (length < 64) return 0.0f;

    jboolean copied = JNI_FALSE;
    jbyte* bytes = env->GetByteArrayElements(luma, &copied);
    if (bytes == nullptr) return 0.0f;

    double sum = 0.0;
    double sumSquares = 0.0;
    for (jsize i = 0; i < length; ++i) {
        const double value = static_cast<double>(
            static_cast<uint8_t>(bytes[i]));
        sum += value;
        sumSquares += value * value;
    }
    env->ReleaseByteArrayElements(luma, bytes, JNI_ABORT);

    const double mean = sum / static_cast<double>(length);
    const double variance = std::max(
        0.0, sumSquares / static_cast<double>(length) - mean * mean);
    const double contrast = std::sqrt(variance);

    // Penalize very dark and very bright frames; reward usable contrast.
    const double exposure = std::clamp(
        1.0 - std::abs(mean - 128.0) / 128.0, 0.0, 1.0);
    const double detail = std::clamp(contrast / 64.0, 0.0, 1.0);
    return static_cast<jfloat>(exposure * detail);
}
