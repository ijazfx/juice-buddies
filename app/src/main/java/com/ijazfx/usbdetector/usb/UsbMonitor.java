package com.ijazfx.usbdetector.usb;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Tracks attached USB devices for the life of the process. Main thread only. */
public final class UsbMonitor {
    public enum Kind { ANDROID_READY, ANDROID_NO_DEBUGGING, OTHER }

    private static final String ACTION_PERMISSION = "com.ijazfx.usbdetector.USB_PERMISSION";
    private static final String ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE";
    private static final int MAX_LOG = 100;

    private final Context context;
    private final UsbManager manager;
    private final Map<String, UsbDevice> devices = new LinkedHashMap<>();
    private final Map<String, Consumer<Boolean>> permissionCallbacks = new HashMap<>();
    private final List<String> log = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private UsbDevice newlyAttached;
    private Boolean attachedToHost;

    public UsbMonitor(Context context) {
        this.context = context.getApplicationContext();
        this.manager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
    }

    public void start() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        filter.addAction(ACTION_USB_STATE);
        filter.addAction(ACTION_PERMISSION);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ignored, Intent intent) {
                handle(intent);
            }
        };
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
        refresh();
    }

    private void handle(Intent intent) {
        String action = intent.getAction();
        if (ACTION_PERMISSION.equals(action)) {
            UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (device == null) return;
            Consumer<Boolean> callback = permissionCallbacks.remove(device.getDeviceName());
            if (callback != null) callback.accept(manager.hasPermission(device));
        } else if (ACTION_USB_STATE.equals(action)) {
            boolean connected = intent.getBooleanExtra("connected", false);
            if (attachedToHost == null ? connected : attachedToHost != connected) {
                addLog(connected ? "This phone was plugged into a USB host" : "This phone was unplugged from its USB host");
            }
            attachedToHost = connected;
            notifyListeners();
        } else {
            refresh();
        }
    }

    /** Diffs against the system's device list, so duplicate or missed broadcasts are harmless. */
    public void refresh() {
        Map<String, UsbDevice> current = manager.getDeviceList();
        for (UsbDevice old : new ArrayList<>(devices.values())) {
            if (!old.equals(current.get(old.getDeviceName()))) {
                devices.remove(old.getDeviceName());
                permissionCallbacks.remove(old.getDeviceName());
                if (old.equals(newlyAttached)) newlyAttached = null;
                addLog("Unplugged: " + describe(old));
            }
        }
        for (UsbDevice device : current.values()) {
            if (devices.put(device.getDeviceName(), device) == null) {
                newlyAttached = device;
                addLog("Plugged in: " + describe(device));
            }
        }
        notifyListeners();
    }

    /** Returns the latest plugged-in device once, so it is auto-opened only once. */
    public UsbDevice takeNewlyAttached() {
        UsbDevice device = newlyAttached;
        newlyAttached = null;
        return device;
    }

    public void withPermission(UsbDevice device, Consumer<Boolean> callback) {
        if (manager.hasPermission(device)) {
            callback.accept(true);
            return;
        }
        permissionCallbacks.put(device.getDeviceName(), callback);
        // Mutable because UsbManager adds the result extras; explicit package keeps it safe.
        int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        Intent intent = new Intent(ACTION_PERMISSION).setPackage(context.getPackageName());
        manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, intent, flags));
    }

    public static Kind kindOf(UsbDevice device) {
        if (UsbAdbTransport.findAdbInterface(device) != null) return Kind.ANDROID_READY;
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface candidate = device.getInterface(i);
            // MTP/PTP file transfer: a phone, or occasionally a camera
            if ((candidate.getInterfaceClass() == UsbConstants.USB_CLASS_STILL_IMAGE
                    && !"Apple Inc.".equals(device.getManufacturerName()))
                    || "MTP".equals(candidate.getName())) {
                return Kind.ANDROID_NO_DEBUGGING;
            }
        }
        return Kind.OTHER;
    }

    public static String describe(UsbDevice device) {
        String maker = device.getManufacturerName();
        String product = device.getProductName();
        String name = ((maker == null ? "" : maker.trim()) + " " + (product == null ? "" : product.trim())).trim();
        String id = String.format("%04x:%04x", device.getVendorId(), device.getProductId());
        return name.isEmpty() ? "USB device " + id : name + " (" + id + ")";
    }

    private void addLog(String event) {
        log.add(0, DateFormat.getTimeInstance().format(new Date()) + "  " + event);
        if (log.size() > MAX_LOG) log.remove(log.size() - 1);
    }

    public UsbManager manager() { return manager; }
    public List<UsbDevice> devices() { return new ArrayList<>(devices.values()); }
    public UsbDevice find(String deviceName) { return devices.get(deviceName); }
    public List<String> log() { return log; }
    public boolean isAttachedToHost() { return Boolean.TRUE.equals(attachedToHost); }
    public void addListener(Runnable listener) { listeners.add(listener); }
    public void removeListener(Runnable listener) { listeners.remove(listener); }

    private void notifyListeners() {
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
    }
}
