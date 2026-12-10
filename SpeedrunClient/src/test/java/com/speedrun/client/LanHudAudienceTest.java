package com.speedrun.client;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LanHudAudienceTest {
    private static final String GOAL = "block.minecraft.oak_log";
    private static final HudState COUNTDOWN = new HudState(HudState.COUNTDOWN, 9_000, GOAL, "");
    private static final HudState RUNNING = new HudState(HudState.RUNNING, 17_000, GOAL, "");
    private static final HudState PAUSED = new HudState(HudState.PAUSED, 17_000, GOAL, "");

    @Test
    void moddedHostAndLateGuestGetSameStateWithoutHelloOrRunnerMembership() {
        var hud = new LanHudAudience();
        var host = UUID.randomUUID();
        var guest = UUID.randomUUID();
        assertSame(COUNTDOWN, hud.next(host, true, COUNTDOWN));
        assertNull(hud.next(guest, false, RUNNING));
        assertSame(RUNNING, hud.next(guest, true, RUNNING));
        assertSame(PAUSED, hud.next(host, true, PAUSED));
        assertSame(PAUSED, hud.next(guest, true, PAUSED));
        assertSame(RUNNING, hud.next(guest, true, RUNNING));
    }

    @Test
    void vanillaGuestNeverReceivesPacketsAndModdedGuestIsClearedOnce() {
        var hud = new LanHudAudience();
        var modded = UUID.randomUUID();
        var vanilla = UUID.randomUUID();
        assertNull(hud.next(modded, true, null));
        assertNull(hud.next(vanilla, false, RUNNING));
        assertSame(RUNNING, hud.next(modded, true, RUNNING));
        assertEquals(HudState.INACTIVE, hud.next(modded, true, null).phase());
        assertNull(hud.next(modded, true, null));
        assertNull(hud.next(vanilla, false, null));
    }

    @Test
    void reconnectHasNoStaleStateAndCanReceiveNewRound() {
        var hud = new LanHudAudience();
        var guest = UUID.randomUUID();
        assertSame(RUNNING, hud.next(guest, true, RUNNING));
        hud.disconnect(guest);
        assertNull(hud.next(guest, true, null));
        assertSame(COUNTDOWN, hud.next(guest, true, COUNTDOWN));
    }
}
