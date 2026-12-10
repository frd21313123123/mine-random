package com.speedrun.client;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Tracks which negotiated LAN connections need an explicit clear at the end of a round. */
final class LanHudAudience {
    private static final HudState CLEAR = new HudState(HudState.INACTIVE, 0, "", "");
    private final Set<UUID> shown = new HashSet<>();

    HudState next(UUID player, boolean canReceive, HudState active) {
        if (!canReceive) return null;
        if (active == null) return shown.remove(player) ? CLEAR : null;
        shown.add(player);
        return active;
    }

    void disconnect(UUID player) {
        shown.remove(player);
    }
}
