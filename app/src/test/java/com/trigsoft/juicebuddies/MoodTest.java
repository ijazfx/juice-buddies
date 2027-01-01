package com.trigsoft.juicebuddies;

import static org.junit.Assert.*;

import org.junit.Test;

public class MoodTest {
    @Test
    public void faceFollowsTheLevel() {
        assertEquals(Mood.Face.SAD, new Mood(20, 0).face);
        assertEquals(Mood.Face.SMILE, new Mood(21, 0).face);
        assertEquals(Mood.Face.SMILE, new Mood(94.4, 0).face);
        assertEquals(Mood.Face.GRIN, new Mood(94.5, 0).face);
    }

    @Test
    public void chargingCheersUpALowBuddy() {
        assertEquals(Mood.Face.SMILE, new Mood(5, 1).face);
        assertEquals(Mood.Face.SAD, new Mood(5, -1).face); // being drained is not charging
    }

    @Test
    public void redrawsOnlyForAVisibleChange() {
        Mood mood = new Mood(50.1, 1);
        assertTrue(mood.looksLike(new Mood(50.4, 1)));
        assertFalse(mood.looksLike(new Mood(51, 1)));
        assertFalse(mood.looksLike(new Mood(50.1, 0)));
        assertFalse(mood.looksLike(null));
    }
}
