# IAP Vision Proguard Rules - Optimized for Size and Performance
# Generated for version 0.3.1 with full optimization

# ============================================================
# ESSENTIAL: Keep all Compose and AndroidX classes
# ============================================================
-keep class * extends androidx.compose.runtime.Composable { *; }
-keep class * derives androidx.compose.runtime.Composable { *; }
-keepclassmembers class * extends androidx.compose.runtime.Composable {
    *;
}

# ============================================================
# ESSENTIAL: Keep core IAP classes
# ============================================================
-keep class com.nevruz.edelweiss.iap.** { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.** { *; }

# ============================================================
# NATIVE BRIDGE: Keep all JNI functions and structures
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.NativeBridge { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.NativeBridge {
    *;
}

# ============================================================
# ENGINE: Keep iris decision engine classes
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine {
    *;
}

# ============================================================
# EVALUATION: Keep identity evaluation data class
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.IdentityEvaluation { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.IdentityEvaluation {
    *;
}

# ============================================================
# MEMORY: Keep iris memory structures
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.ContinualIrisMemory { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.ContinualIrisMemory {
    *;
}

# ============================================================
# EYE STRUCTURES: Keep eye observation/evaluation data
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.EyeObservation { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.EyeObservation {
    *;
}

-keep class com.nevruz.edelweiss.iap.core.vision.EyeEvaluation { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.EyeEvaluation {
    *;
}

# ============================================================
# PROTOTYPE ENGINE: Keep Rust- bridge classes
# ============================================================
-keep class com.nevruz.edelweiss.iap.native.identity_core.PrototypeIrisEngine { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.native.identity_core.PrototypeIrisEngine {
    *;
}

-keep class com.nevruz.edelweiss.iap.native.identity_core.ContinualIrisMemory { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.native.identity_core.ContinualIrisMemory {
    *;
}

# ============================================================
# ENUMS: Keep decision/power enums
# ============================================================
-keep enum com.nevruz.edelweiss.iap.core.vision.MatchDecision { *; }
-keep enum com.nevruz.edelweiss.iap.core.vision.PowerState { *; }
-keep enum com.nevruz.edelweiss.iap.core.vision.EnvironmentContext { *; }

# ============================================================
# FUNCTIONS: Keep key native bridge functions
# ============================================================
-keep class com.nevruz.edelweiss.iap.core.vision.NativeBridge {
    engineVersion(): String;
    frameLumaQualityDirect(...);
    yuv420ToRgbaDirect(...);
    extractRgbIrisFeature(...);
    identityEngineLearn(...);
    identityEngineRemoveLearned(...);
    stepAdaptivePollMs(...);
}

# ============================================================
# DEBUG: Keep limited debug info (remove for release)
# ============================================================
# -keepclassmembers class com.nevruz.edelweiss.iap.** {
#     *;
#}

# ============================================================
# OPTIMIZATION: Allow renaming for size
# ============================================================
-dontwarn com.nevruz.edelweiss.iap.**
# Suppress warnings for kept classes
allowaccessmodification=true

# ============================================================
# RESOURCE: Keep drawable and layout resources
# ============================================================
-keepclassmembers @android.resource.drawable drawable/* { *; }
-keepclassmembers @android.resource.layout layout/* { *; }
-keepclassmembers @android.resource.string string/* { *; }

# ============================================================
# NATIVE: Keep C++ bridge symbols
# ============================================================
# The native library symbols are kept by the CMake LTO
# but we explicitly keep the JNI entry points
-keepclassmembers {
    native * com.nevruz.edelweiss.iap.core.vision.NativeBridge.*;
}

# ============================================================
# FINAL: Minimal keeps for maximum shrinkage
# ============================================================
# This is the "nuclear option" - uncomment if needed:
# -keepclassmembers class * (fields|methods)...
