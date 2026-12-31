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

    /** Start of recording: one short tick. */
    public static void start(Context context) {
        pulse(context, START_MS);
    }

    /** Stop of recording: double tick. */
    public static void stop(Context context) {
        vibratePattern(context, new long[]{0, 40, 60, 60});
    }

    /** Error / nothing recognized: one long buzz. */
    public static void error(Context context) {
        vibratePattern(context, new long[]{0, 140});
    }

    public static void vibratePattern(Context context, long[] pattern) {
        try {
            if (!new AppSettings(context).vibration()) {
                return;
            }
            android.os.Vibrator v = vibrator(context);
            if (v == null || !v.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                @SuppressWarnings("deprecation")
                long[] p = pattern;
                v.vibrate(p, -1);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Vibrator vibrator(Context context) {
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) context
                    .getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return vm == null ? null : vm.getDefaultVibrator();
        }
        @SuppressWarnings("deprecation")
        Vibrator old = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        return old;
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
