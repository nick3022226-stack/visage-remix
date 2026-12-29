#include <jni.h>

#include "tts_runner.h"

#include <algorithm>
#include <cstdint>
#include <exception>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <unistd.h>
#include <vector>

namespace {
std::mutex g_tts_mutex;
codec_common::tts_runner_session * g_tts_session = nullptr;
std::string g_tts_error;
int32_t g_tts_sample_rate = 0;

std::string from_java(JNIEnv * env, jstring value) {
    if (value == nullptr) return {};
    const jsize len = env->GetStringLength(value);
    const jchar * chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) return {};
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

jstring to_java(JNIEnv * env, const std::string & value) {
    std::vector<jchar> utf16;
    utf16.reserve(value.size());
    size_t i = 0;
    while (i < value.size()) {
        const unsigned char c = static_cast<unsigned char>(value[i]);
        uint32_t cp = 0;
        if (c < 0x80) {
            cp = c;
            ++i;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < value.size()) {
            cp = ((c & 0x1F) << 6) | (static_cast<unsigned char>(value[i + 1]) & 0x3F);
            i += 2;
        } else if ((c & 0xF0) == 0xE0 && i + 2 < value.size()) {
            cp = ((c & 0x0F) << 12) | ((static_cast<unsigned char>(value[i + 1]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(value[i + 2]) & 0x3F);
            i += 3;
        } else if ((c & 0xF8) == 0xF0 && i + 3 < value.size()) {
            cp = ((c & 0x07) << 18) | ((static_cast<unsigned char>(value[i + 1]) & 0x3F) << 12) |
                 ((static_cast<unsigned char>(value[i + 2]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(value[i + 3]) & 0x3F);
            i += 4;
        } else {
            cp = 0xFFFD;
            ++i;
        }
        if (cp <= 0xFFFF) {
            utf16.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }
    const jchar empty = 0;
    const jchar * chars = utf16.empty() ? &empty : utf16.data();
    return env->NewString(chars, static_cast<jsize>(utf16.size()));
}

void release_session() {
    if (g_tts_session != nullptr) {
        codec_common::tts_runner_free(g_tts_session);
        g_tts_session = nullptr;
    }
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeLoadTts(
        JNIEnv * env, jobject /* thiz */, jstring codec_path, jstring backbone_path, jint n_threads) {
    std::lock_guard<std::mutex> lock(g_tts_mutex);
    release_session();
    g_tts_error.clear();
    g_tts_sample_rate = 0;

    try {
        codec_common::tts_runner_params params;
        params.codec_path = from_java(env, codec_path);
        params.backbone_path = from_java(env, backbone_path);
        params.n_threads = std::max(1, static_cast<int32_t>(n_threads));
        params.use_gpu = false;
        params.n_parallel = 1;
        std::string error;
        g_tts_session = codec_common::tts_runner_load(params, &error);
        if (g_tts_session == nullptr) {
            g_tts_error = error.empty() ? "Qwen3-TTS model loading failed." : error;
            return to_java(env, g_tts_error);
        }
    } catch (const std::exception & e) {
        g_tts_error = std::string("Qwen3-TTS model loading failed: ") + e.what();
        return to_java(env, g_tts_error);
    } catch (...) {
        g_tts_error = "Qwen3-TTS model loading failed unexpectedly.";
        return to_java(env, g_tts_error);
    }
    return to_java(env, "");
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeSynthesizeTts(
        JNIEnv * env, jobject /* thiz */, jstring text, jstring reference_audio_path, jstring reference_text) {
    std::lock_guard<std::mutex> lock(g_tts_mutex);
    g_tts_error.clear();
    if (g_tts_session == nullptr) {
        g_tts_error = "Qwen3-TTS is not loaded.";
        return nullptr;
    }

    try {
        codec_common::tts_runner_params params;
        params.text = from_java(env, text);
        const std::string reference_path = from_java(env, reference_audio_path);
        const std::string transcript = from_java(env, reference_text);
        params.ref_text = transcript;
        if (!reference_path.empty()) {
            const std::string speaker_path = reference_path + ".qwen-" +
                std::to_string(std::hash<std::string>{}(transcript)) + ".speaker.gguf";
            if (access(speaker_path.c_str(), F_OK) == 0) {
                params.speaker_file = speaker_path;
            } else {
                params.ref_audio_path = reference_path;
                params.save_speaker = speaker_path;
            }
        }
        params.n_threads = 1;
        params.use_gpu = false;
        codec_common::tts_runner_result result;
        if (!codec_common::tts_runner_run(g_tts_session, params, &result)) {
            g_tts_error = result.error.empty() ? "Qwen3-TTS speech synthesis failed." : result.error;
            return nullptr;
        }
        if (result.sample_rate <= 0 || result.n_channels <= 0) {
            g_tts_error = "Qwen3-TTS returned invalid audio format metadata.";
            return nullptr;
        }

        std::vector<float> mono;
        const float * samples = result.pcm.data();
        size_t sample_count = result.pcm.size();
        if (result.n_channels != 1) {
            mono = codec_common::downmix_mono(samples, sample_count / static_cast<size_t>(result.n_channels), result.n_channels);
            samples = mono.data();
            sample_count = mono.size();
        }
        if (sample_count > static_cast<size_t>(INT32_MAX)) {
            g_tts_error = "Generated audio is too large to play on this device.";
            return nullptr;
        }

        jfloatArray output = env->NewFloatArray(static_cast<jsize>(sample_count));
        if (output == nullptr) {
            g_tts_error = "Could not allocate the audio playback buffer.";
            return nullptr;
        }
        if (sample_count > 0) {
            env->SetFloatArrayRegion(output, 0, static_cast<jsize>(sample_count), samples);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                g_tts_error = "Could not transfer generated audio to the Android player.";
                return nullptr;
            }
        }
        g_tts_sample_rate = result.sample_rate;
        return output;
    } catch (const std::exception & e) {
        g_tts_error = std::string("Qwen3-TTS speech synthesis failed: ") + e.what();
        return nullptr;
    } catch (...) {
        g_tts_error = "Qwen3-TTS speech synthesis failed unexpectedly.";
        return nullptr;
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeTtsSampleRate(JNIEnv *, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_tts_mutex);
    return g_tts_sample_rate;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeTtsLastError(JNIEnv * env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_tts_mutex);
    return to_java(env, g_tts_error);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nixpix_visage_engine_NativeEngine_nativeUnloadTts(JNIEnv *, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_tts_mutex);
    release_session();
    g_tts_sample_rate = 0;
    g_tts_error.clear();
}
