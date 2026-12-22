cmake_minimum_required(VERSION 3.22.1)
project(iap_vision LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Size optimization flags (was -O3, now -Os for smaller binary)
# Link-time optimization to garbage collect unused code
set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -Os -ffunction-sections -fdata-sections -flto")
set(CMAKE_EXE_LINKER_FLAGS "${CMAKE_EXE_LINKER_FLAGS} -ffunction-sections -fdata-sections")
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -ffunction-sections -fdata-sections -flto")

add_library(iap_vision SHARED iap_vision.cpp)
target_include_directories(iap_vision PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/identity-core/include
)
target_compile_options(iap_vision PRIVATE -Os -ffunction-sections -fdata-sections)

set(RUST_IDENTITY_LIB
    "${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/identity-core/target/aarch64-linux-android/release/libiap_identity_core.a"
)
if(NOT EXISTS "${RUST_IDENTITY_LIB}")
    message(FATAL_ERROR "Rust identity-core archive missing: ${RUST_IDENTITY_LIB}. Build the Android Rust target before Gradle.")
endif()

add_library(iap_identity_core STATIC IMPORTED)
set_target_properties(iap_identity_core PROPERTIES IMPORTED_LOCATION "${RUST_IDENTITY_LIB}")

find_library(log-lib log REQUIRED)
find_library(android-lib android REQUIRED)
find_library(jnigraphics-lib jnigraphics REQUIRED)
find_library(dl-lib dl)
find_library(m-lib m)
find_library(cxx-lib c++_static)

target_link_libraries(iap_vision PRIVATE
    iap_identity_core
    ${log-lib}
    ${android-lib}
    ${jnigraphics-lib}
    ${dl-lib}
    ${m-lib}
    ${cxx-lib}
)
