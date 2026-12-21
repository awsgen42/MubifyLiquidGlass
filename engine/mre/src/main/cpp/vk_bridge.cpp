#include <jni.h>
#include <android/native_window_jni.h>
#include <android/bitmap.h>
#include <stdint.h>

namespace mre {
void* createVulkan(ANativeWindow*);
bool stageVulkan(void*, const void*, uint32_t, uint32_t, uint32_t);
bool drawVulkan(void*, const float*);
void destroyVulkan(void*);
}

// Only the render worker owns a handle. A Surface may be unbound while the
// worker is still presenting, so the renderer retains its own window reference.
extern "C" JNIEXPORT jlong JNICALL
Java_studio_mubilabs_mre_VkBridge_open(JNIEnv* env, jobject, jobject surface) {
    if (!surface) return 0;
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) return 0;
    auto* renderer = mre::createVulkan(window);
    ANativeWindow_release(window);
    return reinterpret_cast<intptr_t>(renderer);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_studio_mubilabs_mre_VkBridge_present(JNIEnv* env, jobject, jlong handle,
                                         jfloatArray params, jobject upload) {
    if (!handle || !params || env->GetArrayLength(params) != 24) return JNI_FALSE;
    jfloat push[24];
    env->GetFloatArrayRegion(params, 0, 24, push);
    if (env->ExceptionCheck()) return JNI_FALSE;
    auto* renderer = reinterpret_cast<void*>(static_cast<intptr_t>(handle));
    // A null bitmap reuses the renderer's resident backdrop. Copy rows only
    // on a new revision. No Java pixels are retained during presentation.
    if (upload) {
        AndroidBitmapInfo bitmap{};
        if (AndroidBitmap_getInfo(env, upload, &bitmap) != ANDROID_BITMAP_RESULT_SUCCESS ||
            bitmap.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return JNI_FALSE;
        void* pixels = nullptr;
        if (AndroidBitmap_lockPixels(env, upload, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS)
            return JNI_FALSE;
        const bool staged = mre::stageVulkan(renderer, pixels, bitmap.width, bitmap.height,
                                              bitmap.stride);
        if (AndroidBitmap_unlockPixels(env, upload) != ANDROID_BITMAP_RESULT_SUCCESS || !staged)
            return JNI_FALSE;
    }
    return mre::drawVulkan(renderer, push) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_studio_mubilabs_mre_VkBridge_close(JNIEnv*, jobject, jlong handle) {
    if (handle) mre::destroyVulkan(reinterpret_cast<void*>(static_cast<intptr_t>(handle)));
}
