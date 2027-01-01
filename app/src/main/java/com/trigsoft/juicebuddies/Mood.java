package com.trigsoft.juicebuddies;

/** How the buddy on the home screen looks. Plain Java so it can be unit tested. */
final class Mood {
    enum Face { SAD, SMILE, GRIN }

    private static final int LOW = 20;
    private static final int NEARLY_FULL = 95;

    final int percent;
    final boolean charging;
    final Face face;

    Mood(double percent, int direction) {
        this.percent = (int) Math.round(percent); // the same rounding as the page
        charging = direction > 0;
        if (this.percent >= NEARLY_FULL) face = Face.GRIN;
        else face = this.percent <= LOW && !charging ? Face.SAD : Face.SMILE;
    }

    boolean looksLike(Mood other) {
        return other != null && percent == other.percent && charging == other.charging;
    }
}
