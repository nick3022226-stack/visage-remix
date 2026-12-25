#!/usr/bin/env bash
# Fetches the pinned codec.cpp revision and its pinned ggml/llama.cpp submodules.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/third_party/codec.cpp"
PIN="c82abc2498bd5931289e6719548310032887c647"

if [ ! -d "$DEST/.git" ]; then
    mkdir -p "$ROOT/third_party"
    git clone --filter=blob:none https://github.com/mybigday/codec.cpp.git "$DEST"
fi

git -C "$DEST" fetch --depth 1 origin "$PIN"
git -C "$DEST" checkout --detach "$PIN"
git -C "$DEST" submodule update --init --depth 1

# Ensure the isolated llama.cpp shared object receives the same 16-KiB page
# alignment required by modern Android devices and by Visage's own libraries.
python3 - "$DEST/cmake/SetupTtsBackbone.cmake" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
s = p.read_text()
old = "CMAKE_C_COMPILER_LAUNCHER CMAKE_CXX_COMPILER_LAUNCHER CMAKE_C_FLAGS CMAKE_CXX_FLAGS"
if old not in s:
    raise SystemExit("Could not patch SetupTtsBackbone.cmake: expected toolchain-flags line was not found")
fields = old
for field in ("CMAKE_SHARED_LINKER_FLAGS", "CMAKE_MAKE_PROGRAM"):
    if field not in s:
        if fields not in s:
            raise SystemExit(f"Could not patch SetupTtsBackbone.cmake before adding {field}")
        s = s.replace(fields, fields + " " + field, 1)
    fields += " " + field
p.write_text(s)
PY

echo "codec.cpp checked out at $PIN with its pinned submodules"
