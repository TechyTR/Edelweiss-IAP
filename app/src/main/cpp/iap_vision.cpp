#include <jni.h>

namespace {
constexpr char kEngineVersion[] = "IAP Vision Core 0.1.0";
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_nevruz_edelweiss_iap_core_1vision_NativeBridge_engineVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(kEngineVersion);
}
