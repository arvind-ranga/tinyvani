package dev.tinyvani.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;

/**
 * One-tap "send to Telegram" for a transcript (and for the recorded audio),
 * falling back to the system share sheet when Telegram is not installed.
 * Package ids: org.telegram.messenger (Play) and org.telegram.messenger.web.
 */
public final class TelegramShare {

    private static final String[] TELEGRAM_PACKAGES = {
            "org.telegram.messenger",
            "org.telegram.messenger.web",
    };

    private TelegramShare() {
    }

    public static boolean isTelegramInstalled(Context context) {
        return telegramComponent(context) != null;
    }

    public static void shareText(Context context, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        send.putExtra(Intent.EXTRA_SUBJECT, "TinyVani transcript");
        ComponentName tg = telegramComponent(context);
        if (tg != null) {
            send.setComponent(tg);
            send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(send);
                return;
            } catch (Throwable ignored) {
                // fall through to the chooser
            }
        }
        send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(Intent.createChooser(send,
                context.getString(R.string.share_transcript)));
    }

    public static void shareAudio(Context context, File audio) {
        Uri uri = ShareFiles.shareUri(context, audio);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("audio/*");
        send.putExtra(Intent.EXTRA_SUBJECT, audio.getName());
        if (uri != null) {
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ComponentName tg = telegramComponent(context);
        if (tg != null && uri != null) {
            send.setComponent(tg);
            try {
                context.startActivity(send);
                return;
            } catch (Throwable ignored) {
                send.setComponent(null);
            }
        }
        Intent chooser = Intent.createChooser(send, context.getString(R.string.share_audio));
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(chooser);
        } catch (Throwable t) {
            Toast.makeText(context, "No app can receive this file", Toast.LENGTH_LONG).show();
        }
    }

    private static ComponentName telegramComponent(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent probe = new Intent(Intent.ACTION_SEND);
        probe.setType("text/plain");
        for (String pkg : TELEGRAM_PACKAGES) {
            probe.setPackage(pkg);
            android.content.pm.ResolveInfo ri = pm.resolveActivity(probe, 0);
            if (ri != null && ri.activityInfo != null) {
                return new ComponentName(pkg, ri.activityInfo.name);
            }
        }
        return null;
    }
}
