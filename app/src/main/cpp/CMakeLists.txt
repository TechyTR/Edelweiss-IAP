cmake_minimum_required(VERSION 3.22.1)
project(iap_vision LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(IAP_BUILD_QT_APP "Build Qt6/QML desktop or Android Qt target" OFF)

# 1. Core JNI Vision library (always built for Android NDK)
add_library(iap_vision SHARED iap_vision.cpp)
target_include_directories(iap_vision PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/identity-core/include
)
target_compile_options(iap_vision PRIVATE -O3 -ffunction-sections -fdata-sections)

find_library(log-lib log)
if(log-lib)
    target_link_libraries(iap_vision PRIVATE ${log-lib})
endif()

# 2. Optional Qt6/QML + Rust identity-core target
if(IAP_BUILD_QT_APP)
    set(CMAKE_AUTOMOC ON)
    set(CMAKE_AUTORCC ON)

    find_package(Qt6 REQUIRED COMPONENTS Core Gui Qml Quick QuickControls2)

    set(RUST_LIB_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/identity-core/target/release"
        CACHE PATH "Directory containing compiled libiap_identity_core")

    find_library(IAP_IDENTITY_CORE_LIB
        NAMES iap_identity_core
        PATHS "${RUST_LIB_DIR}"
        NO_DEFAULT_PATH
    )

    if(NOT IAP_IDENTITY_CORE_LIB)
        message(FATAL_ERROR "libiap_identity_core not found in ${RUST_LIB_DIR}. Run 'cargo build --release' in native/identity-core first.")
    endif()

    qt_add_executable(iris_privacy_qt
        ../qt/main.cpp
        ../qt/IapController.hpp
        ../qt/IapController.cpp
        ../qml/qml.qrc
    )

    target_include_directories(iris_privacy_qt PRIVATE ../qt)
    target_link_libraries(iris_privacy_qt PRIVATE
        Qt6::Core
        Qt6::Gui
        Qt6::Qml
        Qt6::Quick
        Qt6::QuickControls2
        ${IAP_IDENTITY_CORE_LIB}
    )

    if(WIN32)
        target_link_libraries(iris_privacy_qt PRIVATE ws2_32 userenv bcrypt ntdll)
    elseif(UNIX AND NOT APPLE)
        target_link_libraries(iris_privacy_qt PRIVATE dl pthread m)
    endif()
endif()
