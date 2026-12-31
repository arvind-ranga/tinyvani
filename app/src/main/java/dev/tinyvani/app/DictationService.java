package dev.tinyvani.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Foreground microphone service behind the Quick Settings tile.
 *
 * A tile has no text field to write into, so a finished dictation from here
 * lands on the clipboard (and in history); use the voice keyboard or the
 * floating toolbar when the text should go straight into the focused field.
 */
public class DictationService extends Service {

    public static final String ACTION_TOGGLE = "dev.tinyvani.app.TOGGLE";
    private static final int NOTIF_ID = 4101;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        DictationController controller = DictationController.get(this);
        controller.setOwnerService(this);
        goForeground("TinyVani — starting…");
        if (controller.isActive()) {
            controller.stop();
            QuickTileService.requestUpdate(this);
            return START_NOT_STICKY;
        }
        boolean ok = controller.start(listener);
        if (!ok) {
            stopSelf();
        }
        QuickTileService.requestUpdate(this);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        DictationController.get(this).setOwnerService(null);
        super.onDestroy();
    }

    public static void toggle(Context context) {
        Intent intent = new Intent(context, DictationService.class)
                .setAction(ACTION_TOGGLE);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    private final DictationController.Listener listener = new DictationController.Listener() {
        @Override
        public void onStarted(Profiles.Profile profile) {
            goForeground("TinyVani — listening (" + profile.name + ")");
        }

        @Override
        public void onPartial(String committed, String partial) {
            String shown = committed.isEmpty() ? partial : committed;
            if (!shown.isEmpty()) {
                goForeground("TinyVani — " + shown);
            }
        }

        @Override
        public void onFinal(String text, Profiles.Profile profile) {
            if (text != null && !text.isEmpty()) {
                TextInjector.copyToClipboard(DictationService.this, text);
            }
            QuickTileService.requestUpdate(DictationService.this);
            stopSelf();
        }

        @Override
        public void onError(String message) {
            QuickTileService.requestUpdate(DictationService.this);
            stopSelf();
        }
    };

    private void goForeground(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("dictation", "Dictation",
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Intent stop = new Intent(this, DictationService.class).setAction(ACTION_TOGGLE);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "dictation")
                : new Notification.Builder(this);
        Notification n = b
                .setSmallIcon(R.drawable.ic_tinyasr)
                .setContentTitle("TinyVani dictation")
                .setContentText(text)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "Stop", stopPi).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }
}
