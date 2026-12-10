package com.speedrun;

import io.papermc.paper.event.entity.EntityPortalReadyEvent;
import net.kyori.adventure.util.TriState;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPortalEnterEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

final class RoundWorlds {
    private final JavaPlugin plugin;
    private final String run = "run_" + UUID.randomUUID().toString().replace("-", "");
    private final long seed = java.util.concurrent.ThreadLocalRandom.current().nextLong();
    private final Map<World.Environment, World> dimensions = new EnumMap<>(World.Environment.class);
    private final Set<UUID> endTransfers = new HashSet<>();
    private boolean closing;

    RoundWorlds(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    World create() {
        for (World.Environment dimension : List.of(World.Environment.NORMAL, World.Environment.NETHER, World.Environment.THE_END)) {
            String name = run + "_" + dimension.name().toLowerCase(Locale.ROOT);
            WorldCreator creator = WorldCreator.ofKey(new NamespacedKey(plugin, name))
                    .environment(dimension).seed(seed).generateStructures(true).keepSpawnLoaded(TriState.FALSE);
            if (Bukkit.getWorld(creator.key()) != null) throw new IllegalStateException("Duplicate round world key");
            World world = creator.createWorld();
            if (world == null) throw new IllegalStateException("Could not create " + name);
            dimensions.put(dimension, world);
            world.setAutoSave(false);
        }
        return dimensions.get(World.Environment.NORMAL);
    }

    boolean contains(World world) {
        return dimensions.containsValue(world);
    }

    private World counterpart(World source, PortalType type) {
        if (type == PortalType.NETHER) {
            return dimensions.get(source.getEnvironment() == World.Environment.NETHER
                    ? World.Environment.NORMAL : World.Environment.NETHER);
        }
        return dimensions.get(source.getEnvironment() == World.Environment.THE_END
                ? World.Environment.NORMAL : World.Environment.THE_END);
    }

    void routeNether(EntityPortalReadyEvent event) {
        World source = event.getEntity().getWorld();
        if (!contains(source)) return;
        event.setTargetWorld(closing ? null : counterpart(source, PortalType.NETHER));
    }

    void routeEnd(EntityPortalEnterEvent event) {
        if (event.getPortalType() != PortalType.ENDER || !contains(event.getEntity().getWorld())) return;
        // Intercept before vanilla can select the global End or build a platform there.
        event.setCancelled(true);
        if (closing || !(event.getEntity() instanceof Player player)
                || !endTransfers.add(player.getUniqueId())) return;
        World source = player.getWorld();
        Bukkit.getScheduler().runTask(plugin, () -> {
            endTransfers.remove(player.getUniqueId());
            if (closing || !player.isOnline() || player.isDead() || player.getWorld() != source) return;
            World target = counterpart(source, PortalType.ENDER);
            if (target == null) return;
            Location arrival;
            if (target.getEnvironment() == World.Environment.THE_END) {
                for (int x = 98; x <= 102; x++) {
                    for (int z = -2; z <= 2; z++) {
                        target.getBlockAt(x, 49, z).setType(Material.OBSIDIAN, false);
                        for (int y = 50; y <= 52; y++) target.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                }
                arrival = new Location(target, 100.5, 50, 0.5);
            } else {
                Location bed = player.getRespawnLocation();
                arrival = bed != null && bed.getWorld() == target ? bed : target.getSpawnLocation();
            }
            player.setPortalCooldown(60);
            player.teleport(arrival, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
        });
    }

    void close() {
        closing = true;
        if (Bukkit.isTickingWorlds() && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, this::close);
            return;
        }
        for (World world : List.copyOf(dimensions.values())) {
            if (!world.getPlayers().isEmpty()) {
                // A dead/disconnected player may still be awaiting restoration. Never evict or erase them here.
                if (plugin.isEnabled()) Bukkit.getScheduler().runTaskLater(plugin, this::close, 100L);
                return;
            }
        }
        for (World world : List.copyOf(dimensions.values())) {
            Path folder = world.getWorldFolder().toPath();
            if (Bukkit.unloadWorld(world, false)) {
                dimensions.remove(world.getEnvironment());
                deleteOwnedFolder(folder, world.getKey());
            } else {
                plugin.getLogger().warning("Could not unload disposable world " + world.getKey());
            }
        }
    }

    private void deleteOwnedFolder(Path folder, NamespacedKey key) {
        try {
            Path container = Bukkit.getWorldContainer().toPath().toRealPath();
            if (!Files.isDirectory(folder) || Files.isSymbolicLink(folder)) return;
            Path real = folder.toRealPath();
            // The UUID and namespace must match this instance; never touch a world root or unrelated path.
            if (!real.startsWith(container) || real.equals(container)
                    || !key.getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT))
                    || !key.getKey().startsWith(run + "_") || !real.getFileName().toString().equals(key.getKey())) {
                plugin.getLogger().warning("Kept disposable world files at " + folder + " (ownership path not recognized)");
                return;
            }
            try (var paths = Files.walk(real)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not remove disposable world files: " + e.getMessage());
        }
    }
}
