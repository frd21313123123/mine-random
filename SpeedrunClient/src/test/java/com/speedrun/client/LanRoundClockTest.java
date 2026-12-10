package com.speedrun.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class LanRoundClockTest {
    private static long sec(long n) { return n * 1_000_000_000L; }

    @Test
    void countdownStartsExactlyOnce() {
        var clock = new LanRoundClock(2);
        assertEquals(HudState.COUNTDOWN, clock.phase());
        assertFalse(clock.tick(sec(1)));
        assertTrue(clock.tick(sec(2)));
        assertEquals(HudState.RUNNING, clock.phase());
        assertFalse(clock.tick(sec(3)));
        assertEquals(1000, clock.elapsed(sec(3)));
    }

    @Test
    void pauseDuringCountdownDoesNotAdvanceIt() {
        var clock = new LanRoundClock(2);
        clock.pause(sec(1));
        assertEquals(HudState.PAUSED, clock.phase());
        for (int i = 0; i < 10; i++) assertFalse(clock.tick(sec(2 + i)));
        assertEquals(0, clock.elapsed(sec(30)));
        clock.resume(sec(31));
        assertFalse(clock.tick(sec(32)));
        assertTrue(clock.tick(sec(33)));
        assertEquals(1000, clock.elapsed(sec(34)));
    }

    @Test
    void elapsedExcludesPausedTime() {
        var clock = new LanRoundClock(1);
        assertTrue(clock.tick(sec(10)));
        clock.pause(sec(13));
        assertEquals(3000, clock.elapsed(sec(20)));
        clock.resume(sec(22));
        assertEquals(4000, clock.elapsed(sec(23)));
    }
}
