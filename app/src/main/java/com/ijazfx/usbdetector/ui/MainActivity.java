package com.ijazfx.usbdetector.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ijazfx.usbdetector.App;
import com.ijazfx.usbdetector.usb.UsbMonitor;

import java.util.List;

/** Connected devices plus the plug-in/unplug history. */
public final class MainActivity extends Activity {
    private final Runnable onChange = this::update;
    private UsbMonitor monitor;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        monitor = App.monitor(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        monitor.addListener(onChange);
        monitor.refresh();
    }

    @Override
    protected void onPause() {
        monitor.removeListener(onChange);
        super.onPause();
    }

    private void update() {
        render();
        UsbDevice device = monitor.takeNewlyAttached();
        if (device != null && UsbMonitor.kindOf(device) == UsbMonitor.Kind.ANDROID_READY) open(device);
    }

    private void render() {
        content.removeAllViews();
        addText("Connected devices", 20);
        List<UsbDevice> devices = monitor.devices();
        if (devices.isEmpty()) {
            addText(monitor.isAttachedToHost()
                    ? "This phone is acting as the accessory. If the other end is a phone, open the USB "
                    + "notification here and set \"USB controlled by\" to this device, or swap the cable ends."
                    : "Nothing plugged in. Connect a device with a USB-C or OTG cable.", 15);
        }
        for (UsbDevice device : devices) {
            Button button = new Button(this);
            button.setAllCaps(false);
            button.setText(UsbMonitor.describe(device) + "\n" + label(UsbMonitor.kindOf(device)));
            button.setOnClickListener(view -> open(device));
            content.addView(button);
        }
        addText("History", 20);
        for (String event : monitor.log()) addText(event, 14);
    }

    private static String label(UsbMonitor.Kind kind) {
        switch (kind) {
            case ANDROID_READY: return "Android, ready to control";
            case ANDROID_NO_DEBUGGING: return "Probably Android, USB debugging is off";
            default: return "Not an Android device";
        }
    }

    private void open(UsbDevice device) {
        if (UsbMonitor.kindOf(device) != UsbMonitor.Kind.ANDROID_READY) {
            new AlertDialog.Builder(this)
                    .setTitle(UsbMonitor.describe(device))
                    .setMessage("To see and control its apps, this must be an Android device with USB debugging on.\n\n"
                            + "On that device: Settings > About phone > tap Build number 7 times, then "
                            + "Developer options > USB debugging. Then plug it in again.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        monitor.withPermission(device, granted -> {
            if (granted && !isFinishing()) {
                startActivity(new Intent(this, DeviceActivity.class)
                        .putExtra(DeviceActivity.EXTRA_DEVICE, device.getDeviceName()));
            }
        });
    }

    private void addText(String text, int sp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setPadding(0, 12, 0, 12);
        content.addView(view);
    }
}
