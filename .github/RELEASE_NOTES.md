## TinyVani v3.1.0 — Whisperian-style UI & functions

This release rebuilds the interface around Whisperian's actual screens
(evidence: its Play Store screenshots + the app binary's resources) and
adds the functions that were missing. Still 100% on-device TinyASR; the
AI post-processing step remains opt-in with your own key.

### New screens & flows

- **Modes list** on Home — profile cards like Whisperian's mode switcher:
  drag grip, name (+ Active badge), 🎙 pack/language line, ✨ post-processing
  line, duplicate ⧉ and edit ✎. Tap a card to make it active.
- **Transcription model sheet** — installed `.tzf` packs with sizes and a ✓
  on the active pack; tap to switch (one pack resident, as always), import
  right from the sheet.
- **Transcriptions (history)** — search, "Failed only" filter, grouped
  Today/Earlier cards with Copy / Reprocess / Delete. Reprocess opens
  Transcription Details with a "Run post-processing" pill that re-runs the
  active profile over the raw text.
- **Edit profile** — Whisperian-style rows plus a **prompt library**
  (verbatim, remove fillers, punctuation & casing, email, Slack/Teams,
  Hinglish…), **AI provider presets** (Groq, OpenAI, Gemini, Cerebras,
  OpenRouter, custom) and local **text replacement rules**
  (`find => replace`, applied before any AI step).
- **Floating toolbar settings** — Always show, lock-screen toggle,
  Height/Width/Opacity sliders, Left/Right direction, and per-control
  toggles (profile chips, paste-last, pause, cancel, keyboard, snooze).
- **Diagnostics** — one-screen status: model/VAD, mic permission,
  accessibility, IME, overlay, speech engine, tile, insert mode.
- **Onboarding** — first-run explainer for toolbar / keyboard / tile.

### Toolbar & keyboard upgrades

- Cream-pill floating toolbar with **profile chips**, live preview,
  circular mic (tap/hold), **pause/resume**, **cancel**, paste-last,
  keyboard switch, snooze; remembers position/size.
- Cream voice keyboard with big circular mic, mode chip, paste-last and a
  new **⌫ Word** edit button (deletes the previous word).
- Vibration patterns: tick on start, double-tick on stop, long buzz on
  error/nothing recognized.
- Failed dictations are recorded in history (see "Failed only").
- **Home/lock-screen widget** — tap to dictate from the launcher.

### Downloads (debug-signed test builds, Android 8+, arm64)

- `tinyvani-full.apk` — bundled packs, install and go.
- `tinyvani-core.apk` — import your own `.tzf` + `silero_vad.onnx`.

Known limits remain: `tinylid.bin` not yet wired into JNI; provider list
covers post-processing only (transcription is always the on-device engine).
