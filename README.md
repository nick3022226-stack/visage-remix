# Visage — Remastered Local AI Companion

Visage is an Android companion that lives entirely on your phone: a pure-black face with
two glowing blue eyes, a blue D-shaped bowl mouth, and a small coral microphone button.
It chats, looks at pictures, listens to your voice, talks back with a slightly robotic
voice and synth sound effects, tells you the forecast, opens apps for you, and reacts to
your touch with hand-drawn-feeling 60 fps animations.

**No cloud AI. No accounts. No API keys. No telemetry.** The language model and the
vision model are bundled inside the APK and run on-device through
[llama.cpp](https://github.com/ggml-org/llama.cpp).

![Illustrative render of Visage's landscape face](docs/visage-preview.png)

*Illustrative render of the landscape face based on the original design — the real app
adds glassy controls, a chat dock, and all the animations described below.*

## Download

- **Latest release (APK):** [Visage v2.0.0 — Releases](https://github.com/nick3022226-stack/visage-remix/releases/latest)
- Direct asset: [`Visage-v2.0.0-arm64-v8a.apk`](https://github.com/nick3022226-stack/visage-remix/releases/download/v2.0.0/Visage-v2.0.0-arm64-v8a.apk)

| | |
|---|---|
| Package | `com.nixpix.visage` |
| Version | 2.0.0 (versionCode 2) |
| Requirements | Android 9+ (API 28), **arm64-v8a** device, ~2 GB free storage |
| APK size | 940.5 MB (897 MiB) — includes both AI models |
| SHA-256 | `53c2bb07665762c227f17787e4e0042f73c4a63abae04f5b5a212471fdd6d7e0` |

Install notes:

1. Download the APK on your phone and tap it. Android will ask you to allow installing
   from your browser or file manager; allow it for that app only.
2. The first launch copies the bundled models into private app storage (about 850 MiB),
   showing a progress bar. After that, launches are quick.
3. Android 9+ is required. This APK is built for 64-bit ARM phones only (almost all
   phones from the last several years). It will not install on x86 emulators.
4. The release APK is signed with a standard debug key (fine for direct installation).
   Future builds may need an uninstall/reinstall if the signing key changes.

> **Note:** This is the remastered Visage 2.0, with a new package name. It installs
> alongside the older `com.app.visagecompanion` app and does not share its data.

## What it does

### A face that feels alive (60 fps, single state machine)

Every visual is drawn on one Compose `Canvas` and animated by one physics-style state
machine, so expressions crossfade smoothly instead of snapping.

- **Idle:** gentle breathing glow, periodic blinks (2.2–5.2 s apart, occasional double
  blinks), subtle gaze glances toward random points, soft mouth drift.
- **Listening:** eyes widen, sonar rings ripple outward from the eyes and mouth, mouth
  opens slightly, gaze locks on you.
- **Thinking:** eyes look up and to the right, pupils narrow, an elliptical orbit with
  three orbiting dots spins below the face, mouth becomes a small thoughtful bowl, and
  a low robotic thinking loop plays.
- **After thinking ("eureka"):** bright halo ring, golden rays, star and sparkle bursts,
  eye glints, a happy wide mouth, and a rising eureka chirp — before every reply.
- **Speaking:** mouth amplitude follows a lively speech envelope, gaze settles, little
  accent marks pulse near the mouth; voice and TTS stay in sync.
- **Vision:** corner brackets frame the face, a scan line sweeps across the eyes, eyes
  track the scan, and a soft ping sounds while the on-device vision model looks at your
  picture.
- **Forecast:** sunny/cloudy glow accents and a weather chime when the forecast opens.
- **Launching an app:** happy squint, upward gaze, speed streaks and a whoosh before
  the target app opens.
- **Touch reactions:** see below.

### Touch sensors

| Gesture | Where | Reaction |
|---|---|---|
| **Tap** | Anywhere on the face | Smack/hit: `> <` eyes, a starburst impact at the tap point, eye tremble, a cartoon "bonk" synth, and a grumpy little caption. He recovers after about two seconds. |
| **Swipe cheek** | Beside the mouth, mostly horizontal | Embarrassed but loved it: blush ovals with little lines, eyes glance away shyly, a stream of floating hearts, a warm wobble sound, and a bashful caption. |
| **Swipe head** | Above the eyes | Tickled: closed happy eyes, wiggling mouth, continuous mint sparkles and a giggly bouncing sound while it lasts. |

Taps and swipes interrupt any reply or listening session immediately, so he always feels
responsive.

### Local AI chat

- **Qwen2.5-0.5B-Instruct (Q4_K_M)** runs fully on-device in a native `llama.cpp`
  engine, with a system prompt that keeps Visage's voice short, friendly, and
  spoken-friendly.
- Replies are generated token by token on-device; while Visage thinks you get a dedicated
  thinking animation and sound, followed by the eureka moment and the finished reply.
- Replies are sanitized (chat-template tokens, markdown, role prefixes, runaway repeats,
  and length limits) so you never see raw model artifacts.
- Generation has retries, a timeout-friendly design, and a friendly fallback line, so a
  failed generation never leaves you with an error dialog.
- Chat history lives only in the app's private storage.

### On-device vision

- Tap the gallery or camera icon in the bottom dock, pick or take a photo, and Visage
  describes it using **SmolVLM-500M-Instruct** plus its vision projector, both running
  on-device through `llama.cpp`'s `mtmd` library.
- Images are resized to a 512 px maximum side before inference to keep it fast.
- Because the vision model is tiny (500M parameters), treat it as a quick "what's in
  this picture?" companion: it recognizes common objects, animals, scenes, colors, and
  layouts, but it is not a detailed OCR or specialist model.

### Voice without typing

- Hold nothing, press nothing twice: tap the coral microphone button, speak, and tap
  again to stop (or just pause — it finishes on its own). Partial transcripts appear
  live above the dock.
- On Android 12+ Visage asks for an **on-device** recognition engine first and prefers
  offline results; on older versions it uses the phone's default recognizer.
- **Hands-free mode** (Settings) automatically re-opens the mic after Visage finishes
  speaking, so you can have a spoken back-and-forth. Say "stop" or "good night" to end
  it.
- If the phone has no speech recognition service or the microphone permission is denied,
  Visage shows a clear, dismissible message and keeps working as a text companion.

### TTS and robotic sounds

- Android's on-device TextToSpeech engine speaks every reply. Visage prefers an
  installed offline English voice, and offers a **Droid voice** toggle (lower pitch,
  slightly quicker) for a more synthetic feel.
- All sound effects are synthesized procedurally in Kotlin at 22 kHz — no audio files
  are bundled. There are chirps and warbles for taps, listening start/stop, a looping
  thinking motif, the eureka arpeggio, the hit bonk, the embarrassed wobble, the tickle
  giggle, the app-launch whoosh, the vision ping, the weather chime, errors, boot, and
  message-sent blips.
- Effects have their own volume toggle; TTS and effects both stop instantly when you
  interrupt.

### Forecast

- Ask "what's the weather?", "will it rain tomorrow?", "forecast in Tokyo", or tap the
  weather chip in the top-right.
- The forecast sheet shows current conditions, feels-like, high/low, humidity, wind,
  precipitation chance, sunrise/sunset, a 12-hour strip, and a 7-day list with
  temperature range bars.
- Data comes from the free, keyless [Open-Meteo](https://open-meteo.com/) API. Your
  approximate location is resolved from your IP address (no GPS or location permission);
  you can also set a city in Settings. Forecasts are cached for offline viewing.
- Weather replies are generated deterministically from the forecast data — no
  hallucinated temperatures.
- **This is the one feature that needs the internet.** Chat, vision, voice, TTS, and
  app-opening all work in airplane mode. Without a network, Visage says the forecast
  isn't available yet instead of showing an error.

### "Open [app]"

Say or type things like:

- "open YouTube"
- "open the camera app"
- "launch Spotify"
- "hey Visage, please open Chrome"
- "open Maps"

Visage matches the name against every launchable app installed on your phone, using a
large built-in alias table (yt, browser, maps, gmail, music, photos, settings, WhatsApp,
Instagram, Telegram, Uber, etc.) plus exact, prefix, substring, and package-name
matching. It plays the launch animation and opens the app. If it can't find a match, it
tells you which apps it couldn't find instead of failing silently.

### Also built in

Small talk, jokes (12 hand-written ones), the time and date, "who are you?", "how are
you?", "thank you", "stop / sleep", and a Settings sheet for voice, sound effects,
hands-free mode, Fahrenheit/Celsius, forecast city, clearing the chat, and viewing local
model details. Works in portrait and landscape — rotate the phone to get the wide
screenshot-style face.

## How local is it?

| Capability | Where it runs | Network needed? |
|---|---|---|
| Text chat | On-device — Qwen2.5-0.5B-Instruct via native llama.cpp | No |
| Vision | On-device — SmolVLM-500M-Instruct + mmproj via llama.cpp/mtmd | No |
| Speech recognition | Phone's on-device recognizer when available | Usually no; depends on your phone's engine |
| Text-to-speech | Phone's TTS engine, offline voice preferred | Usually no; depends on your phone's engine |
| Sound effects | Synthesized on-device | No |
| App launching | Android intents on-device | No |
| Forecast | Open-Meteo + IP geolocation | **Yes** |

Privacy: no analytics, no ads, no accounts, no chat uploads. Network access is used only
for Open-Meteo forecast/geocoding requests and approximate-location lookups
(`ipwho.is`, with `ipapi.co` as fallback). Chat history and settings are stored in the
app's private storage; model files are excluded from Android cloud backup.

## Models bundled in the APK

| Purpose | Model | Quant | Size | License |
|---|---|---|---|---|
| Text chat | [Qwen2.5-0.5B-Instruct](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF) | Q4_K_M | ~469 MB | Apache-2.0 |
| Vision | [SmolVLM-500M-Instruct](https://huggingface.co/HuggingFaceTB/SmolVLM-500M-Instruct) | Q4_K_M | ~276 MB | Apache-2.0 |
| Vision projector | [mmproj SmolVLM-500M-Instruct](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF) | Q8_0 | ~104 MB | Apache-2.0 |

Why these models? They are small enough to run at interactive speed on a phone CPU
without a GPU or an NPU, while still giving coherent short answers and useful image
descriptions. The tradeoff is honest: a 0.5B model is not ChatGPT — it can be wrong, get
confused by long or complex questions, and has limited world knowledge. The vision model
is deliberately basic. Larger models would make the APK multi-gigabyte and slower than
is pleasant on mid-range phones. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and
the `licenses/` folder for full attributions.

## Architecture

```
app/src/main/java/com/nixpix/visage/
  MainActivity.kt        Edge-to-edge activity, permissions, gallery + camera launchers
  model/Models.kt        UI state, modes, expressions, events, settings, weather models
  vm/VisageViewModel.kt  The brain: boot, intent routing, generation, TTS, listening, touch
  engine/                JNI bridge + LocalEngine (model asset copy/load/unload/prompts)
  ui/                    Compose UI: FaceCanvas (all animation), ChatPanel, ForecastPanel,
                         SettingsPanel, BootScreen, VisageScreen, Theme, Components
  voice/                 SpeechEngine (TTS) and VoiceRecognizer (SpeechRecognizer)
  audio/RobotSounds.kt   Procedural PCM synthesizer for all robotic sound effects
  weather/               Open-Meteo forecast/geocoding, IP location, cache, reply builder
  apps/                  AppMatcher (pure alias/name matching) and AppLauncher
  util/                  CommandParser (intents, open-app parsing, reply cleanup), ImageUtils
app/src/main/cpp/
  engine_core.{h,cpp}    llama.cpp + mtmd engine with chat history, cancellation, retries
  jni_bridge.cpp         JNI entry points for NativeEngine.kt
  CMakeLists.txt         Builds libvisage_llm.so statically linked with llama/mtmd/common
tools/engine_test.cpp    Host-side validation harness for the same engine_core.cpp
```

Design highlights:

- **One frame loop per face.** `FaceAnimator` advances at display refresh rate, updates
  spring-like weights, particles, blink timers, gaze, and speech envelopes, and bumps a
  `mutableLongStateOf` tick read only inside `Canvas` draw — so animation never
  recomposes the UI tree.
- **Native engine safety.** The text and vision engines are guarded by separate mutexes;
  vision lazily loads its model on first use and temporarily swaps out the text model on
  low-RAM devices, reloading it afterwards. Atomic cancel flags let touches and mic taps
  stop generation instantly. Chat overflow triggers an automatic context reset and
  retry instead of an error.
- **No dead-end errors.** Chat generation retries with a fresh start and falls back to a
  friendly line; vision has a friendly fallback; TTS and speech recognition failures
  degrade gracefully to text; forecast failures explain themselves and offer retry.
- **16 KB page-size ready.** The native library is linked with 16 KB ELF alignment for
  newer Android devices.

## Build from source

The repository intentionally does not contain llama.cpp or the GGUF weights; two scripts
fetch them reproducibly (pinned commit and SHA-256-checked downloads).

Prerequisites:

- JDK 17 or newer (JDK 17 is used in CI)
- Android SDK with platform 35, build-tools 35.0.0, NDK 27.2.12479018, CMake 3.31.6
- `git`, `curl`, Python 3, Ninja (bundled with the SDK's CMake)
- About 15 GB of free disk space for the build

```bash
git clone https://github.com/nick3022226-stack/visage-remix.git
cd visage-remix
bash scripts/setup_llama.sh     # clones llama.cpp at the pinned commit into third_party/
bash scripts/fetch_models.sh    # downloads + SHA-256 checks the 3 GGUF files (~850 MiB)
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk` (about 897 MiB / 940 MB,
since it contains the models uncompressed for fast first-run copying).

Optional host validation of the native engine (the same C++ core used on Android):

```bash
# Build llama.cpp on the host first (see llama.cpp docs), then:
g++ -std=c++17 -O2 \
  -Ithird_party/llama.cpp -Ithird_party/llama.cpp/common -Ithird_party/llama.cpp/include \
  -Ithird_party/llama.cpp/ggml/include -Ithird_party/llama.cpp/ggml/src \
  -Ithird_party/llama.cpp/tools/mtmd -Ithird_party/llama.cpp/tools/mtmd/models \
  app/src/main/cpp/engine_core.cpp tools/engine_test.cpp \
  -Lthird_party/llama.cpp/build/bin -lllama -lmtmd -lllama-common -lpthread -ldl \
  -o engine_test
./engine_test text app/src/main/assets/models/qwen2.5-0.5b-instruct-q4_k_m.gguf "Hello Visage"
```

### Continuous integration

`.github/workflows/android.yml` runs on every push and pull request: it installs JDK 17,
the Android SDK packages, NDK 27.2.12479018, and CMake 3.31.6, fetches llama.cpp and the
models, runs the JVM unit tests, builds the release APK, uploads it as a workflow
artifact, and attaches it to the GitHub Release when a `v*` tag is pushed.

## Known limitations

- **Small models.** Qwen2.5-0.5B gives short, friendly replies but is not a frontier
  assistant; SmolVLM-500M describes images only in broad strokes. Complex reasoning,
  coding help, precise facts, and fine image details are out of scope.
- **Forecast requires internet.** It is the only networked feature; everything else
  runs offline.
- **Speech engines vary.** Voice input and TTS use whatever engines are installed on the
  phone. Some phones lack an offline recognizer or a good offline TTS voice; Visage
  detects this and falls back to typing or shows a clear message.
- **APK size.** ~897 MiB (940 MB) because both models and the vision projector are bundled. The
  upside is that no download is needed on first run and the app is fully local from the
  start.
- **arm64-v8a only.** 32-bit and x86 devices are not supported.
- **Debug signing.** The v2.0.0 release APK is signed with a debug key for easy
  sideloading; a future release may require reinstalling if a dedicated release key is
  introduced.
- **First launch copies models.** Expect a one-time copy of ~850 MiB (usually 10–40 s
  depending on storage speed) with a progress bar.

## License

Visage's source code is released under the [MIT License](LICENSE). Bundled models and
llama.cpp keep their own licenses (Apache-2.0 and MIT respectively) — see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and `licenses/`.
