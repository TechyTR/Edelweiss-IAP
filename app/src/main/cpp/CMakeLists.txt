cmake_minimum_required(VERSION 3.22.1)
project(iap_vision LANGUAGES CXX)

add_library(iap_vision SHARED iap_vision.cpp)
target_compile_features(iap_vision PRIVATE cxx_std_20)
target_compile_options(iap_vision PRIVATE -O3 -ffunction-sections -fdata-sections)

find_library(log-lib log)
target_link_libraries(iap_vision PRIVATE ${log-lib})
