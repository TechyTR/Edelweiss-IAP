# Native components

- identity-core/ is a Rust library for embedding similarity and conservative match decisions. It is host-tested in CI and is not yet linked into the Android APK.
- app/src/main/cpp/ contains Android NDK C++ helpers built by CMake.
- tools/validate_model.py checks that the downloaded model is a structurally valid TFLite FlatBuffer. It does not prove model accuracy or runtime compatibility.

Python is a development and CI tool here, not a persistent Android runtime dependency.
