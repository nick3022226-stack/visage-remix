// Visage local inference core — runs Qwen2.5-0.5B-Instruct (text chat) and
// SmolVLM-256M-Instruct (vision) entirely on-device with llama.cpp + libmtmd.
#pragma once

#include <memory>
#include <string>

namespace visage {

struct TextEngine {
    TextEngine();
    ~TextEngine();
    TextEngine(const TextEngine&) = delete;
    TextEngine& operator=(const TextEngine&) = delete;

    // Loads the GGUF model and creates a CPU-only llama context. Returns false and fills err on failure.
    bool load(const std::string& model_path, int n_ctx, int n_threads, std::string& err);
    void unload();
    bool loaded() const;

    // Clears the KV cache and primes the conversation with a system prompt.
    bool reset(const std::string& system_prompt, std::string& err);

    // Formats and decodes a user turn. Automatically restarts the conversation if the context is full.
    bool start_user(const std::string& user_prompt, int max_tokens, std::string& err);

    // Returns the next valid UTF-8 piece. Sets finished=true when generation has ended.
    // An empty string with finished=false means a multi-byte character is still being assembled.
    std::string next_token(bool& finished);

    // Safe to call from another thread. Stops generation at the next token boundary.
    void cancel();

    struct Impl;

private:
    std::unique_ptr<Impl> impl_;
};

struct VisionEngine {
    VisionEngine();
    ~VisionEngine();
    VisionEngine(const VisionEngine&) = delete;
    VisionEngine& operator=(const VisionEngine&) = delete;

    // Loads SmolVLM language model + mmproj vision projector. CPU-only.
    bool load(const std::string& model_path, const std::string& mmproj_path, int n_ctx, int n_threads, std::string& err);
    void unload();
    bool loaded() const;

    // Starts a fresh visual question-answering turn. rgb must be w*h*3 RGB bytes.
    bool start(const unsigned char* rgb, int width, int height, const std::string& prompt, int max_tokens, std::string& err);

    std::string next_token(bool& finished);
    void cancel();

    struct Impl;

private:
    std::unique_ptr<Impl> impl_;
};

// Initializes llama/ggml backends and log routing. Call once before loading models.
void backend_init(bool verbose);
void backend_free();
const char* system_info();

} // namespace visage
