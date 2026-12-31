package dev.tinyvani.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * Home/lock-screen quick-record widget: tap toggles dictation via the
 * foreground dictation service (result lands on the clipboard + history,
 * same as the Quick Settings tile).
 */
public class TinyVaniWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_TOGGLE = "dev.tinyvani.app.WIDGET_TOGGLE";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int id : widgetIds) {
            manager.updateAppWidget(id, views(context));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_TOGGLE.equals(intent.getAction())) {
            DictationService.toggle(context);
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, TinyVaniWidgetProvider.class));
            if (ids.length > 0) {
                manager.updateAppWidget(ids, views(context));
            }
        }
    }

    private RemoteViews views(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_recorder);
        boolean active = DictationController.get(context).isActive();
        views.setTextViewText(R.id.widgetLabel,
                context.getString(active ? R.string.widget_listening : R.string.widget_label));
        Intent toggle = new Intent(context, TinyVaniWidgetProvider.class)
                .setAction(ACTION_TOGGLE);
        PendingIntent pi = PendingIntent.getBroadcast(context, 7, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widgetRoot, pi);
        return views;
    }
}
