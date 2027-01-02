# Iris Privacy — Göz Algılayıcısı

<p align="center">
  <strong>On-device screen-attention research for Android</strong><br>
  Exploring whether a phone's front camera can help identify when someone other than the device owner may be looking at the screen.
</p>

<p align="center">
  <a href="https://github.com/TechyTR/Edelweiss-IAP"><img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android platform"></a>
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin"></a>
  <a href="https://www.rust-lang.org/"><img src="https://img.shields.io/badge/Rust-000000?style=for-the-badge&logo=rust&logoColor=white" alt="Rust"></a>
  <a href="https://www.python.org/"><img src="https://img.shields.io/badge/Python-3776AB?style=for-the-badge&logo=python&logoColor=white" alt="Python"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-blue?style=for-the-badge&logo=gnu&logoColor=white" alt="GNU GPL 3.0 only license"></a>
</p>

<p align="center">
  <a href="#overview">Overview</a> ·
  <a href="#feature-cards">Features</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#privacy-by-design">Privacy</a> ·
  <a href="#build">Build</a>
</p>

**Iris Privacy**, also known as **Göz Algılayıcısı**, is an experimental open-source Android application that explores on-device camera-based screen-attention analysis and local eye-region visual matching. The project is developed by **TechyTR / Nevruz**.

> [!IMPORTANT]
> **Research prototype, not a security product.** Iris Privacy is not an infrared eye tracker, validated iris-recognition system, or secure biometric authenticator. RGB eye descriptors are experimental. Detection and identity decisions can be uncertain, especially with multiple people. Do not use this application for access control or other safety-critical decisions.

## Overview

Iris Privacy investigates whether a phone's front camera can help estimate when another visible person is directing attention toward the screen. It combines face/eye-region observations, temporal continuity, sensor context and conservative decision states (`USER`, `STRANGER`, `UNKNOWN`). A person merely appearing in the camera frame is not, by itself, treated as a privacy threat.

## Feature cards

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>👁️ Eye-region analysis</h3>
      Evaluates left and right eye observations independently, using local image-quality checks before matching.
    </td>
    <td width="50%" valign="top">
      <h3>🧠 On-device learning</h3>
      Keeps enrolled templates and accepted learning samples in app-private storage on the device.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🛡️ Privacy-conscious design</h3>
      Raw camera frames and face images are not written to persistent storage. Camera analysis is visible and permission-based.
    </td>
    <td width="50%" valign="top">
      <h3>🔎 Conservative decisions</h3>
      Uses `USER`, `STRANGER` and `UNKNOWN` states rather than treating every detected face as a privacy threat.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🧪 Research-first validation</h3>
      Documents uncertainty and calls for real-device testing instead of claiming unmeasured recognition accuracy.
    </td>
    <td width="50%" valign="top">
      <h3>🌐 Open development</h3>
      Source code is published under GNU GPL-3.0-only; contributions and review are welcome.
    </td>
  </tr>
</table>

## Project information

| Item | Details |
|---|---|
| Repository | [TechyTR/Edelweiss-IAP](https://github.com/TechyTR/Edelweiss-IAP) |
| Platform | Android |
| Application ID | `com.nevruz.edelweiss.iap` |
| Languages and tooling | Kotlin, Rust and Python |
| Minimum Android version | Android 10 (API 29) |
| Target SDK | 35 |
| License | [GNU GPL-3.0-only](LICENSE) |

## Tested devices

The following physical devices and Android versions have been tested:

<p align="center">
  <strong>Device compatibility</strong><br><br>
  <img src="https://img.shields.io/badge/Vivo_V60_Lite_5G-Android_17-4CAF50?style=for-the-badge&logo=android&logoColor=white" alt="Vivo V60 Lite 5G — Android 17 tested">
  <img src="https://img.shields.io/badge/Vivo_V60_Lite_5G-Android_16-4CAF50?style=for-the-badge&logo=android&logoColor=white" alt="Vivo V60 Lite 5G — Android 16 tested">
  <img src="https://img.shields.io/badge/Samsung_Galaxy_S25%2B-Android_17-4CAF50?style=for-the-badge&logo=android&logoColor=white" alt="Samsung Galaxy S25+ — Android 17 tested">
</p>

| Tested device | Android version | Status |
|---|---:|:---:|
| Vivo V60 Lite 5G | 17 | <img src="https://img.shields.io/badge/Tested-2ea44f?style=flat-square" alt="Tested"> |
| Vivo V60 Lite 5G | 16 | <img src="https://img.shields.io/badge/Tested-2ea44f?style=flat-square" alt="Tested"> |
| Samsung Galaxy S25+ | 17 | <img src="https://img.shields.io/badge/Tested-2ea44f?style=flat-square" alt="Tested"> |

> [!NOTE]
> This list records devices on which the project has been tested. It does not imply that every feature or performance characteristic has been independently validated on every listed configuration.

## How it works

The current research pipeline can be summarized as follows:

```mermaid
flowchart TD
    A[Front camera frame] --> B[Face Landmarker]
    B --> C[Eye-region observations]
    C --> D[Per-eye quality checks]
    D --> E[Local profile comparison]
    E --> F[Temporal continuity checks]
    F --> G{Decision state}
    G --> H[USER]
    G --> I[STRANGER]
    G --> J[UNKNOWN]
    H --> K[Eligible home-context learning]
    I --> L[No profile update]
    J --> L
```

This diagram is a high-level explanation of the current experimental flow, not a claim that every stage is fully validated.

## Current experimental vision pipeline

- CameraX supplies front-camera frames at a bounded analysis resolution. `STRATEGY_KEEP_ONLY_LATEST` prevents a frame backlog.
- MediaPipe Face Landmarker is configured to detect up to three faces. Eye-region features and face-continuity cues are computed only when exactly one face is present. Multi-face frames are treated as UNKNOWN, clear short-lived single-person continuity, and are excluded from enrollment/learning.
- Left and right eye descriptors are evaluated independently against separate local profiles. Multiple faces are not yet tracked independently. Face count alone is not a privacy threat, and a calibrated gaze-to-screen estimator is not yet implemented; ambiguous multi-face frames therefore do not trigger a stranger alert.
- Per-eye capture quality uses local exposure, contrast, sharpness, clipping and iris-size checks. Iris ID enrollment skips poor frames and continues collecting while the user remains on the Test Camera screen.
- Enrollment requires at least 10 quality-qualified paired samples. It can collect up to 30 if the initial samples are inconsistent.
- Frame-to-frame continuity compares a currently visible eye descriptor with the last directly verified USER frame, using normalized eye position and size as additional checks. A strong match can temporarily preserve USER through a short image-quality drop (1.2-second window); face geometry remains a secondary 2-second reacquisition cue. These volatile snapshots are session-only, are not persisted, and cannot update the enrolled profile. Continuity is not proof of identity and requires real-device false-acceptance testing.
- The face contour, jaw ratio, face aspect ratio, eye spacing and chin position are secondary, short-lived tracking cues only. They can help reacquire the same face briefly or signal that the visible face changed while eye data is unavailable. They are not saved as identity templates.
- The current RGB eye descriptor is experimental visual matching, not validated iris biometrics and not a replacement for Android BiometricPrompt.

## Privacy by design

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

## Contributing

Bug reports, reproducible test results and focused pull requests are welcome. Please describe the device, Android version and steps to reproduce issues. Do not submit private face images, raw camera recordings or other people's biometric data.

## License

The original project source code is licensed under **GNU General Public License v3.0 only (GPL-3.0-only)**.

See [LICENSE](LICENSE) for the full license text. If you distribute a modified version of this project, GPL-3.0 requires you to provide recipients the corresponding source code under the same license. Third-party libraries, models, and external assets remain subject to their own licenses and notices. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

own signature by Nevruz.
