package dev.tinyvani.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Small user settings shared by the IME, the floating toolbar and the tile. */
public final class AppSettings {

    public static final String INSERT_DIRECT = "direct";
    public static final String INSERT_PRIME = "prime";
    public static final String INSERT_CLIPBOARD = "clipboard";

    private final SharedPreferences prefs;

    public AppSettings(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences("tinyvani_settings", Context.MODE_PRIVATE);
    }

    public boolean vibration() {
        return prefs.getBoolean("vibration", true);
    }

    public void setVibration(boolean on) {
        prefs.edit().putBoolean("vibration", on).apply();
    }

    /** Start recording as soon as the voice keyboard opens (Whisperian-style). */
    public boolean imeAutoStart() {
        return prefs.getBoolean("ime_auto_start", false);
    }

    public void setImeAutoStart(boolean on) {
        prefs.edit().putBoolean("ime_auto_start", on).apply();
    }

    public String insertMode() {
        return prefs.getString("insert_mode", INSERT_DIRECT);
    }

    public void setInsertMode(String mode) {
        prefs.edit().putString("insert_mode", mode).apply();
    }

    /** Floating toolbar opacity, 40..100 percent. */
    public int toolbarAlpha() {
        return prefs.getInt("toolbar_alpha", 92);
    }

    public void setToolbarAlpha(int percent) {
        prefs.edit().putInt("toolbar_alpha", Math.max(40, Math.min(100, percent))).apply();
    }

    /** How many history entries to keep; 0 means unlimited-ish (1000). */
    public int historyKeep() {
        int n = prefs.getInt("history_keep", 200);
        return n <= 0 ? 1000 : n;
    }

    public void setHistoryKeep(int n) {
        prefs.edit().putInt("history_keep", n).apply();
    }
}
