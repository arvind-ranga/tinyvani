# TinyVani architecture

TinyVani = `ampl0/tinyasr` fork + clean-room ports of the NoTune live-subtitles
pipeline and the Whisperian floating-toolbar / voice-keyboard workflows,
reimplemented against the TinyASR engine. This file is the audit map: where
everything was found, and where it lives now.

## Audit map (what was inspected)

### base-app (`ampl0/tinyasr`) → kept, renamed `dev.tinyasr.app` → `dev.tinyvani.app`

| Upstream path | Role | TinyVani |
|---|---|---|
| `app/src/main/cpp/tinyasr_jni.c` | JNI bridge to `tinyasr.h` | same file, symbols renamed `Java_dev_tinyvani_app_TinyAsr_*` |
| `app/src/main/cpp/prebuilt/arm64-v8a/libtinyasr.a` + `third_party/tinyasr/` | Rust engine (dkaraush/tinyasr, GPL-3.0) | unchanged |
| `.../Engine.java` | single `tinyasr-engine` thread, one resident pack, queue | unchanged |
| `.../Transcriber.java` | MediaCodec → 16 kHz mono f32, full-context file pass | unchanged |
| `.../ModelStore.java` | `.tzf`/`.tzf.gz`/`silero_vad.onnx`/`tinylid.bin` import + validation | dir renamed `tinyvani/` |
| `.../Prefs.java` | crash `commit()` inflight marker, safe mode | + remembered pack |
| `.../MicCapture.java`, `WavRecorder.java`, `Transcript.java` | 100 ms PCM16 chunks, JSON events → committed/partial | unchanged |
| `.../TinyAsrRecognitionService.java` | system `RecognitionService` | **rewritten onto `StreamingEngine`** (the old code called native directly on its own thread, racing `Engine`) |
| `.../MainActivity.java` | file/record/live/share UI | + everywhere card (profiles, subtitles, toolbar, keyboard, history, Telegram, recovery) |

### engine-ref (`dkaraush/tinyasr`)

`include/tinyasr.h` is the contract: `tinyasr_load/free`, `tinyasr_session_*`
(streaming), `tinyasr_file_*` (whole-file), `tinyasr_lang(s)`, `tinyasr_set_threads`.
`include/tinylid.h` exists upstream; TinyVani currently validates `tinylid.bin`
on import but does not feed it to the engine (the base app's JNI has no LID
entry point — noted as a follow-up, see README).

### notune-ref (`notune/android_transcribe_app`, Kotlin) → patterns ported to Java

| NoTune path | Pattern taken |
|---|---|
| `subtitles/SubtitleService.kt` | `MediaProjection` + `AudioPlaybackCaptureConfiguration` (MEDIA/GAME/UNKNOWN), fg-service `mediaProjection`, draggable overlay, silence-means-blocked hint |
| `subtitles/LiveCaptions.kt` | stream-first with committed tail, skip-ahead instead of falling behind |
| `audio/AudioInput.kt`, `audio/Resampler.kt` | 16 kHz mono source abstraction, PCM16 capture thread |
| `keyboard/VoiceKeyboard.kt`, `keyboard/Editor.kt` | IME panel + `InputConnection.commitText` delivery |
| `dictation/*`, `files/*` | foreground dictation service, clipboard fallback, shared-audio intake |
| `AndroidManifest.xml` | permission set (FGS types, overlay, notifications) — `INTERNET` there is explicitly removed; TinyVani keeps it **optional** for user-keyed AI profiles only |

Whisper.cpp/Sherpa bindings were not ported; all audio routes into TinyASR.

### Whisperian 0.35.0 (`app.whisperian.client`, attached `.apks`) → REA-style evidence

Method (per morluto/rea "Reverse Engineer Anything": evidence from the binary,
limits stated): unzipped the bundle (`base.apk` + arm64 split), read the
binary manifest and dex string pool with androguard. Findings used:

- Components: `WhisperianInputMethodService`, `WhisperianAccessibilityService`
  (floating toolbar runtime owned by the a11y service), `QuickRecordTileService`,
  `TranscriptionService` (+ copy-text receiver), home/lock widget receivers,
  `LocalSherpaOnnxEngine` / `LocalModelDownloadService`.
- Floating-toolbar settings vocabulary: movable, alpha, item size, long-press
  to talk, paste-last button, profiles button, pause/cancel, snooze,
  lock-screen display, hide-when-voice-keyboard-visible, per-orientation
  starting positions.
- Voice-keyboard settings: auto-start recording on open, profile button,
  paste-last, edit button, configurable button/key heights.
- Insert modes in strings: `PASTE_DIRECT` / `PASTE_PRIMED`, `ACTION_SET_TEXT`,
  `ACTION_PASTE`, clipboard fallback, trailing space, auto-send after pipeline.
- Profiles: post-processing profiles (raw vs AI), OpenAI-compatible endpoints
  (Groq `api.groq.com/openai/v1`, OpenAI, Gemini native), built-in punctuation
  prompt ("Improve punctuation and casing. Don't paraphrase.").
- Feedback: vibration on record start/stop, background-recording vibration.
- History: Room-backed transcription history with auto-delete/keep-count.

Limits: the dex is obfuscated (R8) outside the manifest-declared classes, so
only manifest components + string/settings evidence is claimed — no internal
algorithms were read, and **no Whisperian code/strings/assets were copied**.
The widget (Glance) surface is the one Whisperian feature not yet reimplemented.

## TinyVani modules (`app/src/main/java/dev/tinyvani/app/`)

| File | Surface / job |
|---|---|
| `StreamingEngine.java` | **The only streaming path.** Capture threads offer 100 ms f32 chunks into a bounded queue; all native calls run inside one `Engine` job. Recognizer-service-style inflight `commit()` marker preserved. |
| `DictationController.java` | Shared tap/hold dictation for IME, toolbar, tile: mic → engine + recovery buffer → profile post-process → history → delivery. |
| `RecoveryAudio.java` | Crash-tolerant WAV buffer (`cache/recovery/session-*.wav.partial`); header repaired from file length on recovery. |
| `Profiles.java` + `PostProcessor.java` | Workflow profiles (pack+language+post step). Local regex cleanup always available; OpenAI-compatible/Gemini calls only with a user key, failures fall back to local cleanup. |
| `HistoryStore.java` | Append-only `history.jsonl`, keep-N trimming, newest-first list. |
| `TextInjector.java` | Insertion modes: direct (`ACTION_SET_TEXT` spliced at cursor) → prime (`ACTION_PASTE`) → clipboard. |
| `FloatingToolbarService.java` | AccessibilityService + `TYPE_ACCESSIBILITY_OVERLAY` bar: drag, corner-resize, tap/hold mic, profile cycle, paste-last, keyboard switch, 30-min snooze, remembered position/width. |
| `VoiceKeyboardService.java` | `InputMethodService` panel: big mic (tap/hold), profile, paste-last, ⌨ switch, hide; auto-start setting; commit via `InputConnection`, clipboard fallback. |
| `QuickTileService.java` + `DictationService.java` | QS tile → foreground microphone service; result to clipboard+history. |
| `LiveSubtitlesService.java` | MediaProjection playback capture → `StreamingEngine` → draggable semi-transparent caption overlay (committed white, tail sky/italic), blocked-capture hint. |
| `TelegramShare.java` | One-tap send-to-Telegram (Play/web packages resolved, chooser fallback). |
| `AppSettings.java`, `Haptics.java` | Vibration, IME auto-start, insert mode, toolbar alpha, history keep. |

## Invariants (unchanged from base-app)

1. Native calls for a models handle only on the single `tinyasr-engine` thread.
2. One resident `.tzf` pack; freed before another loads.
3. `Prefs.markInflight()` (`commit()`) before native work → safe mode, not boot loops.
4. All engine audio: 16 kHz, mono, f32 in [-1, 1], 100 ms chunks.

## v3.1.0 — Whisperian UI/function parity pass

Evidence base expanded with Whisperian's Play Store screenshots (Local AI
speech models sheet, Switch modes, Edit profile, Floating toolbar settings,
Transcription Details/reprocess, API providers, Browse transcriptions) and
re-implemented clean-room in Views:

- Cream/charcoal design system (`colors.xml`, `bg_*` drawables, serif titles).
- Home = mode cards (activate/duplicate/edit), big dictate pill, system
  integration card, result card, recent history, dictation settings
  (vibration, IME auto-start, insert mode, history keep), models card.
- `HistoryActivity` (search, Failed-only, day grouping, copy/reprocess/delete,
  details with Run post-processing over stored raw text).
- `ToolbarSettingsActivity` (always-show, lock screen, height/width/opacity
  sliders, direction, per-control toggles) feeding `FloatingToolbarService`.
- Floating toolbar: profile chips, pause/resume + cancel mid-dictation
  (`DictationController.pause/resume`), cream pill styling.
- Voice keyboard: cream panel, circular mic, ⌫ Word edit button.
- Profile editor: prompt library (`Profiles.PROMPT_LIBRARY`), provider
  presets (`Profiles.PROVIDERS`), text replacement rules
  (`PostProcessor.applyReplacements`, stored per profile).
- Diagnostics dialog, first-run onboarding, model-selection sheet,
  QS-tile add request (API 33+), home-screen widget
  (`TinyVaniWidgetProvider`), failed-dictation history entries,
  vibration patterns (`Haptics.start/stop/error`).
