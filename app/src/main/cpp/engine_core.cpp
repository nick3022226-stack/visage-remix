#include "engine_core.h"

#include "chat.h"
#include "common.h"
#include "llama.h"
#include "mtmd-helper.h"
#include "mtmd.h"
#include "sampling.h"

#include <algorithm>
#include <atomic>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <stdexcept>
#include <string>
#include <unistd.h>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#define VISAGE_TAG "VisageNative"
#define VLOG(prio, ...) __android_log_print(prio, VISAGE_TAG, __VA_ARGS__)
#else
#define VLOG(prio, ...) do { fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#endif

namespace visage {

namespace {

std::atomic<bool> g_verbose{false};

void log_callback(enum ggml_log_level level, const char* text, void*) {
    if (!text) return;
    if (!g_verbose.load() && level != GGML_LOG_LEVEL_ERROR && level != GGML_LOG_LEVEL_WARN) {
        return;
    }
#ifdef __ANDROID__
    int prio = ANDROID_LOG_DEBUG;
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: prio = ANDROID_LOG_ERROR; break;
        case GGML_LOG_LEVEL_WARN:  prio = ANDROID_LOG_WARN; break;
        case GGML_LOG_LEVEL_INFO:  prio = ANDROID_LOG_INFO; break;
        default: prio = ANDROID_LOG_DEBUG; break;
    }
    __android_log_write(prio, VISAGE_TAG, text);
#else
    fputs(text, stderr);
#endif
}

bool valid_utf8(const std::string& s) {
    const unsigned char* bytes = reinterpret_cast<const unsigned char*>(s.data());
    size_t i = 0;
    const size_t n = s.size();
    while (i < n) {
        unsigned char c = bytes[i];
        size_t len;
        if (c < 0x80) {
            len = 1;
        } else if ((c & 0xE0) == 0xC0) {
            len = 2;
            if (c < 0xC2) return false;
        } else if ((c & 0xF0) == 0xE0) {
            len = 3;
        } else if ((c & 0xF8) == 0xF0) {
            len = 4;
            if (c > 0xF4) return false;
        } else {
            return false;
        }
        if (i + len > n) return false; // incomplete sequence — wait for more bytes
        for (size_t k = 1; k < len; ++k) {
            if ((bytes[i + k] & 0xC0) != 0x80) return false;
        }
        if (len == 3) {
            if (c == 0xE0 && bytes[i + 1] < 0xA0) return false;
            if (c == 0xED && bytes[i + 1] >= 0xA0) return false;
        } else if (len == 4) {
            if (c == 0xF0 && bytes[i + 1] < 0x90) return false;
            if (c == 0xF4 && bytes[i + 1] >= 0x90) return false;
        }
        i += len;
    }
    return true;
}

struct GenState {
    llama_pos n_past = 0;
    int generated = 0;
    int max_tokens = 128;
    bool done = true;
    bool finished = false;
    bool finalized = false;
    bool error = false;
    std::string text;
    std::string cached;
    std::atomic<bool> cancelled{false};

    void reset_all() {
        n_past = 0;
        generated = 0;
        max_tokens = 128;
        done = true;
        finished = false;
        finalized = false;
        error = false;
        text.clear();
        cached.clear();
        cancelled.store(false);
    }
};

void reset_gen_state(GenState& g, llama_pos n_past, int max_tokens) {
    g.n_past = n_past;
    g.generated = 0;
    g.max_tokens = max_tokens;
    g.done = false;
    g.finished = false;
    g.finalized = false;
    g.error = false;
    g.text.clear();
    g.cached.clear();
    g.cancelled.store(false);
}

bool decode_tokens(llama_context* ctx, common_batch& batch, const llama_tokens& tokens,
                   llama_pos start_pos, bool logits_last, int n_batch) {
    if (tokens.empty()) return true;
    for (size_t i = 0; i < tokens.size(); i += static_cast<size_t>(n_batch)) {
        const size_t count = std::min(tokens.size() - i, static_cast<size_t>(n_batch));
        batch.clear();
        for (size_t j = 0; j < count; ++j) {
            const bool want_logits = logits_last && (i + j + 1 == tokens.size());
            batch.add(tokens[i + j], start_pos + static_cast<llama_pos>(i + j), 0, want_logits);
        }
        if (llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            return false;
        }
    }
    return true;
}

// Shared token-by-token generation. Returns a valid UTF-8 piece (possibly empty while
// assembling a multi-byte character). g.finished is set when generation is over.
std::string gen_next(llama_context* ctx, llama_model* model, common_sampler* sampler,
                     common_batch& batch, GenState& g) {
    g.finished = false;
    if (g.done) {
        g.finished = true;
        return "";
    }
    if (g.cancelled.load()) {
        g.done = true;
        g.finished = true;
        return "";
    }
    if (g.generated >= g.max_tokens) {
        g.done = true;
        g.finished = true;
        return "";
    }

    const llama_vocab* vocab = llama_model_get_vocab(model);
    llama_token token = common_sampler_sample(sampler, ctx, -1);
    if (token < 0) {
        g.error = true;
        g.done = true;
        g.finished = true;
        return "";
    }
    common_sampler_accept(sampler, token, true);

    if (llama_vocab_is_eog(vocab, token)) {
        g.done = true;
        g.finished = true;
        return "";
    }

    const std::string piece = common_token_to_piece(ctx, token);
    g.generated++;

    batch.clear();
    batch.add(token, g.n_past, 0, true);
    if (llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
        g.error = true;
        g.done = true;
        g.finished = true;
        return "";
    }
    g.n_past++;
    g.cached += piece;

    if (!valid_utf8(g.cached)) {
        return "";
    }
    std::string out = g.cached;
    g.cached.clear();

    static const char* kStops[] = {"<|im_end|>", "<|endoftext|>", "</s>", "<|end|>"};
    for (const char* stop : kStops) {
        const size_t pos = out.find(stop);
        if (pos != std::string::npos) {
            std::string prefix = out.substr(0, pos);
            g.text += prefix;
            g.done = true;
            g.finished = true;
            return prefix;
        }
    }

    g.text += out;
    if (g.generated >= g.max_tokens) {
        g.done = true;
    }
    return out;
}

common_params_sampling make_sampling(float temp, float top_p, int top_k, float repeat_penalty) {
    common_params_sampling s;
    s.seed = LLAMA_DEFAULT_SEED;
    s.temp = temp;
    s.top_p = top_p;
    s.top_k = top_k;
    s.min_p = 0.05f;
    s.penalty_last_n = 128;
    s.penalty_repeat = repeat_penalty;
    s.penalty_freq = 0.0f;
    s.penalty_present = 0.0f;
    s.dry_multiplier = 0.0f;
    return s;
}

int clamp_threads(int n_threads) {
    if (n_threads <= 0) {
        const int hw = static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN));
        n_threads = std::max(2, std::min(4, hw - 1));
    }
    return std::max(1, std::min(n_threads, 8));
}

} // namespace

// ---------------------------------------------------------------------------
// TextEngine
// ---------------------------------------------------------------------------

struct TextEngine::Impl {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    common_chat_templates_ptr tmpls;
    common_sampler* sampler = nullptr;
    std::unique_ptr<common_batch> batch;
    common_params_sampling sparams;

    std::vector<common_chat_msg> history;
    std::string system_prompt;
    int n_ctx = 4096;
    int n_batch = 512;
    bool primed = false;
    bool needs_reset = true;
    GenState gen;

    void destroy() {
        if (sampler) { common_sampler_free(sampler); sampler = nullptr; }
        batch.reset();
        tmpls.reset();
        if (ctx) { llama_free(ctx); ctx = nullptr; }
        if (model) { llama_model_free(model); model = nullptr; }
        history.clear();
        primed = false;
        needs_reset = true;
        gen.done = true;
        gen.cancelled.store(true);
    }

    bool reset_locked(const std::string& sys, std::string& err) {
        if (!ctx || !tmpls) { err = "Text engine is not loaded"; return false; }
        llama_memory_clear(llama_get_memory(ctx), true);
        history.clear();
        gen.reset_all();
        primed = false;
        needs_reset = true;
        system_prompt = sys;

        common_chat_msg msg;
        msg.role = "system";
        msg.content = sys;
        std::string formatted;
        try {
            formatted = common_chat_format_single(tmpls.get(), {}, msg, false, true);
        } catch (const std::exception& e) {
            VLOG(ANDROID_LOG_ERROR, "system format failed: %s", e.what());
            formatted = "<|im_start|>system\n" + sys + "<|im_end|>\n";
        }
        if (formatted.empty()) {
            formatted = "<|im_start|>system\n" + sys + "<|im_end|>\n";
        }
        history.push_back(msg);

        llama_tokens tokens = common_tokenize(ctx, formatted, true, true);
        if (tokens.empty()) { err = "Failed to tokenize system prompt"; return false; }
        if (static_cast<int>(tokens.size()) > n_ctx - 256) {
            err = "System prompt is too long";
            return false;
        }
        if (!decode_tokens(ctx, *batch, tokens, 0, false, n_batch)) {
            err = "Failed to decode system prompt";
            return false;
        }
        gen.n_past = static_cast<llama_pos>(tokens.size());
        common_sampler_reset(sampler);
        primed = true;
        needs_reset = false;
        return true;
    }

};

TextEngine::TextEngine() : impl_(std::make_unique<Impl>()) {}
TextEngine::~TextEngine() { unload(); }
bool TextEngine::loaded() const { return impl_ && impl_->ctx != nullptr; }

bool TextEngine::load(const std::string& model_path, int n_ctx, int n_threads, std::string& err) {
    Impl& d = *impl_;
    d.destroy();
    const int threads = clamp_threads(n_threads);

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    d.model = llama_model_load_from_file(model_path.c_str(), mp);
    if (!d.model) {
        err = "Could not load local text model from " + model_path;
        return false;
    }

    llama_context_params cp = llama_context_default_params();
    d.n_ctx = std::max(1024, n_ctx);
    d.n_batch = 512;
    cp.n_ctx = static_cast<uint32_t>(d.n_ctx);
    cp.n_batch = static_cast<uint32_t>(d.n_batch);
    cp.n_ubatch = static_cast<uint32_t>(d.n_batch);
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    d.ctx = llama_init_from_model(d.model, cp);
    if (!d.ctx) {
        err = "Could not create local inference context";
        d.destroy();
        return false;
    }

    const char* tpl = llama_model_chat_template(d.model, nullptr);
    d.tmpls = common_chat_templates_init(d.model, tpl ? "" : "chatml");
    d.batch = std::make_unique<common_batch>(d.ctx);
    d.sparams = make_sampling(0.65f, 0.90f, 40, 1.12f);
    d.sampler = common_sampler_init(d.model, d.sparams);
    if (!d.sampler) {
        err = "Could not create sampler";
        d.destroy();
        return false;
    }
    d.primed = false;
    d.needs_reset = true;
    d.gen.done = true;
    err.clear();
    return true;
}

void TextEngine::unload() {
    if (impl_) impl_->destroy();
}

bool TextEngine::reset(const std::string& system_prompt, std::string& err) {
    Impl& d = *impl_;
    if (!d.ctx) { err = "Text engine is not loaded"; return false; }
    return d.reset_locked(system_prompt, err);
}

bool TextEngine::start_user(const std::string& user_prompt, int max_tokens, std::string& err) {
    Impl& d = *impl_;
    if (!d.ctx || !d.sampler || !d.tmpls) { err = "Text engine is not loaded"; return false; }
    max_tokens = std::max(16, std::min(max_tokens, 384));

    if (d.needs_reset || !d.primed) {
        if (!d.reset_locked(d.system_prompt, err)) return false;
    }

    // The KV cache ends at gen.n_past after both reset and each completed turn.
    const llama_pos base_pos = d.primed ? d.gen.n_past : 0;

    common_chat_msg msg;
    msg.role = "user";
    msg.content = user_prompt;

    std::string formatted;
    try {
        formatted = common_chat_format_single(d.tmpls.get(), d.history, msg, true, true);
    } catch (const std::exception& e) {
        VLOG(ANDROID_LOG_ERROR, "user format failed: %s", e.what());
        d.needs_reset = true;
        err = "Chat template error";
        return false;
    }
    if (formatted.empty()) {
        d.needs_reset = true;
        err = "Chat template returned an empty prompt";
        return false;
    }

    llama_tokens tokens = common_tokenize(d.ctx, formatted, false, true);
    const int budget = d.n_ctx - max_tokens - 16;

    // Overflow: restart with system prompt + current user message so chat never dead-ends.
    if (!d.primed || base_pos + static_cast<llama_pos>(tokens.size()) > budget) {
        if (!d.reset_locked(d.system_prompt, err)) return false;
        try {
            formatted = common_chat_format_single(d.tmpls.get(), d.history, msg, true, true);
        } catch (const std::exception& e) {
            d.needs_reset = true;
            err = "Chat template error";
            return false;
        }
        tokens = common_tokenize(d.ctx, formatted, false, true);
    }

    const llama_pos prompt_pos = d.primed ? d.gen.n_past : 0;

    bool truncated = false;
    if (static_cast<int>(tokens.size()) > d.n_ctx - max_tokens - 16) {
        const size_t keep = static_cast<size_t>(std::max(16, d.n_ctx - max_tokens - 16));
        if (tokens.size() > keep) {
            tokens.erase(tokens.begin(), tokens.end() - keep);
            truncated = true;
        }
    }
    if (tokens.empty()) { err = "Empty user prompt"; return false; }

    if (!decode_tokens(d.ctx, *d.batch, tokens, prompt_pos, true, d.n_batch)) {
        d.needs_reset = true;
        err = "Failed to process the prompt";
        return false;
    }

    d.history.push_back(msg);
    d.gen.reset_all();
    reset_gen_state(d.gen, prompt_pos + static_cast<llama_pos>(tokens.size()), max_tokens);
    if (truncated) d.needs_reset = true;
    common_sampler_reset(d.sampler);
    err.clear();
    return true;
}

std::string TextEngine::next_token(bool& finished) {
    Impl& d = *impl_;
    if (!d.ctx || !d.sampler) { finished = true; return ""; }
    std::string out = gen_next(d.ctx, d.model, d.sampler, *d.batch, d.gen);
    finished = d.gen.finished;
    if (d.gen.finished && !d.gen.finalized) {
        d.gen.finalized = true;
        if (d.gen.error || d.gen.text.empty()) {
            d.needs_reset = true;
        } else {
            common_chat_msg msg;
            msg.role = "assistant";
            msg.content = d.gen.text;
            d.history.push_back(msg);
        }
    }
    return out;
}

void TextEngine::cancel() {
    if (impl_) impl_->gen.cancelled.store(true);
}

// ---------------------------------------------------------------------------
// VisionEngine
// ---------------------------------------------------------------------------

struct VisionEngine::Impl {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    mtmd_context* vision = nullptr;
    common_chat_templates_ptr tmpls;
    common_sampler* sampler = nullptr;
    std::unique_ptr<common_batch> batch;
    int n_ctx = 4096;
    int n_batch = 512;
    GenState gen;

    void destroy() {
        if (sampler) { common_sampler_free(sampler); sampler = nullptr; }
        batch.reset();
        tmpls.reset();
        if (vision) { mtmd_free(vision); vision = nullptr; }
        if (ctx) { llama_free(ctx); ctx = nullptr; }
        if (model) { llama_model_free(model); model = nullptr; }
        gen.done = true;
        gen.cancelled.store(true);
    }
};

VisionEngine::VisionEngine() : impl_(std::make_unique<Impl>()) {}
VisionEngine::~VisionEngine() { unload(); }
bool VisionEngine::loaded() const { return impl_ && impl_->vision != nullptr && impl_->ctx != nullptr; }

bool VisionEngine::load(const std::string& model_path, const std::string& mmproj_path, int n_ctx, int n_threads, std::string& err) {
    Impl& d = *impl_;
    d.destroy();
    const int threads = clamp_threads(n_threads);

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    d.model = llama_model_load_from_file(model_path.c_str(), mp);
    if (!d.model) {
        err = "Could not load local vision model";
        return false;
    }

    llama_context_params cp = llama_context_default_params();
    d.n_ctx = std::max(1024, n_ctx);
    d.n_batch = 512;
    cp.n_ctx = static_cast<uint32_t>(d.n_ctx);
    cp.n_batch = static_cast<uint32_t>(d.n_batch);
    cp.n_ubatch = static_cast<uint32_t>(d.n_batch);
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    d.ctx = llama_init_from_model(d.model, cp);
    if (!d.ctx) {
        err = "Could not create vision context";
        d.destroy();
        return false;
    }

    mtmd_context_params vp = mtmd_context_params_default();
    vp.use_gpu = false;
    vp.print_timings = false;
    vp.n_threads = threads;
    vp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    vp.warmup = false;
    d.vision = mtmd_init_from_file(mmproj_path.c_str(), d.model, vp);
    if (!d.vision) {
        err = "Could not load vision projector";
        d.destroy();
        return false;
    }
    if (!mtmd_support_vision(d.vision)) {
        err = "This projector does not support image input";
        d.destroy();
        return false;
    }

    const char* tpl = llama_model_chat_template(d.model, nullptr);
    d.tmpls = common_chat_templates_init(d.model, tpl ? "" : "chatml");
    d.batch = std::make_unique<common_batch>(d.ctx);
    common_params_sampling sp = make_sampling(0.20f, 0.85f, 32, 1.05f);
    d.sampler = common_sampler_init(d.model, sp);
    if (!d.sampler) {
        err = "Could not create vision sampler";
        d.destroy();
        return false;
    }
    d.gen.done = true;
    err.clear();
    return true;
}

void VisionEngine::unload() {
    if (impl_) impl_->destroy();
}

bool VisionEngine::start(const unsigned char* rgb, int width, int height, const std::string& prompt, int max_tokens, std::string& err) {
    Impl& d = *impl_;
    if (!d.vision || !d.ctx || !d.sampler) { err = "Vision engine is not loaded"; return false; }
    if (!rgb || width <= 0 || height <= 0) { err = "Invalid image"; return false; }
    max_tokens = std::max(16, std::min(max_tokens, 160));

    llama_memory_clear(llama_get_memory(d.ctx), true);
    common_sampler_reset(d.sampler);
    d.gen.reset_all();

    const std::string marker = mtmd_default_marker();
    std::string content = marker + "\n" + prompt;

    std::string formatted;
    try {
        common_chat_msg msg;
        msg.role = "user";
        msg.content = content;
        formatted = common_chat_format_single(d.tmpls.get(), {}, msg, true, true);
    } catch (const std::exception& e) {
        VLOG(ANDROID_LOG_ERROR, "vision template failed: %s", e.what());
        formatted.clear();
    }
    if (formatted.find(marker) == std::string::npos) {
        // Fallback: minimal SmolVLM-style turn that always preserves the media marker.
        formatted = "User:" + content + "<end_of_utterance>\nAssistant:";
    }

    // Split formatted prompt around the media marker.
    std::vector<std::string> segments;
    size_t start = 0;
    while (true) {
        const size_t pos = formatted.find(marker, start);
        if (pos == std::string::npos) {
            segments.push_back(formatted.substr(start));
            break;
        }
        segments.push_back(formatted.substr(start, pos - start));
        start = pos + marker.size();
    }
    if (segments.size() != 2) {
        err = "Vision prompt marker mismatch";
        return false;
    }

    mtmd_bitmap* bitmap = mtmd_bitmap_init(static_cast<uint32_t>(width), static_cast<uint32_t>(height), rgb);
    if (!bitmap) { err = "Could not create image bitmap"; return false; }

    mtmd_input_chunks* chunks = mtmd_input_chunks_init();
    if (!chunks) { mtmd_bitmap_free(bitmap); err = "Could not allocate input chunks"; return false; }

    std::vector<mtmd_input_text> texts(2);
    texts[0] = {segments[0].data(), segments[0].size(), false, true};
    texts[1] = {segments[1].data(), segments[1].size(), false, true};
    mtmd_input_part parts[3];
    parts[0] = {&texts[0], nullptr};
    parts[1] = {nullptr, bitmap};
    parts[2] = {&texts[1], nullptr};
    const mtmd_input_part* part_ptrs[3] = {&parts[0], &parts[1], &parts[2]};

    int32_t rc = mtmd_tokenize_from_parts(d.vision, chunks, part_ptrs, 3, true);
    mtmd_bitmap_free(bitmap);
    if (rc != 0) {
        mtmd_input_chunks_free(chunks);
        err = "Could not prepare image tokens";
        return false;
    }

    llama_pos new_n_past = 0;
    rc = mtmd_helper_eval_chunks(d.vision, d.ctx, chunks, 0, 0, d.n_batch, true, &new_n_past);
    mtmd_input_chunks_free(chunks);
    if (rc != 0) {
        err = "Could not evaluate image";
        return false;
    }

    reset_gen_state(d.gen, new_n_past, max_tokens);
    common_sampler_reset(d.sampler);
    err.clear();
    return true;
}

std::string VisionEngine::next_token(bool& finished) {
    Impl& d = *impl_;
    if (!d.ctx || !d.sampler) { finished = true; return ""; }
    std::string out = gen_next(d.ctx, d.model, d.sampler, *d.batch, d.gen);
    finished = d.gen.finished;
    if (d.gen.finished && !d.gen.finalized) d.gen.finalized = true;
    return out;
}

void VisionEngine::cancel() {
    if (impl_) impl_->gen.cancelled.store(true);
}

// ---------------------------------------------------------------------------
// Backend lifecycle
// ---------------------------------------------------------------------------

void backend_init(bool verbose) {
    g_verbose.store(verbose);
    llama_log_set(log_callback, nullptr);
    mtmd_log_set(log_callback, nullptr);
    llama_backend_init();
}

void backend_free() {
    llama_backend_free();
}

const char* system_info() {
    return llama_print_system_info();
}

} // namespace visage
