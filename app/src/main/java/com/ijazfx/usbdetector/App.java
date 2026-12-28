package com.ijazfx.usbdetector;

import android.app.Application;
import android.content.Context;

import com.ijazfx.usbdetector.usb.UsbMonitor;

public final class App extends Application {
    private UsbMonitor monitor;

    @Override
    public void onCreate() {
        super.onCreate();
        monitor = new UsbMonitor(this);
        monitor.start();
    }

    public static UsbMonitor monitor(Context context) {
        return ((App) context.getApplicationContext()).monitor;
    }
}
