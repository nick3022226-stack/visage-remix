#include "engine_core.h"

#include <jni.h>
#include <mutex>
#include <string>
#include <vector>

namespace {

visage::TextEngine g_text;
visage::VisionEngine g_vision;
std::mutex g_init_mutex;
bool g_inited = false;

std::string jstring_to_utf8(JNIEnv* env, jstring value) {
    if (!value) return {};
    const jsize len = env->GetStringLength(value);
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (!chars) return {};
    std::string out;
    out.reserve(static_cast<size_t>(len) * 2 + 8);
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len) {
            const uint32_t lo = chars[i + 1];
            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                ++i;
            }
        }
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    env->ReleaseStringChars(value, chars);
    return out;
}

jstring utf8_to_jstring(JNIEnv* env, const std::string& value) {
    std::vector<jchar> utf16;
    utf16.reserve(value.size() + 8);
    size_t i = 0;
    const size_t n = value.size();
    while (i < n) {
        uint32_t cp = 0;
        unsigned char c = static_cast<unsigned char>(value[i]);
        if (c < 0x80) {
            cp = c;
            i += 1;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < n) {
            cp = ((c & 0x1F) << 6) | (static_cast<unsigned char>(value[i + 1]) & 0x3F);
            i += 2;
        } else if ((c & 0xF0) == 0xE0 && i + 2 < n) {
            cp = ((c & 0x0F) << 12) | ((static_cast<unsigned char>(value[i + 1]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(value[i + 2]) & 0x3F);
            i += 3;
        } else if ((c & 0xF8) == 0xF0 && i + 3 < n) {
            cp = ((c & 0x07) << 18) | ((static_cast<unsigned char>(value[i + 1]) & 0x3F) << 12) |
                 ((static_cast<unsigned char>(value[i + 2]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(value[i + 3]) & 0x3F);
            i += 4;
        } else {
            cp = 0xFFFD;
            i += 1;
        }
        if (cp <= 0xFFFF) {
            utf16.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeInit(JNIEnv*, jobject, jboolean verbose) {
    std::lock_guard<std::mutex> lock(g_init_mutex);
    if (!g_inited) {
        visage::backend_init(verbose == JNI_TRUE);
        g_inited = true;
    }
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeSystemInfo(JNIEnv* env, jobject) {
    return utf8_to_jstring(env, visage::system_info());
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeLoadText(JNIEnv* env, jobject, jstring model_path, jint n_ctx, jint n_threads) {
    std::string err;
    const std::string path = jstring_to_utf8(env, model_path);
    if (!g_text.load(path, n_ctx, n_threads, err)) {
        return utf8_to_jstring(env, err.empty() ? "Could not load the local model" : err);
    }
    return utf8_to_jstring(env, "");
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeResetChat(JNIEnv* env, jobject, jstring system_prompt) {
    std::string err;
    if (!g_text.reset(jstring_to_utf8(env, system_prompt), err)) {
        return utf8_to_jstring(env, err.empty() ? "Could not reset chat" : err);
    }
    return utf8_to_jstring(env, "");
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeStartUser(JNIEnv* env, jobject, jstring prompt, jint max_tokens) {
    std::string err;
    if (!g_text.start_user(jstring_to_utf8(env, prompt), max_tokens, err)) {
        return utf8_to_jstring(env, err.empty() ? "Could not start generation" : err);
    }
    return utf8_to_jstring(env, "");
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeNextToken(JNIEnv* env, jobject) {
    bool finished = true;
    std::string out = g_text.next_token(finished);
    if (out.empty() && finished) return nullptr;
    return utf8_to_jstring(env, out);
}

JNIEXPORT void JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeCancelText(JNIEnv*, jobject) {
    g_text.cancel();
}

JNIEXPORT void JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeUnloadText(JNIEnv*, jobject) {
    g_text.unload();
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeLoadVision(JNIEnv* env, jobject, jstring model_path, jstring mmproj_path, jint n_ctx, jint n_threads) {
    std::string err;
    const std::string model = jstring_to_utf8(env, model_path);
    const std::string mmproj = jstring_to_utf8(env, mmproj_path);
    if (!g_vision.load(model, mmproj, n_ctx, n_threads, err)) {
        return utf8_to_jstring(env, err.empty() ? "Could not load the local vision model" : err);
    }
    return utf8_to_jstring(env, "");
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeStartVision(JNIEnv* env, jobject, jbyteArray rgb, jint width, jint height, jstring prompt, jint max_tokens) {
    std::string err;
    if (!rgb) return utf8_to_jstring(env, "No image data");
    const jsize len = env->GetArrayLength(rgb);
    if (len <= 0) return utf8_to_jstring(env, "Empty image data");
    std::vector<unsigned char> pixels(static_cast<size_t>(len));
    env->GetByteArrayRegion(rgb, 0, len, reinterpret_cast<jbyte*>(pixels.data()));
    if (!g_vision.start(pixels.data(), width, height, jstring_to_utf8(env, prompt), max_tokens, err)) {
        return utf8_to_jstring(env, err.empty() ? "Could not analyze the image" : err);
    }
    return utf8_to_jstring(env, "");
}

JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeNextVisionToken(JNIEnv* env, jobject) {
    bool finished = true;
    std::string out = g_vision.next_token(finished);
    if (out.empty() && finished) return nullptr;
    return utf8_to_jstring(env, out);
}

JNIEXPORT void JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeCancelVision(JNIEnv*, jobject) {
    g_vision.cancel();
}

JNIEXPORT void JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeUnloadVision(JNIEnv*, jobject) {
    g_vision.unload();
}

} // extern "C"
