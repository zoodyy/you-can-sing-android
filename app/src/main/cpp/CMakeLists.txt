cmake_minimum_required(VERSION 3.22.1)
project(learn2sing_audio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(learn2sing_audio SHARED
    jni_bridge.cpp
    exercise_player.cpp
    pitch_detector.cpp
    pitch_analyzer.cpp
    pitch_settler.cpp
    string_synth.cpp
)

target_link_libraries(learn2sing_audio
    oboe::oboe
    log
    android
)
