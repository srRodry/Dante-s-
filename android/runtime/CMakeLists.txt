cmake_minimum_required(VERSION 3.25)
project(PixelAndroidRuntime LANGUAGES C CXX)
# No game assets or code generation are required to build the SDK targets.
add_subdirectory(../../thirdparty/rexglue-sdk rexglue)
