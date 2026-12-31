package dev.tinyvani.app;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Crash-tolerant recording buffer. While dictating, every microphone chunk is
 * also appended to cacheDir/recovery/session-&lt;ts&gt;.wav.partial (16 kHz mono
 * PCM16 with a placeholder WAV header). If the process is killed mid-dictation
 * the file stays valid enough to transcribe whole-file style on next launch:
 * the header sizes are read back from the actual file length, so a missing
 * finalize() does not matter.
 */
public final class RecoveryAudio {

    private static final int HEADER = 44;

    private final File dir;
    private File current;
    private RandomAccessFile raf;
    private long samples;

    public RecoveryAudio(Context context) {
        dir = new File(context.getApplicationContext().getCacheDir(), "recovery");
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    /** Starts a fresh buffer. Returns false if the file cannot be opened. */
    public synchronized boolean begin() {
        endQuietly();
        current = new File(dir, "session-" + System.currentTimeMillis() + ".wav.partial");
        try {
            raf = new RandomAccessFile(current, "rw");
            raf.setLength(0);
            raf.write(makeHeader(0));
            samples = 0;
            return true;
        } catch (IOException e) {
            raf = null;
            current = null;
            return false;
        }
    }

    /** Appends one PCM16 chunk; called on the capture thread. */
    public synchronized void write(byte[] pcm16, int length) {
        if (raf == null || length <= 0) {
            return;
        }
        try {
            raf.write(pcm16, 0, length);
            samples += length / 2;
        } catch (IOException ignored) {
            // recovery is best-effort; live streaming continues regardless
        }
    }

    /** Rewrites the header with real sizes and closes. The file is kept. */
    public synchronized File finish() {
        File done = current;
        if (raf != null) {
            try {
                raf.seek(0);
                raf.write(makeHeader(samples));
                raf.close();
            } catch (IOException ignored) {
            }
            raf = null;
        }
        current = null;
        samples = 0;
        return done;
    }

    public synchronized void discard() {
        File f = finish();
        if (f != null) {
            f.delete();
        }
    }

    private void endQuietly() {
        if (raf != null) {
            try {
                raf.close();
            } catch (IOException ignored) {
            }
            raf = null;
        }
        current = null;
    }

    /** Left-over buffers from a killed dictation, newest first. */
    public static void repair(File f) {
        // A killed process leaves a placeholder header (data size 0). Patch it
        // from the real file length so the WAV reader sees every sample.
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
            long samples = Math.max(0, (r.length() - HEADER) / 2);
            r.seek(0);
            r.write(makeHeader(samples));
        } catch (IOException ignored) {
        }
    }
    public List<File> findRecoverable() {
        List<File> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) {
            return out;
        }
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".wav.partial") && f.length() > HEADER + 3200) {
                out.add(f);
            }
        }
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    public static byte[] makeHeader(long sampleCount) {
        long dataBytes = sampleCount * 2;
        byte[] h = new byte[HEADER];
        putAscii(h, 0, "RIFF");
        putLe32(h, 4, 36 + dataBytes);
        putAscii(h, 8, "WAVE");
        putAscii(h, 12, "fmt ");
        putLe32(h, 16, 16);
        putLe16(h, 20, 1);      // PCM
        putLe16(h, 22, 1);      // mono
        putLe32(h, 24, 16000);
        putLe32(h, 28, 32000);  // byte rate
        putLe16(h, 32, 2);      // block align
        putLe16(h, 34, 16);     // bits
        putAscii(h, 36, "data");
        putLe32(h, 40, dataBytes);
        return h;
    }

    private static void putAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) {
            b[off + i] = (byte) s.charAt(i);
        }
    }

    private static void putLe16(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >> 8);
    }

    private static void putLe32(byte[] b, int off, long v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >> 8);
        b[off + 2] = (byte) (v >> 16);
        b[off + 3] = (byte) (v >> 24);
    }
}
