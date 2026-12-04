package com.kishku7.chunksmith.worldenter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorldEnterCountdownTest {

    @Test
    public void clockStartsWhenFirstLookedAt() {
        WorldEnterCountdown countdown = new WorldEnterCountdown();
        countdown.arm();
        assertEquals(30, countdown.secondsLeft(90_000L));
        assertEquals(30, countdown.secondsLeft(90_001L));
        assertEquals(1, countdown.secondsLeft(119_999L));
        assertFalse(countdown.claimIfDue(119_999L));
        assertTrue(countdown.claimIfDue(120_000L));
        assertFalse(countdown.claimIfDue(120_001L));
        assertEquals(0, countdown.secondsLeft(120_001L));
    }

    @Test
    public void cancelledCountdownNeverFires() {
        WorldEnterCountdown countdown = new WorldEnterCountdown();
        countdown.arm();
        countdown.secondsLeft(1_000L);
        assertTrue(countdown.claim());
        assertFalse(countdown.claim());
        assertFalse(countdown.claimIfDue(500_000L));
    }

    @Test
    public void armingAgainRestartsIt() {
        WorldEnterCountdown countdown = new WorldEnterCountdown();
        countdown.arm();
        countdown.secondsLeft(1_000L);
        countdown.arm();
        assertEquals(30, countdown.secondsLeft(400_000L));
    }
}
