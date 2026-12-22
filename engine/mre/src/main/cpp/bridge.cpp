#include "mre.h"
#include <jni.h>
#include <new>
#include <type_traits>
#include <stdint.h>

// Each control owns a direct buffer. The VM owns its lifetime and there is no
// process-global native handle table or pointer stored in Kotlin. Placement
// construction is safe because Engine is trivially destructible.
using mre::Engine;
static_assert(std::is_trivially_destructible_v<Engine>);

static Engine* address(JNIEnv* env, jobject storage) {
    const auto size = storage ? env->GetDirectBufferCapacity(storage) : 0;
    void* ptr = size >= static_cast<jlong>(sizeof(Engine)) ? env->GetDirectBufferAddress(storage) : nullptr;
    if (!ptr || reinterpret_cast<uintptr_t>(ptr) % alignof(Engine)) {
        env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), "Invalid MRE storage");
        return nullptr;
    }
    return static_cast<Engine*>(ptr);
}
extern "C" JNIEXPORT jint JNICALL
Java_studio_mubilabs_mre_NativeBridge_capacity(JNIEnv*, jobject) {
    return static_cast<jint>(sizeof(Engine));
}
extern "C" JNIEXPORT void JNICALL
Java_studio_mubilabs_mre_NativeBridge_initialize(JNIEnv* env, jobject, jobject storage,
                                                jint tab, jfloat value, jint tabCount) {
    if (tabCount < 2 || tabCount > 5) {
        env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), "Expected 2 to 5 tabs");
        return;
    }
    if (auto* ptr = address(env, storage)) {
        auto* instance = ::new (ptr) Engine();
        instance->reset(tab, value, tabCount);
    }
}
extern "C" JNIEXPORT jboolean JNICALL
Java_studio_mubilabs_mre_NativeBridge_advance(JNIEnv* env, jobject, jobject storage,
    jfloat dt, jint kind, jfloat target, jint phase, jboolean reduced, jfloatArray result, jfloat velocity) {
    auto* engine = address(env,storage);
    if (!engine) return JNI_FALSE;
    if (!result || env->GetArrayLength(result) < Engine::kFrameSize ||
        kind < Engine::Navigation || kind > Engine::Button ||
        phase < Engine::Release || phase > Engine::Cancel) {
        env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), "Invalid MRE frame");
        return JNI_FALSE;
    }
    jfloat frame[Engine::kFrameSize];
    const bool active = engine->step(dt, kind, target, phase, reduced, frame, velocity);
    env->SetFloatArrayRegion(result, 0, Engine::kFrameSize, frame);
    return active ? JNI_TRUE : JNI_FALSE;
}
