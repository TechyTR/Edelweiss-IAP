# C++ Proguard Rules for IAP Vision
# Optimizes binary size and performance

# Keep native vision library
-keep class com.nevruz.edelweiss.iap.core.vision.NativeBridge { *; }

# Keep engine functions
-keep class com.nevruz.edelweiss.iap.core.vision.NativeId { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.NativeId { *; }

# Keep iris engine
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.IdentityEvaluation { *; }

# Keep memory structures
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.ContinualIrisMemory { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.EyeObservation { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.core.vision.EyeEvaluation { *; }

# Keep prototype engine
-keepclassmembers class com.nevruz.edelweiss.iap.native.identity_core.PrototypeIrisEngine { *; }
-keepclassmembers class com.nevruz.edelweiss.iap.native.identity_core.ContinualIrisMemory { *; }

# Allow renaming for size optimization
-dontwarn com.nevruz.edelweiss.iap.**
-keepclassmembers class ffi.** { *; }
-keepclassmembers class lib.** { *; }

# Optimize: keep only used functions
# The above keeps all members, but actual used symbols will be retained by LTO

# Reduce binary size flags (passed via CMake)
# -ffunction-sections -fdata-sections for linker garbage collection
# -Os for size optimization instead of -O2

# Inline important functions (but not all)
# -inline

# Keep enum values
-keep enum com.nevruz.edelweiss.iap.core.vision.MatchDecision { *; }
-keep enum com.nevruz.edelweiss.iap.core.vision.PowerState { *; }
-keep enum com.nevruz.edelweiss.iap.core.vision.EnvironmentContext { *; }
