#include <jni.h>
#include <android/native_window_jni.h>
#include <stdint.h>

namespace mre {
void* createVulkan(ANativeWindow*);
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
Java_studio_mubilabs_mre_VkBridge_present(JNIEnv* env, jobject, jlong handle, jfloatArray params) {
    if (!handle || !params || env->GetArrayLength(params) != 20) return JNI_FALSE;
    jfloat push[20];
    env->GetFloatArrayRegion(params, 0, 20, push);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return mre::drawVulkan(reinterpret_cast<void*>(static_cast<intptr_t>(handle)),push)
        ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_studio_mubilabs_mre_VkBridge_close(JNIEnv*, jobject, jlong handle) {
    if (handle) mre::destroyVulkan(reinterpret_cast<void*>(static_cast<intptr_t>(handle)));
}
