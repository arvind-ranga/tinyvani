package dev.tinyvani.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The one dictation path used by every surface: voice keyboard, floating
 * toolbar, quick-settings tile and the foreground dictation service.
 *
 * Flow: microphone chunks go both to the streaming engine (for live text)
 * and to a crash-tolerant recovery buffer; on stop, the finished text runs
 * through the active profile's post-processing and is delivered once.
 *
 * All {@link Listener} callbacks are posted to the main thread.
 */
public final class DictationController {

    public interface Listener {
        void onStarted(Profiles.Profile profile);

        void onPartial(String committed, String partial);

        /** Final text, after post-processing. */
        void onFinal(String text, Profiles.Profile profile);

        /** Mic paused/resumed mid-session (toolbar pause button). */
        default void onPausedChange(boolean paused) {
        }

        void onError(String message);
    }

    private static DictationController instance;

    public static synchronized DictationController get(Context context) {
        if (instance == null) {
            instance = new DictationController(context.getApplicationContext());
        }
        return instance;
    }

    private final Context context;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final MicCapture mic = new MicCapture();
    private final RecoveryAudio recovery;

    private StreamingEngine.Session session;
    private volatile boolean paused;
    private Listener listener;
    private Profiles.Profile profile;
    private DictationService ownerService;
    private final StringBuilder committedLive = new StringBuilder();
    private volatile String partialLive = "";

    private DictationController(Context context) {
        this.context = context;
        this.recovery = new RecoveryAudio(context);
    }

    public synchronized boolean isActive() {
        return session != null && session.isActive();
    }

    synchronized void setOwnerService(DictationService service) {
        ownerService = service;
    }

    /** Tap-to-toggle start. No-op when already recording. */
    public synchronized boolean start(Listener newListener) {
        if (isActive()) {
            return false;
        }
        profile = new Profiles(context).active();
        File pack = packFor(profile);
        if (pack == null) {
            postError(newListener, "No model pack installed — import a .tzf pack first.");
            return false;
        }
        listener = newListener;
        committedLive.setLength(0);
        partialLive = "";
        recovery.begin();
        final Profiles.Profile p = profile;
        session = StreamingEngine.start(context, pack, p.lang, new StreamingEngine.Listener() {
            @Override
            public void onStarted() {
                ui.post(() -> {
                    if (listener != null) {
                        listener.onStarted(p);
                    }
                });
            }

            @Override
            public void onCommit(String text) {
                synchronized (DictationController.this) {
                    if (committedLive.length() > 0) {
                        committedLive.append(' ');
                    }
                    committedLive.append(text);
                }
                postPartial();
            }

            @Override
            public void onPartial(String text) {
                partialLive = text;
                postPartial();
            }

            @Override
            public void onLanguage(String lang) {
            }

            @Override
            public void onFinished(String committed, String partial, String error) {
                finishOnEngineThread(committed, error);
            }
        });
        paused = false;
        if (!startMic()) {
            cancel();
            postError(newListener, "Microphone unavailable");
            return false;
        }
        Haptics.start(context);
        return true;
    }

    private boolean startMic() {
        try {
            mic.start((pcm, length, level) -> {
                if (length > 0) {
                    recovery.write(pcm, length);
                }
                StreamingEngine.Session s;
                synchronized (DictationController.this) {
                    s = session;
                }
                if (s != null) {
                    s.offer(Engine.pcm16ToFloat(pcm, length));
                }
            });
            return true;
        } catch (Throwable err) {
            return false;
        }
    }

    public synchronized boolean isPaused() {
        return paused && isActive();
    }

    /** Pauses the microphone mid-session; the recognizer stays open. */
    public synchronized void pause() {
        if (!isActive() || paused) {
            return;
        }
        mic.stop();
        paused = true;
        Listener l = listener;
        ui.post(() -> {
            if (l != null) {
                l.onPausedChange(true);
            }
        });
    }

    public synchronized boolean resume() {
        if (!isActive() || !paused) {
            return false;
        }
        if (!startMic()) {
            return false;
        }
        paused = false;
        Haptics.start(context);
        Listener l = listener;
        ui.post(() -> {
            if (l != null) {
                l.onPausedChange(false);
            }
        });
        return true;
    }

    /** Hold-to-talk: call on press... */
    public void holdStart(Listener l) {
        start(l);
    }

    /** ...and this on release. Same finishing path as tap-to-toggle stop. */
    public synchronized void holdStop() {
        stop();
    }

    /** Tap-to-toggle stop: finishes the session and post-processes the text. */
    public synchronized void stop() {
        if (session == null) {
            return;
        }
        mic.stop();
        paused = false;
        session.stop();
    }

    public synchronized void cancel() {
        if (session != null) {
            session.cancel();
            session = null;
        }
        mic.stop();
        recovery.discard();
        listener = null;
    }

    public synchronized boolean toggle(Listener l) {
        if (isActive()) {
            stop();
            return false;
        }
        return start(l);
    }

    /** Transcribes a recovered buffer (e.g. after a kill) through the file path. */
    public void recover(File wav, Listener l) {
        RecoveryAudio.repair(wav);
        final File pack = packFor(new Profiles(context).active());
        if (pack == null) {
            postError(l, "No model pack installed — import a .tzf pack first.");
            return;
        }
        final Profiles.Profile p = new Profiles(context).active();
        final Prefs prefs = new Prefs(context);
        io.execute(() -> {
            prefs.markInflight("recover " + wav.getName());
            try {
                final String[] result = new String[1];
                final String[] failure = new String[1];
                final java.util.concurrent.CountDownLatch latch =
                        new java.util.concurrent.CountDownLatch(1);
                Engine.get().submit(pack.getAbsolutePath(), h -> {
                    try {
                        String langs = p.lang == null || p.lang.isEmpty() || "auto".equals(p.lang)
                                ? String.join(",", h.langs())
                                : p.lang;
                        Transcriber.Result r = Transcriber.transcribe(h.models(), wav, langs);
                        result[0] = r.text;
                    } finally {
                        latch.countDown();
                    }
                }, error -> {
                    failure[0] = error;
                    latch.countDown();
                });
                latch.await();
                prefs.clearInflight();
                if (failure[0] != null) {
                    postError(l, failure[0]);
                    return;
                }
                String cleaned = PostProcessor.apply(p, result[0] == null ? "" : result[0]);
                new HistoryStore(context).add(cleaned, result[0] == null ? "" : result[0],
                        "recovered recording", p.name);
                wav.delete();
                ui.post(() -> {
                    if (l != null && !cleaned.isEmpty()) {
                        l.onFinal(cleaned, p);
                    }
                });
            } catch (Throwable t) {
                prefs.clearInflight();
                postError(l, messageOf(t));
            }
        });
    }

    // --- internals -----------------------------------------------------------

    private void finishOnEngineThread(String committed, String error) {
        mic.stop();
        recovery.finish();
        final Listener l;
        final Profiles.Profile p;
        synchronized (this) {
            l = listener;
            p = profile;
            session = null;
            listener = null;
        }
        if (l == null) {
            return;
        }
        if (error != null) {
            new HistoryStore(context).add("(failed) " + error, "",
                    "failed: " + error, p == null ? "" : p.name);
            Haptics.error(context);
            postError(l, error);
            return;
        }
        String raw = committed == null ? "" : committed.trim();
        io.execute(() -> {
            String cleaned = PostProcessor.apply(p, raw);
            if (!cleaned.isEmpty()) {
                new HistoryStore(context).add(cleaned, raw, "dictation", p == null ? "" : p.name);
                Haptics.stop(context);
            } else {
                Haptics.error(context);
            }
            if (!cleaned.isEmpty()) {
                new Prefs(context).setLastResult(cleaned, "dictation");
            }
            ui.post(() -> l.onFinal(cleaned, p));
        });
        if (ownerService != null) {
            DictationService svc = ownerService;
            ui.post(svc::stopSelf);
        }
    }

    private void postPartial() {
        final String committed;
        final String partial = partialLive;
        synchronized (this) {
            committed = committedLive.toString();
        }
        ui.post(() -> {
            Listener l;
            synchronized (DictationController.this) {
                l = listener;
            }
            if (l != null) {
                l.onPartial(committed, partial);
            }
        });
    }

    private void postError(Listener l, String message) {
        final Listener target = l != null ? l : listener;
        ui.post(() -> {
            if (target != null) {
                target.onError(message);
            }
        });
    }

    private File packFor(Profiles.Profile p) {
        List<File> packs = ModelStore.packs(context);
        if (packs.isEmpty()) {
            return null;
        }
        if (p != null && p.packName != null && !p.packName.isEmpty()) {
            for (File f : packs) {
                if (f.getName().equals(p.packName)) {
                    return f;
                }
            }
        }
        String remembered = new Prefs(context).selectedPack();
        if (remembered != null) {
            for (File f : packs) {
                if (f.getName().equals(remembered)) {
                    return f;
                }
            }
        }
        return packs.get(0);
    }

    private static String messageOf(Throwable t) {
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}
