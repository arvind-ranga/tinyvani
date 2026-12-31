# Android build — TinyVani

## Toolchain (verified against app/build.gradle)

- JDK 17+
- Android SDK 34 (`platforms;android-34`, `build-tools;34.0.0`)
- NDK `27.0.12077973`
- CMake 3.22.1
- Gradle 8.7 (wrapper in `gradle/wrapper`), AGP 8.5.2
- Only needed when rebuilding the Rust engine: `rustup target add aarch64-linux-android`
  then `scripts/build-engine.sh` (the prebuilt `libtinyasr.a` is committed,
  so Kotlin/JNI-only changes need no Rust).

## Local paths (edit to your machine)

```bash
export ANDROID_HOME="$HOME/Android/Sdk"   # <-- your SDK path
export JAVA_HOME="$(dirname $(dirname $(readlink -f $(which java))))"  # or your JDK 17+ path
```

## Build

```bash
cd tinyvani
scripts/check-layout.sh            # view size sanity (no SDK needed)
./gradlew assembleCoreDebug        # engine only, import packs at runtime
./gradlew assembleFullDebug        # bundles packs (needs scripts/build-engine.sh once)
./gradlew lintCoreDebug            # Android Lint
```

Outputs: `app/build/outputs/apk/{core,full}/debug/*.apk` (arm64-v8a only).

## Verify a change

1. `scripts/check-layout.sh` passes.
2. `assembleCoreDebug` compiles (this exercises the JNI symbol names in
   `app/src/main/cpp/tinyasr_jni.c` against `dev.tinyvani.app.TinyAsr`).
3. On a device: import `*.tzf` + `silero_vad.onnx`, record a note, then test
   one surface at a time — Live (in-app), voice keyboard, floating toolbar,
   QS tile, live subtitles with a video playing.
