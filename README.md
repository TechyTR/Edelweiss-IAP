# Edelweiss IAP

**IAP — Iris Privacy**  
Android application ID: `com.nevruz.edelweiss.iap`

## Platform support

- Minimum Android version: **Android 10 (API 29)**.
- Target SDK: 35.
- The project uses AndroidX/CameraX APIs compatible with the declared minimum SDK.

## Localized application name

- Turkish device language (`values-tr`): **Göz Algılayıcısı**
- All other languages (default `values`): **Iris Privacy**

## Prototype 0.2

The app requests front-camera permission, displays the preview, and performs on-device face-presence detection using ML Kit.

The analyzer is configured for:
- 480 × 360 analysis frames.
- `STRATEGY_KEEP_ONLY_LATEST` to avoid building a frame backlog.
- Fast face-detection mode, without landmarks or contours.
- At most one analysis start every 400 ms.

The UI currently reports the number of faces detected. It does **not** identify who a person is. USER/STRANGER classification requires a separate face-embedding model, explicit enrollment, and local matching. Until that matcher is implemented and validated, uncertain results must remain UNKNOWN.

## Lightweight architecture

- Kotlin: Android lifecycle, permissions, CameraX, ML Kit integration, and UI.
- ML Kit: face presence detection on-device.
- C++20: reserved for measured performance-sensitive processing; it is not placed in the camera path without evidence of a benefit.
- A neural inference runtime is intentionally deferred until the embedding model is selected. This avoids increasing the initial APK size with an unused dependency.

Camera analysis runs at low resolution and is throttled. Camera use is visible and permission-based. Face data should remain on-device and should not be uploaded.

## Launcher icon assets

Original artwork remains in `/assets`.

- `foreground.png`: adaptive foreground layer (transparent PNG).
- `background.png`: adaptive background layer.
- `FullLogo.png`: legacy launcher fallback.

Android 8+ uses adaptive icons and the platform launcher mask. Android 13+ receives a monochrome layer for themed icons. Pre-adaptive launchers use the full-logo fallback.

## Build

Open the repository in Android Studio with JDK 17 and Android SDK 35 installed. CMake 3.22.1 is used for the existing native library.

## License

The original project source code is licensed under **GNU General Public License v3.0 only (GPL-3.0-only)**.
See [LICENSE](LICENSE) for the full license text.

If you distribute a modified version of this project, GPL-3.0 requires you to
provide recipients the corresponding source code under the same license.
Third-party libraries, models, and external assets remain subject to their
own licenses and notices. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
