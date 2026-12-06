# IAP Architecture

## Package boundaries

- `ui/`: Android entry point and Compose presentation.
- `ui/screens/`: screen-level UI and user interaction.
- `core/camera/`: CameraX preview, lifecycle binding, and frame delivery.
- `core/vision/`: on-device visual analysis and the optional JNI boundary.
- `app/src/main/cpp/`: native implementation. Keep it small and introduce native processing only when profiling justifies it.
- `app/src/main/res/`: Android resources and localized strings.
- `assets/`: source design assets; runtime assets belong in Android's `src/main/assets/` only when the app actually consumes them.
- `docs/`: engineering decisions and maintenance notes.

## Data flow

`MainActivity -> IapPrototypeScreen -> FrontCameraPreview -> FaceDetectionAnalyzer -> face count state -> UI`

The current ML Kit integration detects face presence and count only. It does not identify a person.

## Identity states (planned)

The future decision layer should distinguish `USER`, `STRANGER`, and `UNKNOWN`. Low-confidence or incomplete observations must remain `UNKNOWN`; they must not be promoted to `STRANGER`.

Identity matching requires a separately selected on-device recognition model and an explicit enrollment flow. No face template should be uploaded. Storage and deletion behavior must be defined before persistent enrollment is implemented.

## Engineering rules

1. Keep each class focused on one responsibility.
2. Keep camera lifecycle code out of Compose screen files.
3. Do not add dependencies until a concrete feature needs them.
4. Do not move work to C++ without profiling evidence.
5. Close camera and ML resources with their owning lifecycle.
6. Keep camera use permission-based and visible to the user.
7. Treat recognition confidence and false matches as first-class design concerns.
