package com.trigsoft.juicebuddies;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.RemoteViews;

/** The buddy on the home screen, with the battery level. Tapping it opens the app. */
public final class BuddyWidget extends AppWidgetProvider {
    private static final int PIXELS = 360; // sharp on a 2x2 widget, and small enough to send to the launcher

    /** Also called after a restart or an app update. */
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        WidgetJob.schedule(context);
        refresh(context);
    }

    @Override
    public void onDisabled(Context context) {
        WidgetJob.cancel(context);
    }

    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return; // a device without widgets
        ComponentName widget = new ComponentName(context, BuddyWidget.class);
        if (manager.getAppWidgetIds(widget).length == 0) return;
        Reading reading = new PowerMeter(context).read();
        try {
            manager.updateAppWidget(widget, views(context, new Mood(reading.percent, reading.direction)));
        } catch (RuntimeException e) { // a launcher problem must not take the app down
            Log.w("JuiceBuddies", "Cannot refresh the widget", e);
        }
    }

    static RemoteViews views(Context context, Mood mood) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setImageViewBitmap(R.id.buddy,
                new BuddyPainter(context.getResources().getFont(R.font.digits)).paint(mood, PIXELS));
        views.setContentDescription(R.id.buddy, context.getString(
                mood.charging ? R.string.widget_level_charging : R.string.widget_level, mood.percent));
        views.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 2,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return views;
    }
}
