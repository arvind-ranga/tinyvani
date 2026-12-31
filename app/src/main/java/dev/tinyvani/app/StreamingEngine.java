package dev.tinyvani.app;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * One streaming session, owned end-to-end by the single engine thread.
 *
 * Capture threads (microphone, playback capture) only offer 100 ms float
 * chunks into a bounded queue; every native call happens inside the job
 * submitted to {@link Engine}, which is what keeps the not-thread-safe C API
 * safe no matter how many surfaces (IME, toolbar, subtitles, tile) want to
 * dictate at once. Callbacks arrive on the engine thread: listeners must be
 * thread-safe and hand work to the UI themselves.
 */
public final class StreamingEngine {

    public interface Listener {
        void onStarted();

        void onCommit(String text);

        void onPartial(String text);

        void onLanguage(String lang);

        /** Terminal callback, exactly once. {@code committed} is "" on cancel/error. */
        void onFinished(String committed, String partial, String error);
    }

    /** Handle given to capture threads. Safe to call from any thread. */
    public static final class Session {
        private final ArrayBlockingQueue<float[]> queue = new ArrayBlockingQueue<>(64);
        volatile boolean stop;
        volatile boolean cancel;
        volatile boolean done;

        /** Offers one chunk; drops it (returns false) when the engine is behind. */
        public boolean offer(float[] pcm) {
            if (done || stop || cancel) {
                return false;
            }
            return queue.offer(pcm);
        }

        /** finish() the recognizer and deliver the final text. */
        public void stop() {
            stop = true;
        }

        /** Discard everything and deliver "". */
        public void cancel() {
            cancel = true;
            stop = true;
        }

        public boolean isActive() {
            return !done;
        }
    }

    private StreamingEngine() {
    }

    /**
     * Starts a session for {@code pack} on the engine thread and returns
     * immediately. {@code wantedLang} is a code like "en"/"hi" or "auto".
     */
    public static Session start(Context context, File pack, String wantedLang, Listener listener) {
        final Session session = new Session();
        final Prefs prefs = new Prefs(context);
        final String wanted = wantedLang == null || wantedLang.isEmpty() ? "auto" : wantedLang;
        Engine.get().submit(pack.getAbsolutePath(), h -> {
            runSession(prefs, h, wanted, session, listener);
        }, error -> {
            if (error != null && !session.done) {
                session.done = true;
                listener.onFinished("", "", error);
            }
        });
        return session;
    }

    private static void runSession(Prefs prefs, Engine.Handle handle, String wanted,
                                   Session session, Listener listener) {
        long nativeSession = 0;
        StringBuilder committed = new StringBuilder();
        String partial = "";
        String error = null;
        prefs.markInflight("streaming dictation");
        try {
            TinyAsr.nativePinFast();
            String langs = langsFor(wanted, handle.langs());
            String startLang = "auto".equals(wanted) ? null : wanted;
            nativeSession = TinyAsr.nativeSessionNew(handle.models(), langs, startLang, 0);
            if (nativeSession == 0) {
                throw new IllegalStateException("the engine could not start the recognizer");
            }
            listener.onStarted();
            while (!session.stop) {
                float[] chunk;
                try {
                    chunk = session.queue.poll(100, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (chunk == null || chunk.length == 0) {
                    continue;
                }
                String json = TinyAsr.nativeSessionPush(nativeSession, chunk, chunk.length);
                partial = dispatch(json, committed, partial, listener);
            }
            if (!session.cancel) {
                // Drain anything still queued, then finish for the final words.
                float[] chunk;
                while ((chunk = session.queue.poll()) != null) {
                    String json = TinyAsr.nativeSessionPush(nativeSession, chunk, chunk.length);
                    partial = dispatch(json, committed, partial, listener);
                }
                String json = TinyAsr.nativeSessionFinish(nativeSession);
                partial = dispatch(json, committed, partial, listener);
            }
        } catch (Throwable t) {
            Log.w("tinyvani", "streaming session failed", t);
            error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        } finally {
            if (nativeSession != 0) {
                TinyAsr.nativeSessionFree(nativeSession);
            }
            prefs.clearInflight();
            session.done = true;
        }
        if (session.cancel) {
            listener.onFinished("", "", null);
        } else {
            listener.onFinished(committed.toString().trim(), partial, error);
        }
    }

    /** Mirrors MainActivity.recognizeLangs: "auto" passes every pack language. */
    private static String langsFor(String wanted, String[] langs) {
        if (!"auto".equals(wanted)) {
            return wanted;
        }
        List<String> all = new ArrayList<>();
        if (langs != null) {
            for (String c : langs) {
                if (c != null && !c.isEmpty()) {
                    all.add(c);
                }
            }
        }
        return all.isEmpty() ? "auto" : String.join(",", all);
    }

    private static String dispatch(String json, StringBuilder committed, String partial,
                                   Listener listener) {
        final String[] tail = {partial};
        try {
            Transcript.dispatch(json, new Transcript.Sink() {
                @Override
                public void commit(String text) {
                    if (committed.length() > 0) {
                        committed.append(' ');
                    }
                    committed.append(text);
                    listener.onCommit(text);
                }

                @Override
                public void partial(String text) {
                    tail[0] = text;
                    listener.onPartial(text);
                }

                @Override
                public void language(String lang) {
                    listener.onLanguage(lang);
                }
            });
        } catch (Exception e) {
            Log.w("tinyvani", "bad recognizer events: " + json, e);
        }
        return tail[0];
    }
}
