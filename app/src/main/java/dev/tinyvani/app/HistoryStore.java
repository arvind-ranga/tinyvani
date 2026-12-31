package dev.tinyvani.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Crash-tolerant transcription history: one JSON object per line in
 * files/history.jsonl. Written synchronously after each finished dictation,
 * so the last result survives a process kill (Whisperian-style history).
 */
public final class HistoryStore {

    public static final class Entry {
        public final long at;
        public final String text;
        public final String meta;
        public final String profile;

        Entry(long at, String text, String meta, String profile) {
            this.at = at;
            this.text = text;
            this.meta = meta;
            this.profile = profile;
        }
    }

    private final File file;
    private final AppSettings settings;

    public HistoryStore(Context context) {
        file = new File(context.getApplicationContext().getFilesDir(), "history.jsonl");
        settings = new AppSettings(context);
    }

    public synchronized void add(String text, String meta, String profile) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("text", text.trim());
            o.put("meta", meta == null ? "" : meta);
            o.put("profile", profile == null ? "" : profile);
            try (FileOutputStream os = new FileOutputStream(file, true)) {
                os.write(o.toString().getBytes(StandardCharsets.UTF_8));
                os.write('\n');
            }
            trimTo(settings.historyKeep());
        } catch (Throwable ignored) {
            // history must never break dictation
        }
    }

    /** Newest first. */
    public synchronized List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        if (!file.isFile()) {
            return out;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 1 << 20)];
            int n = in.read(buf);
            if (n <= 0) {
                return out;
            }
            String all = new String(buf, 0, n, StandardCharsets.UTF_8);
            for (String line : all.split("\n")) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    JSONObject o = new JSONObject(line);
                    out.add(new Entry(o.optLong("t", 0), o.optString("text", ""),
                            o.optString("meta", ""), o.optString("profile", "")));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        Collections.reverse(out);
        return out;
    }

    public String lastText() {
        List<Entry> list = list();
        return list.isEmpty() ? "" : list.get(0).text;
    }

    public synchronized void clear() {
        try {
            new FileOutputStream(file, false).close();
        } catch (Throwable ignored) {
        }
    }

    private void trimTo(int keep) {
        List<Entry> list = list(); // newest first
        if (list.size() <= keep) {
            return;
        }
        Collections.reverse(list); // oldest first for writing
        StringBuilder sb = new StringBuilder();
        try {
            for (int i = Math.max(0, list.size() - keep); i < list.size(); i++) {
                Entry e = list.get(i);
                JSONObject o = new JSONObject();
                o.put("t", e.at);
                o.put("text", e.text);
                o.put("meta", e.meta);
                o.put("profile", e.profile);
                sb.append(o.toString()).append('\n');
            }
            try (FileOutputStream os = new FileOutputStream(file, false)) {
                os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }
}
