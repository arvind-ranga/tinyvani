package dev.tinyvani.app;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** Short vibration feedback for record start/stop, like Whisperian has. */
public final class Haptics {

    public static final long START_MS = 35;
    public static final long STOP_MS = 70;

    private Haptics() {
    }

    public static void pulse(Context context, long ms) {
        try {
            if (!new AppSettings(context).vibration()) {
                return;
            }
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) context
                        .getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                v = vm == null ? null : vm.getDefaultVibrator();
            } else {
                @SuppressWarnings("deprecation")
                Vibrator old = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
                v = old;
            }
            if (v == null || !v.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                @SuppressWarnings("deprecation")
                long[] pattern = {ms};
                v.vibrate(pattern, -1);
            }
        } catch (Throwable ignored) {
            // vibration is feedback only; never let it break dictation
        }
    }
}
