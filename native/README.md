# Native components

- identity-core/ is a Rust library for embedding similarity and conservative match decisions. Its stable C ABI is declared in `native/identity-core/include/iap_identity_core.h` and is host-tested in CI. It is not yet linked into the Android APK; the header being visible to CMake does not imply that the Rust library is linked.
- app/src/main/cpp/ contains Android NDK C++ helpers built by CMake. The include path exposes the identity-core ABI header to future native integration code.
- tools/validate_model.py checks that the downloaded model is a structurally valid TFLite FlatBuffer. It does not prove model accuracy or runtime compatibility.

Python is a development and CI tool here, not a persistent Android runtime dependency.
