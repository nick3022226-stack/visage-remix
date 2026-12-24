#!/usr/bin/env bash
# Fetches the pinned llama.cpp revision that Visage's native engine was validated against.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/third_party/llama.cpp"
PIN="830f776cda5508e407b4fe307090337060b7b63e" # llama.cpp b13706

if [ -f "$DEST/CMakeLists.txt" ]; then
    echo "llama.cpp already present at $DEST"
    exit 0
fi

mkdir -p "$ROOT/third_party"
git clone --filter=blob:none https://github.com/ggml-org/llama.cpp.git "$DEST"
git -C "$DEST" checkout --detach "$PIN"
echo "llama.cpp checked out at $PIN"
