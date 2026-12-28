package com.trigsoft.juicebuddies;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.usb.UsbManager;
import android.os.BatteryManager;
import android.os.Build;

/** Reads battery and USB state. Needs no permission. */
final class PowerMeter {
    private static final String ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE";
    private static final String KEY_MICROAMPS = "microamps";

    private final Context context;
    private final BatteryManager battery;
    private final UsbManager usb;
    private final SharedPreferences prefs;

    PowerMeter(Context context) {
        this.context = context.getApplicationContext();
        battery = context.getSystemService(BatteryManager.class);
        usb = context.getSystemService(UsbManager.class);
        prefs = context.getSharedPreferences("meter", Context.MODE_PRIVATE);
    }

    Reading read() {
        Intent state = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (state == null) state = new Intent();
        boolean plugged = state.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        int status = state.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        double percent = 100.0 * state.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
                / Math.max(1, state.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        double volts = state.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        if (volts > 100) volts /= 1000; // normally millivolts
        if (volts <= 0) volts = 3.85;

        long raw = battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        boolean microamps = prefs.getBoolean(KEY_MICROAMPS, false);
        if (!microamps && Reading.provesMicroamps(raw)) {
            microamps = true;
            prefs.edit().putBoolean(KEY_MICROAMPS, true).apply();
        }
        long msToFull = Build.VERSION.SDK_INT >= 28 ? battery.computeChargeTimeRemaining() : -1;
        return new Reading(plugged, usbDevicePresent(), status,
                Reading.toAmps(raw, microamps), volts, percent, msToFull,
                state.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0); // tenths of a degree
    }

    /** True for a device plugged into us, or a phone or computer that we are plugged into. */
    private boolean usbDevicePresent() {
        if (usb != null && !usb.getDeviceList().isEmpty()) return true;
        Intent state = context.registerReceiver(null, new IntentFilter(ACTION_USB_STATE));
        return state != null && (state.getBooleanExtra("connected", false)
                || state.getBooleanExtra("host_connected", false));
    }
}
