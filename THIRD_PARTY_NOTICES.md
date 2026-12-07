# Third-party notices

## MobileFaceNet TFLite model

- File: `app/src/main/assets/mobilefacenet.tflite`
- Upstream project: https://github.com/hugocornellier/face_detection_tflite
- Upstream model path: `assets/models/mobilefacenet.tflite`
- Model format: TensorFlow Lite; 112x112 RGB input normalized to [-1, 1], 192-dimensional embedding output.
- The upstream repository identifies its models as Apache-2.0 licensed. See its LICENSE and model documentation before redistributing modified model weights.
- The CI workflow fetches a pinned upstream revision at build time; the model binary is not committed to this repository.

This model is for experimental, on-device identity matching. It is not Android system biometric authentication and must not be used as the sole security control for sensitive data.
