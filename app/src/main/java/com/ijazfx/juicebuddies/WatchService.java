package com.ijazfx.juicebuddies;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

/** Stays alive to notice a cable, because Android no longer wakes closed apps for that. */
public final class WatchService extends Service {
    private static final String CHANNEL = "watch";
    private static final String ACTION_STOP = "com.ijazfx.juicebuddies.STOP";

    private final BroadcastReceiver plugReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Settings.canDrawOverlays(context)) return;
            startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    };

    static void start(Context context) {
        context.startForegroundService(new Intent(context, WatchService.class));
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
        startForeground(1, notification());
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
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
