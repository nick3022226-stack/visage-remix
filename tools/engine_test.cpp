// Host validation harness for the Visage native inference core.
// Usage:
//   engine_test text <model.gguf> "<system>" "<user>" [max_tokens]
//   engine_test vision <model.gguf> <mmproj.gguf> <image.rgb> <w> <h> "<prompt>" [max_tokens]
#include "../app/src/main/cpp/engine_core.h"

#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

static std::vector<unsigned char> read_file(const std::string& path) {
    std::ifstream f(path, std::ios::binary);
    return std::vector<unsigned char>((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
}

int main(int argc, char** argv) {
    if (argc < 2) {
        std::fprintf(stderr, "usage: engine_test text|vision ...\n");
        return 2;
    }
    const std::string mode = argv[1];
    visage::backend_init(std::getenv("VISAGE_VERBOSE") != nullptr);
    std::string err;

    if (mode == "text") {
        if (argc < 5) return 2;
        const std::string model = argv[2];
        const std::string system = argv[3];
        const std::string user = argv[4];
        const int max_tokens = argc > 5 ? std::atoi(argv[5]) : 160;
        visage::TextEngine engine;
        if (!engine.load(model, 4096, 4, err)) {
            std::fprintf(stderr, "load failed: %s\n", err.c_str());
            return 1;
        }
        if (!engine.reset(system, err)) {
            std::fprintf(stderr, "reset failed: %s\n", err.c_str());
            return 1;
        }
        if (!engine.start_user(user, max_tokens, err)) {
            std::fprintf(stderr, "start failed: %s\n", err.c_str());
            return 1;
        }
        for (;;) {
            bool finished = false;
            std::string piece = engine.next_token(finished);
            if (!piece.empty()) {
                std::fputs(piece.c_str(), stdout);
                std::fflush(stdout);
            }
            if (finished) break;
        }
        std::fputs("\n", stdout);
        return 0;
    }

    if (mode == "vision") {
        if (argc < 8) return 2;
        const std::string model = argv[2];
        const std::string mmproj = argv[3];
        const std::string rgb_path = argv[4];
        const int w = std::atoi(argv[5]);
        const int h = std::atoi(argv[6]);
        const std::string prompt = argv[7];
        const int max_tokens = argc > 8 ? std::atoi(argv[8]) : 96;
        auto rgb = read_file(rgb_path);
        if (rgb.size() != static_cast<size_t>(w) * static_cast<size_t>(h) * 3) {
            std::fprintf(stderr, "bad rgb size %zu for %dx%d\n", rgb.size(), w, h);
            return 2;
        }
        visage::VisionEngine engine;
        if (!engine.load(model, mmproj, 4096, 4, err)) {
            std::fprintf(stderr, "load failed: %s\n", err.c_str());
            return 1;
        }
        if (!engine.start(rgb.data(), w, h, prompt, max_tokens, err)) {
            std::fprintf(stderr, "start failed: %s\n", err.c_str());
            return 1;
        }
        for (;;) {
            bool finished = false;
            std::string piece = engine.next_token(finished);
            if (!piece.empty()) {
                std::fputs(piece.c_str(), stdout);
                std::fflush(stdout);
            }
            if (finished) break;
        }
        std::fputs("\n", stdout);
        return 0;
    }

    std::fprintf(stderr, "unknown mode\n");
    return 2;
}
