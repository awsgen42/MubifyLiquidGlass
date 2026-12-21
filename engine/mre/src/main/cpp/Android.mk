LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := mre_phase01
LOCAL_SRC_FILES := mre.cpp bridge.cpp
LOCAL_CPPFLAGS := -std=c++20 -fno-exceptions -fno-rtti -fvisibility=hidden -Wall -Wextra
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)
