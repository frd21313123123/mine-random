package com.speedrun;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** Presentation only. No packet can start, pause or otherwise change a round. */
final class HudBridge {
    private static final String HELLO = "speedrun:hud_hello";
    private static final String STATE = "speedrun:hud_state";

    private final JavaPlugin plugin;
    private final Function<Player, HudPacket> status;
    private final Map<UUID, Integer> lastPhase = new HashMap<>();
    private BukkitTask task;

    HudBridge(JavaPlugin plugin, Function<Player, HudPacket> status) {
        this.plugin = plugin;
        this.status = status;
    }

    void open() {
        var messenger = plugin.getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(plugin, STATE);
        messenger.registerIncomingPluginChannel(plugin, HELLO, this::onHello);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 0L, 10L);
    }

    private void onHello(String channel, Player player, byte[] payload) {
        if (!HELLO.equals(channel) || payload.length != 1
                || Byte.toUnsignedInt(payload[0]) != HudPacket.VERSION) return;
        // Put once; repeats do not force additional outbound packets or affect the game.
        lastPhase.putIfAbsent(player.getUniqueId(), -1);
    }

    private void tick() {
        var iterator = lastPhase.entrySet().iterator();
        while (iterator.hasNext()) {
            var client = iterator.next();
            Player player = Bukkit.getPlayer(client.getKey());
            if (player == null || !player.isOnline()) {
                iterator.remove();
                continue;
            }
            if (!player.getListeningPluginChannels().contains(STATE)) continue;
            HudPacket packet = status.apply(player);
            if (packet.phase() == HudPacket.IDLE && client.getValue() == HudPacket.IDLE) continue;
            player.sendPluginMessage(plugin, STATE, packet.encode());
            client.setValue(packet.phase());
        }
    }

    void disconnect(UUID player) {
        lastPhase.remove(player);
    }

    void close() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        lastPhase.clear();
        var messenger = plugin.getServer().getMessenger();
        messenger.unregisterIncomingPluginChannel(plugin, HELLO);
        messenger.unregisterOutgoingPluginChannel(plugin, STATE);
    }
}
