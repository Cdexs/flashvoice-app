# FlashVoice JNI 封装：librime C API -> com.flashvoice.ime.RimeNative
# 静态链接 rime-static（含 lua 插件），输出单个 libflashvoice_rime.so
find_package(Opencc QUIET)
if(NOT Opencc_FOUND)
  set(Opencc_LIBRARY libopencc)
  set(Opencc_INCLUDE_PATH
      "${VENDOR_DIR}/librime/deps/opencc/include"
      "${CMAKE_BINARY_DIR}/include/opencc")
endif()

add_library(flashvoice_rime SHARED rime_jni.cc)

target_link_libraries(flashvoice_rime
  rime-static
  ${Opencc_LIBRARY}
  log)

target_include_directories(flashvoice_rime PRIVATE
  "${CMAKE_BINARY_DIR}/librime/src"
  "${VENDOR_DIR}/librime/src"
  "${VENDOR_DIR}/librime/include"
  "${Opencc_INCLUDE_PATH}")
