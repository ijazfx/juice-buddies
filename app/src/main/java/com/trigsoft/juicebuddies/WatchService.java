package com.trigsoft.juicebuddies;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.usb.UsbManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

/** Stays alive to notice a cable, because Android no longer wakes closed apps for that. */
public final class WatchService extends Service {
    private static final String CHANNEL = "watch";
    private static final String KEY_STOPPED = "stopped";
    private static final String ACTION_STOP = "com.trigsoft.juicebuddies.STOP";

    private final BroadcastReceiver plugReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Settings.canDrawOverlays(context) || inCall()) return;
            startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    };

    /** Starts watching, unless the user stopped it and has not opened the app since. */
    static void resume(Context context) {
        if (!prefs(context).getBoolean(KEY_STOPPED, false)) start(context);
    }

    static void start(Context context) {
        prefs(context).edit().putBoolean(KEY_STOPPED, false).apply();
        try {
            context.startForegroundService(new Intent(context, WatchService.class));
        } catch (RuntimeException e) { // Android refuses this at times, such as in battery saver
            Log.w("JuiceBuddies", "Cannot watch for a cable right now", e);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("watch", MODE_PRIVATE);
    }

    /** Never cover a phone or video call. */
    private boolean inCall() {
        int mode = getSystemService(AudioManager.class).getMode();
        return mode != AudioManager.MODE_NORMAL;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(plugReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(plugReceiver, filter);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(1, notification());
        } catch (RuntimeException e) { // a restart in the background can be refused; opening the app starts it again
            Log.w("JuiceBuddies", "Cannot keep watching", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            prefs(this).edit().putBoolean(KEY_STOPPED, true).apply();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private Notification notification() {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Watching for a cable",
                NotificationManager.IMPORTANCE_MIN);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WatchService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Waiting for a cable")
                .setContentText("Your buddy wakes up when you plug something in")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop until I open the app", stop).build())
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(plugReceiver);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
