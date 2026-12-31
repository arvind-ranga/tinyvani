package dev.tinyvani.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Exposes the engine as the phone's speech recognizer, so any app that uses
 * {@code SpeechRecognizer} (keyboards, search boxes, assistants) can dictate
 * offline. The user selects it in Settings → System → Languages → Speech →
 * "Speech recognition", or via the button in {@link MainActivity}.
 *
 * Unlike the first version of this service, every native call now goes
 * through {@link StreamingEngine} on the app's single engine thread, so a
 * dictation from the keyboard/toolbar can never race this service.
 */
public class TinyAsrRecognitionService extends RecognitionService {

    private static final long MAX_MS = 60_000;
    private static final long STOP_AFTER_SILENCE_MS = 4_000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile Session active;

    @Override
    protected void onStartListening(Intent recognizerIntent, Callback callback) {
        cancelActive();
        final String lang = pickLanguage(recognizerIntent);
        final Session session = new Session(callback);
        active = session;
        session.begin(lang);
    }

    @Override
    protected void onStopListening(Callback callback) {
        Session s = active;
        if (s != null) {
            s.stop();
        }
    }

    @Override
    protected void onCancel(Callback callback) {
        Session s = active;
        if (s != null) {
            s.cancel();
        }
        active = null;
    }

    private void cancelActive() {
        Session s = active;
        if (s != null) {
            s.cancel();
            active = null;
        }
    }

    private static String pickLanguage(Intent intent) {
        String tag = intent == null ? null : intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE);
        if (tag == null) {
            return "auto";
        }
        int dash = tag.indexOf('-');
        if (dash > 0) {
            tag = tag.substring(0, dash);
        }
        int underscore = tag.indexOf('_');
        if (underscore > 0) {
            tag = tag.substring(0, underscore);
        }
        String code = tag.toLowerCase(Locale.ROOT);
        return code.isEmpty() ? "auto" : code;
    }

    private final class Session implements StreamingEngine.Listener {
        final Callback callback;
        final MicCapture mic = new MicCapture();
        volatile StreamingEngine.Session engine;
        volatile long lastActivity;
        volatile boolean discarded;
        final StringBuilder committed = new StringBuilder();
        volatile String partial = "";

        Session(Callback callback) {
            this.callback = callback;
        }

        void begin(String lang) {
            File pack = firstPack();
            if (pack == null || !ModelStore.hasVad(TinyAsrRecognitionService.this)) {
                ui.post(() -> runQuiet(() -> callback.error(SpeechRecognizer.ERROR_SERVER)));
                finish();
                return;
            }
            engine = StreamingEngine.start(TinyAsrRecognitionService.this, pack, lang, this);
            lastActivity = SystemClock.elapsedRealtime();
            try {
                mic.start((pcm, length, level) -> {
                    if (discarded) {
                        return;
                    }
                    StreamingEngine.Session s = engine;
                    if (s != null) {
                        s.offer(Engine.pcm16ToFloat(pcm, length));
                    }
                });
            } catch (Throwable t) {
                cancel();
                ui.post(() -> runQuiet(() -> callback.error(SpeechRecognizer.ERROR_CLIENT)));
                return;
            }
            final long startedAt = SystemClock.elapsedRealtime();
            new Thread(() -> {
                while (!discarded && engine != null && engine.isActive()) {
                    long now = SystemClock.elapsedRealtime();
                    if (now - startedAt > MAX_MS
                            || now - lastActivity > STOP_AFTER_SILENCE_MS) {
                        stop();
                        return;
                    }
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }, "tinyvani-stt-watchdog").start();
        }

        void stop() {
            mic.stop();
            StreamingEngine.Session s = engine;
            if (s != null) {
                s.stop();
            }
        }

        void cancel() {
            discarded = true;
            mic.stop();
            StreamingEngine.Session s = engine;
            if (s != null) {
                s.cancel();
            }
            if (active == this) {
                active = null;
            }
        }

        private void finish() {
            if (active == this) {
                active = null;
            }
        }

        private interface QuietCall {
            void run() throws Exception;
        }

        private static void runQuiet(QuietCall call) {
            try {
                call.run();
            } catch (Throwable ignored) {
                // the client is gone
            }
        }

        // StreamingEngine.Listener — engine thread; hop to the main thread.

        @Override
        public void onStarted() {
            ui.post(() -> runQuiet(() -> {
                if (!discarded) {
                    callback.readyForSpeech(new Bundle());
                    callback.beginningOfSpeech();
                }
            }));
        }

        @Override
        public void onCommit(String text) {
            synchronized (this) {
                if (committed.length() > 0) {
                    committed.append(' ');
                }
                committed.append(text);
            }
            lastActivity = SystemClock.elapsedRealtime();
        }

        @Override
        public void onPartial(String text) {
            boolean changed = !text.equals(partial);
            partial = text;
            if (changed && !text.isEmpty()) {
                lastActivity = SystemClock.elapsedRealtime();
                ui.post(() -> runQuiet(() -> {
                    if (!discarded) {
                        Bundle b = new Bundle();
                        b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                                new ArrayList<>(List.of(text)));
                        callback.partialResults(b);
                    }
                }));
            }
        }

        @Override
        public void onLanguage(String lang) {
            lastActivity = SystemClock.elapsedRealtime();
        }

        @Override
        public void onFinished(String done, String tail, String error) {
            finish();
            mic.stop();
            if (discarded) {
                return;
            }
            if (error != null) {
                ui.post(() -> runQuiet(() -> callback.error(SpeechRecognizer.ERROR_SERVER)));
                return;
            }
            final String text;
            synchronized (this) {
                text = done != null && !done.isEmpty() ? done : committed.toString();
            }
            ui.post(() -> runQuiet(() -> {
                Bundle result = new Bundle();
                ArrayList<String> list = new ArrayList<>();
                list.add(text.trim());
                result.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, list);
                result.putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES,
                        new float[]{text.trim().isEmpty() ? 0f : 1f});
                callback.results(result);
                callback.endOfSpeech();
            }));
            if (!text.trim().isEmpty()) {
                new HistoryStore(TinyAsrRecognitionService.this)
                        .add(text.trim(), "phone speech engine", "");
            }
        }
    }

    private File firstPack() {
        List<File> packs = ModelStore.packs(this);
        String remembered = new Prefs(this).selectedPack();
        if (remembered != null) {
            for (File f : packs) {
                if (f.getName().equals(remembered)) {
                    return f;
                }
            }
        }
        return packs.isEmpty() ? null : packs.get(0);
    }

    /** Convenience used by MainActivity to describe the current selection. */
    public static String describe(Context context) {
        List<File> packs = ModelStore.packs(context);
        return packs.isEmpty() ? "no packs" : packs.get(0).getName();
    }
}
