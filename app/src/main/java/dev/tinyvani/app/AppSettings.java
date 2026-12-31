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

    // --- floating toolbar (Whisperian-style appearance & controls) -----------

    public boolean toolbarAlwaysShow() {
        return prefs.getBoolean("toolbar_always_show", false);
    }

    public void setToolbarAlwaysShow(boolean on) {
        prefs.edit().putBoolean("toolbar_always_show", on).apply();
    }

    public boolean toolbarLockScreen() {
        return prefs.getBoolean("toolbar_lock_screen", false);
    }

    public void setToolbarLockScreen(boolean on) {
        prefs.edit().putBoolean("toolbar_lock_screen", on).apply();
    }

    /** Button height in dp (40..64). */
    public int toolbarHeightDp() {
        return prefs.getInt("toolbar_height_dp", 52);
    }

    public void setToolbarHeightDp(int dp) {
        prefs.edit().putInt("toolbar_height_dp", Math.max(40, Math.min(64, dp))).apply();
    }

    /** Bar width in dp (200..400). */
    public int toolbarWidthDp() {
        return prefs.getInt("toolbar_width_dp", 290);
    }

    public void setToolbarWidthDp(int dp) {
        prefs.edit().putInt("toolbar_width_dp", Math.max(200, Math.min(400, dp))).apply();
    }

    /** true = start anchored to the right edge, false = left. */
    public boolean toolbarFromRight() {
        return prefs.getBoolean("toolbar_from_right", false);
    }

    public void setToolbarFromRight(boolean right) {
        prefs.edit().putBoolean("toolbar_from_right", right).apply();
    }

    public boolean toolbarCtlProfiles() {
        return prefs.getBoolean("toolbar_ctl_profiles", true);
    }

    public void setToolbarCtlProfiles(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_profiles", on).apply();
    }

    public boolean toolbarCtlPaste() {
        return prefs.getBoolean("toolbar_ctl_paste", true);
    }

    public void setToolbarCtlPaste(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_paste", on).apply();
    }

    public boolean toolbarCtlPause() {
        return prefs.getBoolean("toolbar_ctl_pause", true);
    }

    public void setToolbarCtlPause(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_pause", on).apply();
    }

    public boolean toolbarCtlCancel() {
        return prefs.getBoolean("toolbar_ctl_cancel", true);
    }

    public void setToolbarCtlCancel(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_cancel", on).apply();
    }

    public boolean toolbarCtlKeyboard() {
        return prefs.getBoolean("toolbar_ctl_keyboard", true);
    }

    public void setToolbarCtlKeyboard(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_keyboard", on).apply();
    }

    public boolean toolbarCtlSnooze() {
        return prefs.getBoolean("toolbar_ctl_snooze", true);
    }

    public void setToolbarCtlSnooze(boolean on) {
        prefs.edit().putBoolean("toolbar_ctl_snooze", on).apply();
    }
    public boolean onboarded() {
        return prefs.getBoolean("onboarded", false);
    }

    public void setOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply();
    }
}
