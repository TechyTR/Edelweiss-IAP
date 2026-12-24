# Third-party notices

## MobileFaceNet TFLite model

- File: `app/src/main/assets/mobilefacenet.tflite`
- Upstream project: https://github.com/hugocornellier/face_detection_tflite
- Upstream model path: `assets/models/mobilefacenet.tflite`
- Model format: TensorFlow Lite; 112x112 RGB input normalized to [-1, 1], 192-dimensional embedding output.
- The upstream repository identifies its models as Apache-2.0 licensed. See its LICENSE and model documentation before redistributing modified model weights.
- The CI workflow fetches a pinned upstream revision at build time; the model binary is not committed to this repository.

This model is for experimental, on-device identity matching. It is not Android system biometric authentication and must not be used as the sole security control for sensitive data.


## Liquid Glass floating navigation

- Integrated files: `app/src/main/java/com/nevruz/edelweiss/iap/ui/liquidglass/`
- Direct implementation source: https://github.com/wzhdgithub/LiquidGlassBar
- License: GPL-3.0-or-later. The existing Edelweiss-IAP project is also GPL-3.0; the component is distributed under the same license.
- Upstream implementation ports the Liquid Glass floating navigation interaction and shader path from https://github.com/tiann/KernelSU, including the refractive lens, drag/press interaction, inertial tab snapping, rubber-band overscroll, and gravity-oriented highlights.
- Additional upstream attribution: https://github.com/Kyant0/AndroidLiquidGlass (Apache-2.0) and https://github.com/compose-miuix-ui/miuix (Apache-2.0).
- Runtime dependency: `top.yukonga.miuix.kmp:miuix-blur-android:0.9.3` (Apache-2.0).
- On Android API 33+ with working AGSL support, the full blur/refraction effect is enabled. Older or unsupported devices use the existing non-shader floating navigation fallback.
