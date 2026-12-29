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

- **Latest published release (APK):** [Visage v3.6.0 — Releases](https://github.com/nick3022226-stack/visage-remix/releases/tag/v3.6.0)
- **Current source on `main`:** Adds a robotic dizzy wobble/chirp and spoken reaction to phone shakes. This source update is not included in the published APK yet.
- Direct asset: [`Visage-v3.6.0-arm64-v8a.apk`](https://github.com/nick3022226-stack/visage-remix/releases/download/v3.6.0/Visage-v3.6.0-arm64-v8a.apk)

| | |
|---|---|
| Package | `com.nixpix.visage` |
| Orientation | Landscape (forced when the app opens) |
| Local source version | 3.6.0 (versionCode 23; release APK available below) |
| Requirements | Android 9+ (API 28), **arm64-v8a** device; 2 GB free for the bundled app, about 1.1 GB to add Qwen TTS |
| Latest public APK | v3.6.0; 905 MiB (948,468,829 bytes), including the bundled chat and vision models |
| Latest public SHA-256 | `c31d7c0608b47d4d98049fc2241d3be2fed68d37acd1052a698ccfd8739e1d2f` ([checksum file](https://github.com/nick3022226-stack/visage-remix/releases/download/v3.6.0/Visage-v3.6.0-arm64-v8a.apk.sha256)); optional Qwen TTS weights download separately |

Install notes:

1. Download the APK on your phone and tap it. Android will ask you to allow installing
   from your browser or file manager; allow it for that app only.
2. The first launch copies the bundled chat and vision models into private storage
   (about 850 MiB), showing a progress bar. After that, launches are quick.
3. In Settings → Local models, download the verified Qwen3-TTS model pair (~1.1 GB).
   Visage's reference voice sample is selected by default; cloning turns on automatically
   when the model download finishes. Optionally replace it with your own clear 2–30 second
   WAV sample and its exact transcript. Audio stays in private app storage. Use **Test
   voice**; Android TTS remains the fallback.
4. Android 9+ is required. This APK is built for 64-bit ARM phones only (almost all
   phones from the last several years). It will not install on x86 emulators.
5. The release APK is signed with a standard debug key (fine for direct installation).
   Future builds may need an uninstall/reinstall if the signing key changes.

> **Note:** The current release targets Visage 3.6.0 with the `com.nixpix.visage` package.
> It installs alongside the older `com.app.visagecompanion` app and does not share its data.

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
- **Speaking:** mouth opening follows live Qwen playback PCM or Android TTS synthesis
  audio when the engine exposes it; other engines retain a syllable-style fallback.
  Gaze settles and little accent marks pulse near the mouth.
- **Sleep and wake:** a soft crossfade closes Visage's eyes, adds a gentle breathing float,
  tiny crescent moon, twinkling stars and bobbing “Z” marks; waking opens the eyes into a
  warm sparkle ripple. A very quiet synthesized breathing loop can be disabled with sound effects.
- **Vision:** corner brackets frame the face, a scan line sweeps across the eyes, eyes
  track the scan, and a soft ping sounds while the on-device vision model looks at your
  picture.
- **Mic-to-camera handoff:** after a spoken visual question, animated focus brackets draw
  inward around Visage's face as a cyan camera lens opens and flashes softly. The camera
  opens after this brief transition; the spoken question stays attached to the captured
  photo for the on-device vision reply.
- **Forecast:** sunny/cloudy glow accents and a weather chime when the forecast opens.
- **Launching an app:** happy squint, upward gaze, speed streaks and a whoosh before
  the target app opens.
- **Language warning:** inappropriate words are masked before display, history storage,
  model routing, or speech. A short digital censor beep starts with the exact
  “LANGUAGE DETECTED!” caption, red-orange eyes, a floating `!`, brief shake, and soft
  warning flashes; the face smoothly returns to its normal expression.
- **Touch reactions:** see below.
- **Phone shake:** a deliberate back-and-forth shake (multiple acceleration pulses) brings
  on brief spiral eyes, a wobbling face, a synthesized robotic wobble/chirp when sound
  effects are enabled, and a spoken dizzy caption when TTS is enabled. Single jolts and
  repeated sensor noise are ignored, and a cooldown prevents accidental retriggers.
- **Face colors:** choose Blue, Mint, Purple, Pink, or Gold in Settings. The preference
  persists across launches; the censor warning still temporarily overrides the eyes with
  its red-orange alert colors.

### Touch sensors

| Gesture | Where | Reaction |
|---|---|---|
| **Tap** | Head/forehead above the eyes | Tickles: happy closed eyes, a wiggling mouth, mint sparkles, giggly bouncing sounds, and a playful line spoken aloud when TTS is enabled. |
| **Tap** | Anywhere else on the face | Smack/hit: `> <` eyes, a starburst impact at the tap point, eye tremble, a cartoon "bonk" synth, and a grumpy caption spoken aloud when TTS is enabled. He recovers after about two seconds. |
| **Tap** | Mouth, after Visage clearly recognizes food in the latest photo | One pretend bite: a short chewing animation, a happy purr, and a playful spoken thank-you; this food candidate can be fed once. |
| **Hold cheek** | Press and hold either cheek for about half a second | Petting: happy curved eyes, blush, floating hearts, a low fluttering robotic purr, and an affectionate line spoken aloud when TTS is enabled. |
| **Hold head** | Press and hold the forehead above the eyes, without moving, for about half a second | Petting: happy eyes, floating hearts and sparkles, the bundled robotic purr clip, and an affectionate line spoken aloud when TTS is enabled. |
| **Swipe cheek** | Beside the mouth, mostly horizontal | Embarrassed but loved it: blush ovals with little lines, eyes glance away shyly, floating hearts, a warm wobble sound, and a bashful line spoken aloud when TTS is enabled. |
| **Swipe head** | Above the eyes | Tickled: closed happy eyes, wiggling mouth, mint sparkles, a giggly bouncing sound, and a playful line spoken aloud when TTS is enabled. |
| **Shake phone** | Hold the phone and give it a brisk back-and-forth shake | Dizzy spiral eyes and a brief wobble, then a smooth return to normal. |

Taps, holds, and swipes interrupt any reply or listening session immediately, so he always feels
responsive. Spoken touch reactions use the selected Visage TTS voice and respect the Spoken replies setting.

### Local AI chat

- **Qwen2.5-0.5B-Instruct (Q4_K_M)** runs fully on-device in a native `llama.cpp`
  engine, with a system prompt that keeps Visage's voice short, friendly, and
  spoken-friendly.
- Replies are generated token by token on-device; while Visage thinks you get a dedicated
  thinking animation and sound, followed by the eureka moment and the finished reply.
- Replies are sanitized (chat-template tokens, markdown, role prefixes, runaway repeats,
  and length limits) so you never see raw model artifacts.
- A local word filter masks matched terms in typed and voice input, interim transcripts,
  vision answers, chat replies, and TTS output; the detected word is never echoed back.
- Generation has retries, a timeout-friendly design, and a friendly fallback line, so a
  failed generation never leaves you with an error dialog.
- Chat history lives only in the app's private storage.

### On-device vision

- Tap the microphone and ask Visage to look at something. After you finish speaking, the
  camera opens for a real photo capture; Visage sends that image and your spoken question
  to **SmolVLM-500M-Instruct** plus its vision projector, running locally through
  `llama.cpp`'s `mtmd` library. The old gallery/camera dock buttons are removed.
- Images are resized to a 512 px maximum side before inference to keep it fast.
- If food is clearly recognized, Visage says it wants a bite and comments on visible appetizing details; tapping its mouth gives it one pretend bite. Uncertain food is not offered as a feeding target, and other mouth taps retain their usual face-tap behavior.
- Because the vision model is tiny (500M parameters), treat it as a quick "what's in
  this picture?" companion: it recognizes common objects, animals, scenes, colors, and
  layouts, but it is not a detailed OCR or specialist model.

### Voice without typing

- Tap the coral microphone button and speak; pause to finish recognition or tap again
  to stop. Partial transcripts appear live above the face; visual questions open the
  camera after speech finishes.
- Say **“Hey Visage”** while the app is open to hear “I'm here, [name]” and enter a
  normal listening session. Passive wake recognition restarts after recognition pauses,
  stops when Visage goes to the background, and pauses while an overlay is open. A mint
  status indicator shows when wake detection is active.
- The saved name defaults to Nick and stays in the app's private preferences on this
  phone. Change it in Settings or say “my name is …” / “call me …”; ask “what's my name?”
  to hear the saved value. The name is used in the wake greeting and is not uploaded.
- A visual question starts the mic-to-camera handoff animation, then opens the camera.
  Visage pairs the recognized question with the photo and sends both to its on-device
  vision model. If you cancel the camera or no photo is captured, Visage answers the
  spoken question with its local chat model instead.
- Direct voice commands are handled before visual-question routing. Commands such as
  **“Open YouTube”**, weather, memory, and schedule requests keep their normal behavior
  and do not launch the camera.
- On Android 12+ Visage asks for an **on-device** recognition engine first and prefers
  offline results; on older versions it uses the phone's default recognizer. Wake-word
  recognition uses the same Android service and prefers offline operation, but whether
  speech stays on-device depends on the recognizer installed on the phone. Visage never
  stores microphone recordings.
- **Hands-free mode** (Settings) automatically re-opens the mic after Visage finishes
  speaking, so you can have a spoken back-and-forth. Say "stop" or "good night" to end
  it.
- **Wake word** (Settings) uses the microphone only while Visage is foregrounded and the
  switch is enabled. Android microphone permission is required; disabling the switch stops
  passive recognition.
- Say **“go to sleep,” “sleep mode,” “time for bed,” “bedtime,”** or **“good night”** to
  hear Visage's goodnight line and enter sleep mode. If the wake word is enabled and
  available, say **“Hey Visage”** to wake him; tapping the face or microphone also wakes
  him. Sleep state is remembered across app restarts.
- If the phone has no speech recognition service or the microphone permission is denied,
  Visage shows a clear, dismissible message; the gallery and camera shortcuts remain
  available.

### Local schedule

- Open the calendar button beside the forecast chip for **Today**, **Tomorrow**, and
  **Upcoming** event groups. Add events from the touchscreen or ask Visage by voice;
  individual events can be deleted from the dashboard.
- Voice phrases include “Visage, schedule an event,” “Add an event to my schedule,”
  “What’s my schedule today?”, “Show me tomorrow’s schedule,” “What’s next on my
  schedule?”, “Read my upcoming events,” “Remind me about my event,” and “Cancel my
  scheduled event.” These are direct commands and do not open the camera.
- For voice creation Visage asks for a title and date/time, asks follow-up questions if
  the date/time is missing or AM/PM is unclear, then asks before saving. It confirms a
  successful save only after verifying the event was committed. Matching title/date/time
  entries are deduplicated. Today, tomorrow, weekdays, and explicit dates are understood.
- Events and schedule-specific settings are stored in app-private preferences on this
  phone and excluded from Android cloud backup and device transfer. Alarms are rebuilt
  after restart, app update, device-time changes, and timezone changes.
- Settings let you switch reminders on/off and choose 5, 10, 15, 30, or 60 minutes ahead.
  Android 13+ notification permission is needed for visible notifications; Android 12+
  exact-alarm access improves timing. If either is unavailable, Visage explains the
  limitation and uses an inexact alarm fallback where possible. Battery restrictions or
  force-stopping the app can still delay or suppress background delivery.
- The optional morning announcement uses Android system text-to-speech to read that
  day's events at a chosen device-local time. It is separate from foreground chat and
  does not need Visage's local AI model; the phone's TTS engine and background/battery
  policies determine whether spoken audio can be delivered.

### Bedtime sleep

- **Automatic bedtime** is optional and off by default. In Settings, turn it on and choose
  a device-local time (default 22:00). While Visage is open in the foreground and idle, it
  checks every 30 seconds and enters sleep once per local day after the selected time.
- Bedtime is intentionally foreground-only: Android background limits can stop the app's
  polling, and Visage does not claim to trigger sleep while the app is closed or in the
  background. Manual voice sleep commands remain available whenever voice input is active.
- Use the configured **Hey Visage** wake word, tap the face, or tap the microphone to wake.
  Tapping the microphone wakes Visage and immediately starts listening. The face transition
  and quiet breathing sound respect the existing sound-effects setting.

### TTS and robotic sounds

- Android's on-device TextToSpeech engine is the default and fallback. Visage prefers an
  installed offline English voice, and offers a **Droid voice** toggle (lower pitch,
  slightly quicker) for a more synthetic feel.
- **Qwen3-TTS 0.6B Base** generates cloned neural speech locally. Visage includes and
  selects its own short reference WAV by default; you can replace it with your own sample.
  Settings downloads a phone-optimized Q4_0 backbone and matching Q8_0/Q4_K_M codec
  (~1.1 GB total) as separate, resumable, SHA-256-verified files. Cloning enables automatically
  after download and runs offline; Android TTS remains the fallback if the model cannot load.
- The included Visage reference is a 6.7-second WAV with its transcript prefilled. In
  Settings → Voice & sound, replace it with a clear **2–30 second WAV voice sample** if
  desired (5–10 seconds recommended); an exact transcript improves in-context cloning.
  Visage validates and stores the sample and cached speaker profile in private app storage;
  nothing is uploaded. Use only a voice you own or have permission to clone. Android's
  fallback TTS does not use the sample. Qwen3-TTS supports ten languages, and Visage passes
  text without an English-only prefix.
- Most sound effects are synthesized procedurally in Kotlin at 22 kHz. The cheek/head
  petting purr uses the bundled robotic purr clip supplied for Visage. Other effects include
  chirps and warbles for taps, listening start/stop, a looping thinking motif, the eureka
  arpeggio, the hit bonk, the embarrassed wobble, the tickle giggle, app-launch whoosh,
  vision ping, weather chime, quiet sleep-breathing loop, errors, boot, and message-sent blips.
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
- Forecast lookups and the optional first-time Qwen3-TTS model download need the
  internet. Chat, vision, speech recognition, and speech synthesis work offline once
  their local models or offline phone engines are available.

### "Open [app]"

Say commands like these into the microphone:

- "open YouTube"
- "open the camera app"
- "launch Spotify"
- "hey Visage, please open Chrome"
- "open Maps"

Visage matches the name against every launchable app installed on your phone, using a
large built-in alias table (yt, browser, maps, gmail, music, photos, settings, WhatsApp,
Instagram, Telegram, Uber, etc.) plus exact, prefix, substring, and package-name
matching. **“Open YouTube”** and **“Open [app name]”** are direct app-launch commands:
Visage plays the launch animation and opens the installed app without starting the
camera. If it can't find a match, it tells you which app it couldn't find instead of
failing silently.

### Also built in

Small talk, jokes (12 hand-written ones), the time and date, "who are you?", "how are
you?", "thank you", "stop / sleep / bedtime", and a Settings sheet for voice, sound effects,
hands-free mode, wake word, saved name, Fahrenheit/Celsius, forecast city, clearing the
chat, and viewing local model details. Works in portrait and landscape — rotate the phone
to get the wide screenshot-style face.

## How local is it?

| Capability | Where it runs | Network needed? |
|---|---|---|
| Text chat | On-device — Qwen2.5-0.5B-Instruct via native llama.cpp | No |
| Vision | On-device — SmolVLM-500M-Instruct + mmproj via llama.cpp/mtmd | No |
| Speech recognition | Phone's on-device recognizer when available | Usually no; depends on your phone's engine |
| Wake-word detection | Foreground Android speech recognition; offline/on-device preferred | Depends on the phone's recognizer |
| Text-to-speech | Android TTS or optional local Qwen3-TTS Base voice cloning | Qwen needs internet only for its first download |
| Sound effects | Synthesized on-device | No |
| App launching | Android intents on-device | No |
| Forecast | Open-Meteo + IP geolocation | **Yes** |

Privacy: no analytics, no ads, no accounts, no chat uploads. Network access is used for
Open-Meteo forecast/geocoding requests, approximate-location lookups (`ipwho.is`, with
`ipapi.co` as fallback), and the optional one-time Qwen3-TTS download. Chat
history, settings, and downloaded models stay in private app storage; model files are
excluded from Android cloud backup.

## Bundled and optional local models

| Purpose | Model | Quant | Size | License |
|---|---|---|---|---|
| Text chat | [Qwen2.5-0.5B-Instruct](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF) | Q4_K_M | ~469 MB | Apache-2.0 |
| Vision | [SmolVLM-500M-Instruct](https://huggingface.co/HuggingFaceTB/SmolVLM-500M-Instruct) | Q4_K_M | ~276 MB | Apache-2.0 |
| Vision projector | [mmproj SmolVLM-500M-Instruct](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF) | Q8_0 | ~104 MB | Apache-2.0 |
| Optional TTS | [Qwen3-TTS 0.6B Base](https://huggingface.co/Qwen/Qwen3-TTS-12Hz-0.6B-Base), [codec.cpp GGUF pair](https://huggingface.co/BricksDisplay/Qwen3-TTS-12Hz-0.6B-GGUF) | Q4_0 + Q8_0/Q4_K_M | ~1.0 GiB | Apache-2.0 |

The bundled chat and vision models are small enough to run on a phone CPU without a GPU
or NPU. They give short answers and broad image descriptions. Qwen3-TTS is optional and
downloads separately. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
and the `licenses/` folder for full attributions.

## Architecture

```
app/src/main/java/com/nixpix/visage/
  MainActivity.kt        Edge-to-edge activity, permissions, gallery + camera launchers
  model/Models.kt        UI state, modes, expressions (including sleep and camera handoff), settings
  vm/VisageViewModel.kt  The brain: boot, intent routing, generation, TTS, listening, touch
  engine/                JNI bridge + LocalEngine (model asset copy/load/unload/prompts)
  ui/                    Compose UI: FaceCanvas (all animation), ChatPanel, ForecastPanel,
                         SettingsPanel, BootScreen, VisageScreen, Theme, Components
  voice/                 SpeechEngine (TTS) and VoiceRecognizer (SpeechRecognizer)
                         QwenTtsModelStore (optional verified Qwen GGUF pair downloads)
  audio/RobotSounds.kt   Procedural PCM synthesizer for all robotic sound effects
  weather/               Open-Meteo forecast/geocoding, IP location, cache, reply builder
  apps/                  AppMatcher (pure alias/name matching) and AppLauncher
  util/                  CommandParser, WakeWordMatcher, saved-name parser, ImageUtils
app/src/main/cpp/
  engine_core.{h,cpp}    llama.cpp + mtmd engine with chat history, cancellation, retries
  jni_bridge.cpp         JNI entry points for NativeEngine.kt
  chatterbox_bridge.cpp  JNI adapter for the isolated codec.cpp TTS runner
  CMakeLists.txt         Builds libvisage_llm.so and isolated neural TTS libraries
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

The repository intentionally does not contain llama.cpp, codec.cpp, or GGUF weights.
Setup scripts fetch pinned runtimes, and the model scripts verify bundled weights.

Prerequisites:

- JDK 17 or newer (JDK 17 is used in CI)
- Android SDK with platform 35, build-tools 35.0.0, NDK 27.2.12479018, CMake 3.31.6
- `git`, `curl`, Python 3, Ninja (bundled with the SDK's CMake)
- About 15 GB of free disk space for the build

```bash
git clone https://github.com/nick3022226-stack/visage-remix.git
cd visage-remix
bash scripts/setup_llama.sh     # clones llama.cpp at the pinned commit into third_party/
bash scripts/setup_codec.sh     # clones codec.cpp and its pinned submodules
bash scripts/fetch_models.sh    # downloads + SHA-256 checks the 3 GGUF files (~850 MiB)
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. Its release size
and SHA-256 are included with the GitHub release asset.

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
- **Internet use.** Forecast lookups and the optional first-time Qwen3-TTS download use
  the network. Local chat, vision, and Qwen synthesis run offline.
- **Speech engines vary.** Voice input and TTS use whatever engines are installed on the
  phone. Some phones lack an offline recognizer or a good offline TTS voice; Visage
  detects this and falls back to typing or shows a clear message.
- **Storage and RAM.** Chat and vision models are bundled. Qwen3-TTS is an optional
  ~1.1 GB download; synthesis can still be demanding for lower-memory devices. Speech
  falls back to Android TTS if Qwen cannot load.
- **arm64-v8a only.** 32-bit and x86 devices are not supported.
- **Debug signing.** The v2.1.0 release APK is signed with a debug key for easy
  sideloading; a future release may require reinstalling if a dedicated release key is
  introduced.
- **First launch copies models.** Expect a one-time copy of ~850 MiB (usually 10–40 s
  depending on storage speed) with a progress bar.

## License

Visage's source code is released under the [MIT License](LICENSE). Bundled models,
llama.cpp, codec.cpp, and Qwen3-TTS keep their own licenses — see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and `licenses/`.
