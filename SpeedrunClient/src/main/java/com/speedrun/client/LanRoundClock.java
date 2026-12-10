package com.speedrun.client;

final class LanRoundClock {
    private int countdownTicks;
    private boolean running;
    private boolean paused;
    private long started;
    private long pausedAt;

    LanRoundClock(int countdownTicks) {
        this.countdownTicks = countdownTicks;
    }

    boolean tick(long now) {
        if (running || paused || --countdownTicks > 0) return false;
        running = true;
        started = now;
        return true;
    }

    void pause(long now) {
        if (!paused) {
            pausedAt = now;
            paused = true;
        }
    }

    void resume(long now) {
        if (!paused) return;
        if (running) started += now - pausedAt;
        paused = false;
    }

    int phase() {
        return paused ? HudState.PAUSED : running ? HudState.RUNNING : HudState.COUNTDOWN;
    }

    long elapsed(long now) {
        return running ? Math.max(0, ((paused ? pausedAt : now) - started) / 1_000_000L) : 0;
    }

    int countdownSeconds() {
        return Math.max(0, (countdownTicks + 19) / 20);
    }
}
