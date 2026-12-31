## TinyVani v3.0.0 — first public test build

Offline dictation everywhere, powered by the TinyASR Zipformer RNN-T engine.
Nothing is uploaded; models run entirely on-device.

### Download

- **`tinyvani-full.apk`** (~73 MB) — bundles English/Farsi + English/Russian/Ukrainian packs and Silero VAD. Install and dictate. Best for a first check.
- **`tinyvani-core.apk`** (~1 MB) — engine only. Import your own `*.tzf` packs (e.g. `hi-mr-ur.tzf`, `en.tzf`) plus `silero_vad.onnx` via **Import models**.

Both are **debug-signed test builds** so they install directly (arm64-v8a, Android 8+). They are not Play Store signed releases.

### What's in it

- Floating toolbar over any text field (Accessibility): drag/resize, tap-or-hold mic, profile cycle, paste-last, keyboard switch, snooze
- Voice keyboard (IME) with auto-start option
- Live subtitles for device audio (Android 10+): MediaProjection capture into the streaming engine, draggable caption overlay
- Quick Settings tile dictation → clipboard + history
- Workflow profiles: Raw / Clean punctuation / Hinglish / Meeting notes + custom, with optional BYO-key AI post-processing (Groq/OpenAI/Gemini), offline regex fallback by default
- Crash-tolerant recording buffer with recovery prompt, transcription history
- Send transcript/audio to Telegram; share-in audio/video transcription; system speech-engine service

### Try it

1. Install **full**, grant microphone.
2. Record a note or tap **Live**.
3. Enable **Floating toolbar (Accessibility)** and **Voice keyboard** from the in-app buttons, then dictate into any app (try Telegram).
4. Tap **Live subtitles**, play a video, watch captions.

### Known limits of this test build

- `tinylid.bin` imports but is not wired into the JNI bridge yet.
- No home-screen widget yet; auto language detection depends on the pack.
- Please report what breaks (use Copy log in the app) — crashes enter safe mode rather than boot-looping.
