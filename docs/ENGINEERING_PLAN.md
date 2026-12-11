# Iris Privacy — Adaptive Engine Engineering Plan

Status: proposed architecture for the research prototype  
Branch: `architecture/adaptive-iris-engine`  
Package: `com.nevruz.edelweiss.iap`  
Minimum platform target: Android 10 (API 29), subject to build and device validation

## Product objective

Build an on-device, consent-based visual privacy research prototype that balances:
1. low decision latency,
2. measured false-accept and false-reject rates,
3. low energy consumption.

The prototype must return `USER`, `STRANGER`, or `UNKNOWN`. Low-quality, out-of-distribution, or low-confidence observations must remain `UNKNOWN`; they must not be forced into either identity class.

This is a research prototype, not a replacement for Android BiometricPrompt or device authentication.

## Repository strategy

The existing `main` branch is preserved. Work proceeds on `architecture/adaptive-iris-engine` so the current prototype remains recoverable. Existing components are retained only when they pass correctness, performance, maintainability, and build checks.

## Proposed technology boundaries

- **Qt Quick / QML:** application presentation and interaction.
- **Kotlin Android bridge:** Android lifecycle, runtime permissions, CameraX/Camera2 integration where needed, foreground-service and platform APIs.
- **C++:** stable native ABI boundary, image buffers/ROI operations, platform-independent vision kernels, Qt integration, and CMake build orchestration.
- **Rust:** engine orchestration, state machine, policy/fusion logic, profile scheduler, secure-template interface, and performance-sensitive logic where benchmarks justify it.
- **Python:** offline dataset tooling, training, evaluation, plots, and model export only. Python is not part of the always-on Android runtime.

Cross-language calls should use a small, versioned C ABI. Avoid passing full-resolution image copies across JNI/FFI boundaries. Prefer owned, bounded buffers and explicit lifetimes.

## Recognition pipeline

1. **Capture:** receive camera frames with explicit lifecycle ownership and backpressure.
2. **Quality gate:** estimate exposure, blur, face/eye visibility, occlusion, and usable eye-region resolution.
3. **Region localization:** locate face and periocular/eye regions.
4. **Feature extraction:** compute candidate features from the available RGB image. Evaluate classical descriptors and compact learned embeddings against the same test protocol.
5. **Matching:** compare against locally enrolled reference templates.
6. **Decision calibration:** apply calibrated thresholds and an uncertainty/rejection region.
7. **Output:** emit USER / STRANGER / UNKNOWN with confidence, quality flags, and timing metadata.

Important optical limitation: a typical front RGB camera does not guarantee enough pixels or optical detail for reliable iris-texture biometrics. The research must first measure usable iris resolution on target devices. Until that is demonstrated, describe the target as eye/periocular visual recognition rather than claiming clinical-grade iris recognition.

Landmark models may locate eye/iris geometry; landmarks alone do not identify a person. Any learned identity model must be evaluated separately.

## Adaptive power policy

Use a state machine rather than continuously running the heaviest model:

- **Idle / low-power:** camera off unless the user has explicitly started a visible session; no background surveillance.
- **Watch:** low-cost quality/presence checks at a bounded sampling rate.
- **Verify:** temporarily increase sampling and run the more expensive matcher only when a usable observation is available.
- **Learn / enrollment:** user-initiated, visible, time-bounded capture with quality checks and explicit confirmation before adding samples.
- **Cooldown:** reduce work after repeated poor-quality frames or thermal/power pressure.

The "public" and "home" concepts are user-selected profiles or optional privacy-preserving context hints. Do not infer a person's location or social setting by continuously scanning surroundings. Avoid always-on GPS. Profile changes must be visible and overridable.

## Learning and template safety

- Enrollment is explicit and user-controlled.
- Never automatically add a sample merely because the current matcher labels it USER.
- Reject blurry, overexposed, occluded, low-resolution, or inconsistent samples.
- Prefer session-separated validation to prevent adjacent video frames leaking across train/test sets.
- Keep templates on-device, encrypted at rest, and deletable by the user.
- Keep raw captures ephemeral by default; document any retention needed for a specific experiment.
- Support rollback to the last known-good template/model version.
- Test with consenting participants only.

## Performance and research measurements

Measure on physical devices, not only emulators:

- FAR (false acceptance rate)
- FRR (false rejection rate)
- precision, recall, F1, and ROC/DET where the dataset supports them
- p50 / p95 decision latency
- analysis frames per second and dropped-frame rate
- CPU time, peak memory, temperature, and battery/energy proxy under a repeatable protocol
- performance split by lighting, pose, glasses/occlusion, and eye-region pixel resolution

Do not report a single accuracy number without participant/session-separated evaluation and sample counts. Compare the adaptive pipeline against a fixed-rate baseline to establish whether adaptation actually saves energy without unacceptable accuracy loss.

## Camera-path performance requirements

The current prototype converts each YUV frame through NV21 -> JPEG -> Bitmap before landmark inference. Treat this as a profiling target, not an assumed permanent design. Prefer direct YUV/luma access for quality checks and a single bounded conversion only when the selected inference API requires RGB. Avoid repeated allocations, JPEG encoding, and unnecessary full-frame copies. Keep `KEEP_ONLY_LATEST`-style backpressure and deterministic frame closure.

## Suggested repository layout

```
app/
  android-bridge/        # Kotlin platform integration
  qt/                    # QML screens and Qt application shell
  native/
    abi/                 # stable C ABI
    vision/               # C/C++ frame, ROI, quality and feature code
  engine/
    rust/                 # Rust core, state machine and decision policy
  models/                 # versioned runtime models and metadata
training/
  dataset-tools/
  experiments/
  export/
docs/
  ARCHITECTURE.md
  ENGINEERING_PLAN.md
  EXPERIMENT_PROTOCOL.md
```

The exact Gradle/CMake/Qt packaging arrangement will be selected after a minimal Qt-on-Android build spike. Do not migrate the whole UI until that spike builds and launches on a physical Android 10+ device.

## Implementation gates

### Gate 0 — Baseline audit
Record current build status, dependency graph, camera frame format, memory copies, analyzer lifecycle, and current UI behavior.

### Gate 1 — Build and platform spike
Build a minimal Qt Quick Android shell with the Kotlin bridge and native library. Verify install, camera permission, lifecycle, and release build before migrating features.

### Gate 2 — Efficient capture and quality gate
Replace expensive frame conversion paths where measurements justify it. Add deterministic timing and power instrumentation.

### Gate 3 — Baseline recognition
Implement explicit enrollment, candidate feature extraction, matching, calibrated rejection, and USER / STRANGER / UNKNOWN output.

### Gate 4 — Adaptive policy
Add low-cost watch and high-detail verification/enrollment modes. Benchmark against fixed-rate operation.

### Gate 5 — Research validation
Run participant/session-separated tests under controlled lighting and pose conditions. Publish limitations, measurements, and reproducible methodology.

## Decision rule

No language, framework, or model is selected because it sounds faster. Keep it only if it builds reliably and improves measured latency, accuracy, energy, memory, or maintainability for its assigned role.
