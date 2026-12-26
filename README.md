# Iris Privacy (Göz Algılayıcısı) — Android Privacy Research Prototype

**Iris Privacy**, also known as **Göz Algılayıcısı**, is an experimental open-source Android application that explores on-device camera-based screen-attention analysis and local eye-region visual matching. The project is developed by **TechyTR / Nevruz**.

- **Repository:** https://github.com/TechyTR/Edelweiss-IAP
- **Platform:** Android
- **Application ID:** `com.nevruz.edelweiss.iap`
- **Languages and tooling:** Kotlin, Rust and Python
- **License:** GNU GPL-3.0-only

**Research limitation:** This is not an infrared eye tracker, validated iris-recognition system, or secure biometric authenticator. RGB eye descriptors are experimental. Detection and identity decisions can be uncertain, especially with multiple people, so the application must not be used for access control or other safety-critical decisions.

## Project overview

Iris Privacy investigates whether a phone's front camera can help estimate when another visible person is directing attention toward the screen. It combines face/eye-region observations, temporal continuity, sensor context and conservative decision states (`USER`, `STRANGER`, `UNKNOWN`). A person merely appearing in the camera frame is not, by itself, treated as a privacy threat.

## Search terms

Iris Privacy, Göz Algılayıcısı, Android privacy app, Android camera privacy, screen attention detection, face and eye tracking research, on-device computer vision, MediaPipe Android, Kotlin Android, Rust computer vision, open-source Android privacy project.

## Platform support

- Minimum Android version: **Android 10 (API 29)**.
- Target SDK: 35.
- The project uses AndroidX/CameraX APIs compatible with the declared minimum SDK.

## Localized application name

- Turkish device language (`values-tr`): **Göz Algılayıcısı**
- All other languages (default `values`): **Iris Privacy**

## Current experimental vision pipeline

- CameraX supplies front-camera frames at a bounded analysis resolution. `STRATEGY_KEEP_ONLY_LATEST` prevents a frame backlog.
- MediaPipe Face Landmarker is configured to detect up to three faces. Eye-region features and face-continuity cues are computed only when exactly one face is present. Multi-face frames are treated as UNKNOWN, clear short-lived single-person continuity, and are excluded from enrollment/learning.
- Left and right eye descriptors are evaluated independently against separate local profiles. Multiple faces are not yet tracked independently. Face count alone is not a privacy threat, and a calibrated gaze-to-screen estimator is not yet implemented; ambiguous multi-face frames therefore do not trigger a stranger alert.
- Per-eye capture quality uses local exposure, contrast, sharpness, clipping and iris-size checks. Iris ID enrollment skips poor frames and continues collecting while the user remains on the Test Camera screen.
- Enrollment requires at least 10 quality-qualified paired samples. It can collect up to 30 if the initial samples are inconsistent.
- Frame-to-frame continuity compares a currently visible eye descriptor with the last directly verified USER frame, using normalized eye position and size as additional checks. A strong match can temporarily preserve USER through a short image-quality drop (1.2-second window); face geometry remains a secondary 2-second reacquisition cue. These volatile snapshots are session-only, are not persisted, and cannot update the enrolled profile. Continuity is not proof of identity and requires real-device false-acceptance testing.
- The face contour, jaw ratio, face aspect ratio, eye spacing and chin position are secondary, short-lived tracking cues only. They can help reacquire the same face briefly or signal that the visible face changed while eye data is unavailable. They are not saved as identity templates.
- The current RGB eye descriptor is experimental visual matching, not validated iris biometrics and not a replacement for Android BiometricPrompt.

## On-device memory and privacy

- The base left/right templates and accepted paired learning samples are stored locally in app-private storage.
- Template data is encrypted with AES-GCM using an Android Keystore key.
- The learned sample set is bounded to 31 paired samples and samples older than 30 days are automatically discarded. The initial enrollment templates remain until the user clears or replaces the profile.
- Continuous learning is restricted to high-quality paired USER decisions in the configured home context. STRANGER and UNKNOWN observations are never added to the USER profile.
- The Learning Log stores decision summaries and per-eye quality/similarity values. Users can delete individual records; if a record represents a learned sample, the paired sample is removed from both eye memories as well.
- Raw camera frames and face images are not written to persistent storage. Camera analysis is permission-based and visible while the Test Camera screen is active.

## Validation status

The engine is still experimental. Passing Rust tests or producing an APK does not establish recognition accuracy. Real-device testing must measure false acceptance, false rejection, UNKNOWN rate, latency, frame drops, memory use and battery impact with voluntary, consent-based participants. Do not present unmeasured accuracy claims.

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
