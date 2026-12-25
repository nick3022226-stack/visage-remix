# Third-Party Notices

Visage's own source code is licensed under the MIT License (see `LICENSE`). The app
bundles or builds against the following third-party components, which remain under
their own licenses.

## llama.cpp

- Project: https://github.com/ggml-org/llama.cpp
- Pinned revision: `830f776cda5508e407b4fe307090337060b7b63e` (tag `b13706`)
- License: MIT — full text in [`licenses/llama.cpp-LICENSE`](licenses/llama.cpp-LICENSE)
- Usage: on-device LLM and multimodal inference, compiled into `libvisage_llm.so`.

## codec.cpp

- Project: https://github.com/mybigday/codec.cpp
- Pinned revision: `c82abc2498bd5931289e6719548310032887c647`
- License: MIT — full text in [`licenses/codec.cpp-LICENSE`](licenses/codec.cpp-LICENSE)
- Usage: optional Chatterbox local TTS runtime, built separately from Visage's llama.cpp
  stack into `libvisage_chatterbox.so`.

## Chatterbox Multilingual TTS GGUF

- Model card and weights: https://huggingface.co/BricksDisplay/Chatterbox-Multilingual-TTS-GGUF
- Backbone: `chatterbox-mtl-f32.gguf`; matching codec: `codec-f32.gguf`.
- License: MIT, as specified by the model card.
- Usage: optional offline neural speech synthesis. The two model files are downloaded
  separately on request and checked against pinned sizes and SHA-256 digests.

## Qwen2.5-0.5B-Instruct (GGUF, Q4_K_M)

- Model: https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF
- Copyright: Alibaba Cloud / Qwen team
- License: Apache License 2.0 — full text in [`licenses/Apache-2.0.txt`](licenses/Apache-2.0.txt)
- Usage: local text chat brain, bundled in the APK as
  `assets/models/qwen2.5-0.5b-instruct-q4_k_m.gguf` (quantized by the Qwen team).

## SmolVLM-500M-Instruct (GGUF, Q4_K_M + mmproj Q8_0)

- Model: https://huggingface.co/HuggingFaceTB/SmolVLM-500M-Instruct
- GGUF conversions: https://huggingface.co/Mungert/SmolVLM-500M-Instruct-GGUF and
  https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF
- Copyright: Hugging Face, Inc.
- License: Apache License 2.0 — full text in [`licenses/Apache-2.0.txt`](licenses/Apache-2.0.txt)
- Usage: local image understanding, bundled in the APK as
  `assets/models/SmolVLM-500M-Instruct-q4_k_m.gguf` and
  `assets/models/mmproj-SmolVLM-500M-Instruct-Q8_0.gguf`.

## AndroidX / Jetpack Compose / Kotlin

- Projects: https://developer.android.com/jetpack/androidx and https://kotlinlang.org
- License: Apache License 2.0 (AndroidX, Kotlin); Kotlin standard library is Apache 2.0.
- Usage: UI, lifecycle, and coroutines runtime libraries linked into the app.

## Weather data and geolocation

- Weather forecasts: [Open-Meteo](https://open-meteo.com/) (free, keyless API).
  Weather data by Open-Meteo.com is licensed under CC BY 4.0; attribution is shown in
  the app's forecast panel.
- City search: [Open-Meteo Geocoding API](https://open-meteo.com/en/docs/geocoding-api).
- Approximate location by IP: [ipwho.is](https://ipwho.is/) with
  [ipapi.co](https://ipapi.co/) as a fallback. No device GPS or location permission is
  requested.

## Android platform services

- Text-to-speech and speech recognition use the engines installed on the user's
  device (for example Google Speech Services or the phone manufacturer's engine).
  Their availability, accuracy, and offline behavior are determined by those engines.
