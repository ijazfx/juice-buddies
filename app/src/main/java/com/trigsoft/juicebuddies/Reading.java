package com.trigsoft.juicebuddies;

import java.util.Locale;

/** What the screen shows: who is drinking, and how fast. Plain Java so it can be unit tested. */
final class Reading {
    // Values of BatteryManager.EXTRA_STATUS
    static final int CHARGING = 2;
    static final int FULL = 5;

    final String source;    // none, charger or phone
    final int direction;    // 1 filling, -1 giving, 0 idle
    final double watts;
    final double volts;
    final double percent;
    final long minutesToFull; // 0 when unknown
    final boolean currentKnown;
    final double celsius;       // 0 when unknown

    /**
     * @param plugged  power is coming in (BatteryManager.EXTRA_PLUGGED is not 0)
     * @param usbData  something is talking to us over USB, so it is a device and not a plain charger
     * @param amps     size of the battery current, or NaN when the phone does not report it
     */
    Reading(boolean plugged, boolean usbData, int status, double amps, double volts, double percent, long msToFull,
            double celsius) {
        source = usbData ? "phone" : plugged ? "charger" : "none";
        if (plugged) direction = status == CHARGING || status == FULL ? 1 : 0;
        else direction = usbData ? -1 : 0;
        currentKnown = !Double.isNaN(amps);
        // While plugged in but not charging, the battery current is not coming through the straw.
        watts = direction == 0 || !currentKnown ? 0 : Math.min(amps * volts, 400);
        this.volts = volts;
        this.percent = Math.max(0, Math.min(100, percent));
        this.celsius = celsius;
        minutesToFull = msToFull > 0 ? Math.max(1, msToFull / 60_000) : 0;
    }

    String toJson() {
        return String.format(Locale.ROOT,
                "{src:'%s',dir:%d,w:%.2f,v:%.2f,pct:%.1f,mins:%d,t:%.1f,known:%b}",
                source, direction, watts, volts, percent, minutesToFull, celsius, currentKnown);
    }

    /**
     * Android documents CURRENT_NOW in microamps, but some phones return milliamps. With the screen on a
     * phone draws well over 20 mA, so any reading above 20,000 proves it uses microamps.
     */
    static boolean provesMicroamps(long raw) {
        return raw != Long.MIN_VALUE && Math.abs(raw) > 20_000;
    }

    /** The sign is dropped because phones disagree on it; direction comes from the plug state. */
    static double toAmps(long raw, boolean microamps) {
        if (raw == Long.MIN_VALUE || raw == Integer.MIN_VALUE || raw == 0) return Double.NaN;
        return Math.abs(raw) / (microamps ? 1_000_000.0 : 1_000.0);
    }
}
