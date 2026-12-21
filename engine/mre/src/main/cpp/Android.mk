LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := mre_phase02
LOCAL_SRC_FILES := mre.cpp bridge.cpp
LOCAL_CPPFLAGS := -std=c++20 -fno-exceptions -fno-rtti -fvisibility=hidden -Wall -Wextra
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)

# Isolate Vulkan from the physics library so a loader failure can use Canvas.
include $(CLEAR_VARS)
LOCAL_MODULE := mre_vk02
LOCAL_SRC_FILES := vulkan.cpp vk_bridge.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../../../build/generated/mre
LOCAL_CPPFLAGS := -std=c++20 -fno-exceptions -fno-rtti -fvisibility=hidden -Wall -Wextra
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384
LOCAL_LDLIBS := -lvulkan -landroid -llog -ljnigraphics
include $(BUILD_SHARED_LIBRARY)
