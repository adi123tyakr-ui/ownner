#include <jni.h>
#include <mutex>
#include "llm_core.h"

static LlmCore g_core;
static std::mutex g_mu;
static volatile bool g_stop = false;

static std::string str(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string r(c);
    env->ReleaseStringUTFChars(s, c);
    return r;
}

// Convert possibly-partial UTF-8 into a Java string safely (Modified UTF-8 needs care with 4-byte chars).
static jstring jstr(JNIEnv *env, const std::string &s) {
    jbyteArray arr = env->NewByteArray(s.size());
    env->SetByteArrayRegion(arr, 0, s.size(), reinterpret_cast<const jbyte *>(s.data()));
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    jstring enc = env->NewStringUTF("UTF-8");
    auto r = (jstring) env->NewObject(cls, ctor, arr, enc);
    env->DeleteLocalRef(arr); env->DeleteLocalRef(enc); env->DeleteLocalRef(cls);
    return r;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jarvisx_ai_LlamaNative_load(JNIEnv *env, jobject, jstring path, jint ctx, jint threads, jfloat temp, jint maxTok) {
    std::lock_guard<std::mutex> l(g_mu);
    LlmParams p; p.n_ctx = ctx; p.n_threads = threads; p.temperature = temp; p.max_tokens = maxTok;
    return jstr(env, g_core.load(str(env, path), p));
}

extern "C" JNIEXPORT void JNICALL
Java_com_jarvisx_ai_LlamaNative_unload(JNIEnv *, jobject) { std::lock_guard<std::mutex> l(g_mu); g_core.unload(); }

extern "C" JNIEXPORT jstring JNICALL
Java_com_jarvisx_ai_LlamaNative_describe(JNIEnv *env, jobject) { return jstr(env, g_core.description()); }

extern "C" JNIEXPORT void JNICALL
Java_com_jarvisx_ai_LlamaNative_stop(JNIEnv *, jobject) { g_stop = true; }

// roles/contents parallel arrays; callback.onToken(String): Boolean
extern "C" JNIEXPORT jstring JNICALL
Java_com_jarvisx_ai_LlamaNative_chat(JNIEnv *env, jobject, jobjectArray roles, jobjectArray contents, jobject callback) {
    std::lock_guard<std::mutex> l(g_mu);
    g_stop = false;
    std::vector<std::pair<std::string, std::string>> msgs;
    jsize n = env->GetArrayLength(roles);
    for (jsize i = 0; i < n; i++) {
        auto r = (jstring) env->GetObjectArrayElement(roles, i);
        auto c = (jstring) env->GetObjectArrayElement(contents, i);
        msgs.emplace_back(str(env, r), str(env, c));
        env->DeleteLocalRef(r); env->DeleteLocalRef(c);
    }
    jclass cbc = env->GetObjectClass(callback);
    jmethodID on = env->GetMethodID(cbc, "onToken", "(Ljava/lang/String;)Z");
    std::string pending; // hold back incomplete UTF-8 sequences
    std::string err;
    g_core.chat(msgs, [&](const std::string &piece) {
        pending += piece;
        size_t cut = pending.size();
        // find last complete UTF-8 boundary
        for (size_t back = 1; back <= 3 && back <= pending.size(); back++) {
            unsigned char c = pending[pending.size() - back];
            if ((c & 0xC0) == 0x80) continue;
            int need = (c & 0x80) == 0 ? 1 : (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : 4;
            if (need > (int) back) cut = pending.size() - back;
            break;
        }
        std::string ready = pending.substr(0, cut);
        pending = pending.substr(cut);
        if (!ready.empty()) {
            jstring js = jstr(env, ready);
            jboolean keep = env->CallBooleanMethod(callback, on, js);
            env->DeleteLocalRef(js);
            if (!keep) return false;
        }
        return !g_stop;
    }, err);
    if (!pending.empty()) { jstring js = jstr(env, pending); env->CallBooleanMethod(callback, on, js); env->DeleteLocalRef(js); }
    return jstr(env, err);
}
