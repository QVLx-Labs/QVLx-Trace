cmake_minimum_required(VERSION 3.20)
project(qvlx_trace_example LANGUAGES C CXX)

add_library(qvlx_trace_example engine.cpp)
target_include_directories(qvlx_trace_example PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}")
target_compile_features(qvlx_trace_example PUBLIC cxx_std_17)

add_executable(qvlx_trace_example_main main.c)
target_link_libraries(qvlx_trace_example_main PRIVATE qvlx_trace_example)
