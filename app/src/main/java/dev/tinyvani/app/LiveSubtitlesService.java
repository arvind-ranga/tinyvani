package dev.tinyvani.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * Live subtitles: captures what the phone plays (MediaProjection playback
 * capture, Android 10+), resamples to 16 kHz mono f32 in 100 ms chunks and
 * streams them into the TinyASR engine on its single thread. The committed
 * text stays; the still-changing tail is shown in accent colour.
 *
 * The consent intent comes from {@link MainActivity} (screen-capture dialog);
 * some apps mark their audio as not capturable, which the overlay hint calls
 * out instead of showing endless silence.
 */
public class LiveSubtitlesService extends Service {

    private static final String EXTRA_CONSENT = "consent_result";
    private static final int NOTIF_ID = 4102;
    private static final int BLOCKED_AFTER_SILENT_CHUNKS = 60; // ~6 s of digital silence

    private final Handler ui = new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private AudioRecord record;
    private Thread captureThread;
    private volatile boolean capturing;
    private StreamingEngine.Session session;
    private WindowManager windows;
    private LinearLayout windowView;
    private TextView captionView;
    private TextView hintView;
    private WindowManager.LayoutParams layout;
    private final StringBuilder committed = new StringBuilder();
    private volatile String partial = "";

    public static Intent consentIntent(Intent consentResult) {
        Intent intent = new Intent();
        intent.putExtra(EXTRA_CONSENT, consentResult);
        return intent;
    }

    public static void start(Context context, Intent consentResult) {
        Intent intent = new Intent(context, LiveSubtitlesService.class);
        if (consentResult != null) {
            intent.putExtra(EXTRA_CONSENT, consentResult);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, LiveSubtitlesService.class));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Intent consent = intent == null ? null : intent.getParcelableExtra(EXTRA_CONSENT);
        if (consent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        goForeground();
        begin(consent);
        return START_NOT_STICKY;
    }

    @SuppressLint("MissingPermission")
    private void begin(Intent consent) {
        stopCapture();
        if (Build.VERSION.SDK_INT < 29) {
            fail("Live subtitles need Android 10 or newer.");
            return;
        }
        MediaProjectionManager pm = (MediaProjectionManager)
                getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (pm == null) {
            fail("Screen capture is unavailable on this device.");
            return;
        }
        projection = pm.getMediaProjection(Activity.RESULT_OK, consent);
        if (projection == null) {
            fail("Screen capture was not granted.");
            return;
        }
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, ui);

        AudioPlaybackCaptureConfiguration config =
                new AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build();
        AudioRecord rec = new AudioRecord.Builder()
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(16000)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build())
                .setBufferSizeInBytes(16000 * 2 * 2)
                .setAudioPlaybackCaptureConfig(config)
                .build();
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            fail("Audio capture could not start.");
            return;
        }
        record = rec;
        record.startRecording();

        File pack = firstPack();
        if (pack == null) {
            fail("No model pack installed — import a .tzf pack first.");
            return;
        }
        committed.setLength(0);
        partial = "";
        Profiles.Profile profile = new Profiles(this).active();
        session = StreamingEngine.start(this, pack, profile.lang, new StreamingEngine.Listener() {
            @Override
            public void onStarted() {
            }

            @Override
            public void onCommit(String text) {
                synchronized (LiveSubtitlesService.this) {
                    if (committed.length() > 0) {
                        committed.append(' ');
                    }
                    committed.append(text);
                }
                ui.post(LiveSubtitlesService.this::render);
            }

            @Override
            public void onPartial(String text) {
                partial = text;
                ui.post(LiveSubtitlesService.this::render);
            }

            @Override
            public void onLanguage(String lang) {
            }

            @Override
            public void onFinished(String done, String tail, String error) {
                if (error != null) {
                    ui.post(() -> fail(error));
                }
            }
        });

        showWindow();
        capturing = true;
        captureThread = new Thread(this::captureLoop, "tinyvani-subtitles");
        captureThread.start();
    }

    private void captureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        byte[] buf = new byte[Engine.CHUNK_SAMPLES * 2];
        int silentChunks = 0;
        while (capturing && record != null) {
            int n = record.read(buf, 0, buf.length);
            if (n <= 0) {
                continue;
            }
            boolean silent = true;
            for (int i = 0; i + 1 < n; i += 2) {
                if (buf[i] != 0 || buf[i + 1] != 0) {
                    silent = false;
                    break;
                }
            }
            silentChunks = silent ? silentChunks + 1 : 0;
            if (silentChunks == BLOCKED_AFTER_SILENT_CHUNKS && audio != null && audio.isMusicActive()) {
                ui.post(() -> setHint("Sound is playing, but this app blocks capture. Try another app."));
            } else if (!silent && hintView != null) {
                ui.post(() -> setHint(""));
            }
            StreamingEngine.Session s = session;
            if (s != null) {
                s.offer(Engine.pcm16ToFloat(buf, n));
            }
        }
    }

    // --- overlay window ------------------------------------------------------

    private void showWindow() {
        removeWindow();
        windows = (WindowManager) getSystemService(Context.WINDOW_SERVICE);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(200, 10, 12, 18));
        bg.setCornerRadius(dp(14));

        windowView = new LinearLayout(this);
        windowView.setOrientation(LinearLayout.VERTICAL);
        windowView.setBackground(bg);
        windowView.setPadding(dp(14), dp(10), dp(14), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = new TextView(this);
        title.setText("⠿ Live subtitles");
        title.setTextColor(Color.rgb(170, 180, 210));
        title.setTextSize(11);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(20), 1));
        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(15);
        close.setGravity(Gravity.END);
        close.setPadding(dp(8), 0, dp(2), 0);
        close.setOnClickListener(v -> stopSelf());
        header.addView(close, new LinearLayout.LayoutParams(WRAP(), dp(20)));
        attachDrag(header);
        windowView.addView(header);

        captionView = new TextView(this);
        captionView.setTextColor(Color.WHITE);
        captionView.setTextSize(17);
        captionView.setMaxLines(4);
        captionView.setGravity(Gravity.CENTER_HORIZONTAL);
        captionView.setText("Listening to device audio…");
        windowView.addView(captionView);

        hintView = new TextView(this);
        hintView.setTextColor(Color.rgb(255, 193, 7));
        hintView.setTextSize(12);
        hintView.setGravity(Gravity.CENTER_HORIZONTAL);
        windowView.addView(hintView);

        SharedPreferences prefs = getSharedPreferences("tinyvani_subtitles", Context.MODE_PRIVATE);
        layout = new WindowManager.LayoutParams(
                Math.min(dp(560), getResources().getDisplayMetrics().widthPixels - dp(24)),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        layout.y = prefs.getInt("y", (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
        try {
            windows.addView(windowView, layout);
        } catch (Throwable t) {
            Log.w("tinyvani", "subtitle window failed (overlay permission?)", t);
            fail("Allow “Display over other apps” for TinyVani, then start subtitles again.");
        }
    }

    private static int WRAP() {
        return WindowManager.LayoutParams.WRAP_CONTENT;
    }

    private void attachDrag(View view) {
        view.setOnTouchListener((v, e) -> {
            if (layout == null || windowView == null || windows == null) {
                return false;
            }
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setTag(new float[]{e.getRawX(), e.getRawY(), layout.y});
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float[] start = (float[]) v.getTag();
                    if (start == null) {
                        return true;
                    }
                    int h = getResources().getDisplayMetrics().heightPixels;
                    int y = (int) (start[2] + (e.getRawY() - start[1]));
                    layout.y = Math.max(0, Math.min(h - dp(80), y));
                    try {
                        windows.updateViewLayout(windowView, layout);
                    } catch (Throwable ignored) {
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    getSharedPreferences("tinyvani_subtitles", Context.MODE_PRIVATE)
                            .edit().putInt("y", layout.y).apply();
                    return true;
                default:
                    return false;
            }
        });
    }

    private void render() {
        if (captionView == null) {
            return;
        }
        String done;
        synchronized (this) {
            done = committed.toString();
        }
        String tail = partial;
        String full = done.isEmpty() ? tail : (tail.isEmpty() ? done : done + " " + tail);
        if (full.isEmpty()) {
            captionView.setText("Listening to device audio…");
            return;
        }
        SpannableString sp = new SpannableString(full);
        if (!tail.isEmpty() && !done.isEmpty()) {
            int from = done.length() + 1;
            if (from < sp.length()) {
                sp.setSpan(new ForegroundColorSpan(Color.rgb(125, 211, 252)),
                        from, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new StyleSpan(android.graphics.Typeface.ITALIC),
                        from, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        // Keep only the visible tail so the view stays light during long sessions.
        captionView.setText(sp.length() > 400 ? sp.subSequence(sp.length() - 400, sp.length()) : sp);
    }

    private void setHint(String text) {
        if (hintView != null) {
            hintView.setText(text == null ? "" : text);
        }
    }

    private void removeWindow() {
        if (windows != null && windowView != null) {
            try {
                windows.removeView(windowView);
            } catch (Throwable ignored) {
            }
        }
        windowView = null;
    }

    // --- lifecycle -----------------------------------------------------------

    private void stopCapture() {
        capturing = false;
        if (captureThread != null) {
            try {
                captureThread.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            captureThread = null;
        }
        if (record != null) {
            try {
                record.stop();
            } catch (Throwable ignored) {
            }
            record.release();
            record = null;
        }
        if (session != null) {
            session.cancel();
            session = null;
        }
        if (projection != null) {
            projection.stop();
            projection = null;
        }
    }

    private void fail(String message) {
        Log.w("tinyvani", "subtitles: " + message);
        ui.post(() -> {
            setHint(message);
            captionViewText(message);
        });
        stopSelf();
    }

    private void captionViewText(String s) {
        if (captionView != null) {
            captionView.setText(s);
        }
    }

    @Override
    public void onDestroy() {
        stopCapture();
        removeWindow();
        super.onDestroy();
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

    private void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    "subtitles", "Live subtitles", NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, LiveSubtitlesService.class);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "subtitles")
                : new Notification.Builder(this);
        Notification n = b
                .setSmallIcon(R.drawable.ic_tinyasr)
                .setContentTitle("TinyVani live subtitles")
                .setContentText("Capturing device audio on this device only")
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "Stop", stopPi).build())
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
