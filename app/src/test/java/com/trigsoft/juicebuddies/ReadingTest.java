package com.trigsoft.juicebuddies;

import static org.junit.Assert.*;

import org.junit.Test;

public class ReadingTest {
    private static final int DISCHARGING = 3;
    private static final int NOT_CHARGING = 4;

    @Test
    public void wallChargerFills() {
        Reading r = new Reading(true, false, Reading.CHARGING, 5, 4.2, 60, 25 * 60_000, 31.5);
        assertEquals("{src:'charger',dir:1,w:21.00,v:4.20,pct:60.0,mins:25,t:31.5,known:true}", r.toJson());
    }

    @Test
    public void otherPhoneCanFillOrDrain() {
        assertEquals(1, new Reading(true, true, Reading.CHARGING, 1, 4, 50, -1, 31.5).direction);
        Reading giving = new Reading(false, true, DISCHARGING, 1.2, 3.9, 50, -1, 31.5);
        assertEquals("phone", giving.source);
        assertEquals(-1, giving.direction);
        assertEquals(4.68, giving.watts, 0.001);
    }

    @Test
    public void pluggedButNotChargingIsIdle() {
        Reading r = new Reading(true, false, NOT_CHARGING, 0.4, 4.1, 80, -1, 31.5);
        assertEquals("charger", r.source);
        assertEquals(0, r.direction);
        assertEquals(0, r.watts, 0);
    }

    @Test
    public void unpluggedSleeps() {
        Reading r = new Reading(false, false, DISCHARGING, 0.4, 3.9, 50, -1, 31.5);
        assertEquals("none", r.source);
        assertEquals(0, r.watts, 0);
    }

    @Test
    public void handlesBothUnitsAndEitherSign() {
        assertTrue(Reading.provesMicroamps(-450_000));
        assertFalse(Reading.provesMicroamps(2_800));
        assertFalse(Reading.provesMicroamps(Long.MIN_VALUE));
        assertEquals(0.45, Reading.toAmps(-450_000, true), 1e-9);
        assertEquals(2.8, Reading.toAmps(2_800, false), 1e-9);
    }

    @Test
    public void missingCurrentIsMarkedUnknown() {
        assertTrue(Double.isNaN(Reading.toAmps(Long.MIN_VALUE, false)));
        assertTrue(new Reading(true, false, Reading.CHARGING, Double.NaN, 4, 50, -1, 31.5).toJson().endsWith("known:false}"));
    }
}
