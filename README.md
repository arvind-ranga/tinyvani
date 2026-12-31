<div align="center">

# TinyVani

**Offline voice dictation for every keyboard — plus live subtitles for anything your phone plays. No account, models on-device, audio never uploaded.**

Fork of [ampl0/tinyasr](https://github.com/ampl0/tinyasr) × the live-subtitles/voice-IME architecture of [notune/android_transcribe_app](https://github.com/notune/android_transcribe_app) × Whisperian-style floating-toolbar workflows, all running on the [dkaraush/tinyasr](https://github.com/dkaraush/tinyasr) Zipformer RNN-T + Silero VAD engine.

![platform](https://img.shields.io/badge/platform-Android%208%2B%20arm64-0E7C7B)
![engine](https://img.shields.io/badge/engine-tinyasr%20Zipformer%20RNN--T-b45)
![license](https://img.shields.io/badge/license-GPL--3.0-blue)
![network](https://img.shields.io/badge/network-none%20by%20default-critical)

</div>

---

> ## ⚠️ Development status: experimental — do not rely on this app
>
> **TinyVani is under active development and is not production-ready. Do
> not rely on it for anything important.** It is a work-in-progress fork /
> proof-of-concept, provided as-is for evaluation only.
>
> - Expect bugs, missing features, rough UI, and breaking changes without notice.
> - Releases are **debug-signed test builds** (CI key): signature changes
>   between builds, so updates may require uninstalling the previous build
>   first (you will lose on-device settings, history and imported models).
> - There is **no warranty and no support**: no guarantee of accuracy,
>   stability, data preservation or security. Back up anything you care about.
> - The local transcription engine and dictation surfaces are still being
>   tested on real devices; behaviour may differ across phones/Android versions.
>
> Use it only if you want to try an unfinished app and report problems.
> For dependable offline dictation today, use the upstream
> [ampl0/tinyasr](https://github.com/ampl0/tinyasr) releases instead.

---

## What's new in TinyVani (vs. upstream tinyasr)

| Feature | How |
|---|---|
| 🎙️ **Floating toolbar** | AccessibilityService bubble over any text field: drag it, resize from the corner, tap **or hold** the mic, cycle profile, paste-last, switch keyboard, snooze 30 min. Live partials in the bubble; finished text inserted at the cursor (`ACTION_SET_TEXT`, then paste/clipboard fallbacks). |
| ⌨️ **Voice keyboard** | A dictation panel instead of a letter keyboard: big mic (tap/hold), profile button, paste-last, keyboard switcher — with an auto-start-recording option. Text lands via `InputConnection`, clipboard if the editor vanished. |
| 💬 **Live subtitles** | MediaProjection playback capture (Android 10+): captions for videos, calls, games — rendered in a draggable, semi-transparent overlay, committed words locked and the changing tail in accent colour. Detects apps that block capture instead of showing endless silence. |
| 🧩 **Workflow profiles** | Pack + language + post-processing per profile: *Raw dictation*, *Clean punctuation & casing*, *Hinglish* (`hi-mr-ur.tzf`), *Meeting notes*, plus your own. Optional AI step uses **your** Groq/OpenAI/Gemini key; offline regex cleanup is the fallback and the default. |
| 🗂️ **Crash-tolerant history** | Recording audio is buffered to disk while you speak; if the app is killed mid-dictation you recover and transcribe it next launch. Every result lands in a keep-N history you can copy/reuse. |
| 🔲 **Quick Settings tile** | Tap anywhere to dictate; the result goes to clipboard + history. |
| ✈️ **Send to Telegram** | One-tap transcript (or recorded audio) straight to Telegram, chooser fallback. Share *in* from Telegram voice notes works too — audio+video intake. |
| 📳 **Haptic feedback** | Short buzz on record start/stop (toggleable). |
| 🩺 **Threading fix** | The system `SpeechRecognizer` service now runs through the same single engine thread as everything else (upstream called native on its own thread). |

Everything from upstream stays: file transcription (full-context pass),
in-app live captions, `.tzf`/`.tzf.gz`/`silero_vad.onnx`/`tinylid.bin` import
with one-tap pack switching, crash safe-mode, big-core pinning, no-account
`core` flavor.

## Privacy model

- **Offline by default.** The only `INTERNET` use is an AI profile you
  explicitly create and key. Delete that permission from the manifest to
  build a strictly-offline variant.
- Audio is transcribed on-device; the recovery buffer lives in the app cache
  and is deleted on success/discard.
- The accessibility service reads only the focused editable node (to insert
  at the cursor) and keeps nothing.

## Build

```bash
# JDK 17+, Android SDK 34, NDK 27, CMake 3.22.1 (see .opencode/skills/android-build/SKILL.md)
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleCoreDebug    # import packs at runtime (~small APK)
./gradlew assembleFullDebug    # bundles packs (run scripts/build-engine.sh once first)
```

Then import a pack: `en.tzf`, `hi-mr-ur.tzf`, … plus `silero_vad.onnx`
(and optionally `tinylid.bin`) via **Import models**, or share them in.

## Status / honest limits

- Verified structurally in CI-less environments (XML, manifest ↔ class map,
  JNI symbol names, layout checker). Device-verify one surface at a time.
- `tinylid.bin` is imported/validated but not yet wired into the JNI bridge
  (upstream header has `tinylid.h`; a small C-side follow-up).
- Whisperian's home/lock-screen widget and Jetpack-Compose UI are not yet
  ported; the UI is plain Views, matching upstream. Both are clean follow-ups
  behind the existing controllers.
- minSdk is 26 (Android 8) in this fork.

## Credits & license

Built on [ampl0/tinyasr](https://github.com/ampl0/tinyasr) and the
[dkaraush/tinyasr](https://github.com/dkaraush/tinyasr) engine — **GPL-3.0-or-later**
(see `LICENSE`/`NOTICE`; the combined work is GPL). Live-subtitles and
voice-keyboard *patterns* were reimplemented clean-room from
[notune/android_transcribe_app](https://github.com/notune/android_transcribe_app)
and from binary evidence of the Whisperian app (see `docs/ARCHITECTURE.md`);
no NoTune/Whisperian code or assets are included.
