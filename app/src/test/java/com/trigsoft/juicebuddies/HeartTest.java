package com.trigsoft.juicebuddies;

import static org.junit.Assert.*;

import org.junit.Test;

public class HeartTest {
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final long TIPPED = 1_800_000_000_000L;

    @Test
    public void showsForThirtyDays() {
        assertTrue(Heart.isShown(TIPPED, TIPPED));
        assertTrue(Heart.isShown(TIPPED, TIPPED + 30 * DAY - 1));
        assertFalse(Heart.isShown(TIPPED, TIPPED + 30 * DAY));
    }

    @Test
    public void hiddenWithoutATipOrWhenTheClockMovedBack() {
        assertFalse(Heart.isShown(0, TIPPED));
        assertFalse(Heart.isShown(TIPPED, TIPPED - DAY));
    }
}
