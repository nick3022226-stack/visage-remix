#!/usr/bin/env bash
# Downloads the compact, fully local GGUF models bundled inside the Visage APK.
# Both models are Apache-2.0 licensed (Qwen2.5-0.5B-Instruct, SmolVLM-500M-Instruct).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/app/src/main/assets/models"
mkdir -p "$DEST"

sha_ok() {
    local file="$1" expected="$2"
    if command -v sha256sum >/dev/null 2>&1; then
        echo "$expected  $file" | sha256sum -c - >/dev/null 2>&1
    else
        echo "$expected  $file" | shasum -a 256 -c - >/dev/null 2>&1
    fi
}

fetch() {
    local name="$1" url="$2" sha="$3"
    local out="$DEST/$name"
    if [ -f "$out" ] && sha_ok "$out" "$sha"; then
        echo "OK (cached) $name"
        return 0
    fi
    echo "Downloading $name ..."
    curl -L --fail --retry 3 --retry-delay 2 -o "$out.part" "$url"
    mv "$out.part" "$out"
    if ! sha_ok "$out" "$sha"; then
        echo "Checksum mismatch for $name" >&2
        rm -f "$out"
        exit 1
    fi
    echo "OK $name"
}

# Text chat brain: Qwen2.5-0.5B-Instruct (Q4_K_M, ~469 MB)
fetch "qwen2.5-0.5b-instruct-q4_k_m.gguf" \
    "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf" \
    "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"

# Vision-language brain: SmolVLM-500M-Instruct (Q4_K_M, ~276 MB)
fetch "SmolVLM-500M-Instruct-q4_k_m.gguf" \
    "https://huggingface.co/Mungert/SmolVLM-500M-Instruct-GGUF/resolve/main/SmolVLM-500M-Instruct-q4_k_m.gguf" \
    "2f4cb6aed9539c3e5ea438e0c0e40f5e51861e4cc0208c4c3c7df6351ce395d8"

# Vision projector (mmproj) for SmolVLM (Q8_0, ~104 MB)
fetch "mmproj-SmolVLM-500M-Instruct-Q8_0.gguf" \
    "https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/main/mmproj-SmolVLM-500M-Instruct-Q8_0.gguf" \
    "d1eb8b6b23979205fdf63703ed10f788131a3f812c7b1f72e0119d5d81295150"

echo "All models are ready in $DEST"
