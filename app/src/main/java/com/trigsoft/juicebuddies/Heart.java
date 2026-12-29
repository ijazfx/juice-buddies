package com.trigsoft.juicebuddies;

/** After a tip, a heart replaces the tip button for a while. Plain Java so it can be unit tested. */
final class Heart {
    private static final long SHOWN_MILLIS = 30L * 24 * 60 * 60 * 1000;

    private Heart() { }

    /** False for no tip (0), and for a date in the future after the clock was changed. */
    static boolean isShown(long tippedAt, long now) {
        return tippedAt > 0 && now >= tippedAt && now - tippedAt < SHOWN_MILLIS;
    }
}
