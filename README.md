# Edelweiss IAP

**IAP — Iris Privacy**  
Android application ID: `com.nevruz.edelweiss.iap`

## Localized application name

- Turkish device language (`values-tr`): **Göz Gizliliği**
- All other languages (default `values`): **Iris Privacy**

## Current prototype

Prototype 0.1 establishes the Android project, requests front-camera permission, displays a CameraX preview, and loads a minimal C++20 JNI library.

Eye detection, eye-feature matching, USER/STRANGER classification, and warning overlays are **not implemented yet**. The current camera preview is only a camera integration baseline.

## Technology boundaries

- Kotlin: Android lifecycle, permissions, CameraX, and UI.
- C++20: native vision engine and future frame processing.
- Rust: reserved for security-sensitive components if a measured need appears.

## Launcher icon assets

Original artwork remains in `/assets`.

- `foreground.png`: adaptive foreground layer (transparent PNG).
- `background.png`: adaptive background layer.
- `FullLogo.png`: legacy launcher fallback.

Android 8+ uses adaptive icons and the platform launcher mask. Android 13+ receives a monochrome layer for themed icons. Pre-adaptive launchers use the full-logo fallback.

Adaptive icons cover Android launcher shapes; third-party icon packs such as FluffyIcons may require their own app-filter mapping and exported icon asset. A visual style such as Liquid Glass is not a separate Android icon format.

## Build

Open the repository in Android Studio with JDK 17 and Android SDK 35 installed. The Android Gradle Plugin downloads the declared dependencies. CMake 3.22.1 is used for the native library.
