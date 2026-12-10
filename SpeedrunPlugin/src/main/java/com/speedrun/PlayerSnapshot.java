package com.speedrun;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

record PlayerSnapshot(Location location, Location respawn, GameMode mode, ItemStack[] inventory, int held,
                      int level, float exp, int totalExp, double health, int food,
                      float saturation, float exhaustion, int fireTicks, int air,
                      boolean allowFlight, boolean flying, List<PotionEffect> effects,
                      String header, String footer) {
    static PlayerSnapshot capture(Player p) {
        ItemStack[] contents = Arrays.stream(p.getInventory().getContents())
                .map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
        return new PlayerSnapshot(p.getLocation(), p.getRespawnLocation(), p.getGameMode(), contents,
                p.getInventory().getHeldItemSlot(), p.getLevel(), p.getExp(), p.getTotalExperience(),
                p.getHealth(), p.getFoodLevel(), p.getSaturation(), p.getExhaustion(),
                p.getFireTicks(), p.getRemainingAir(), p.getAllowFlight(), p.isFlying(),
                List.copyOf(p.getActivePotionEffects()), p.getPlayerListHeader(), p.getPlayerListFooter());
    }

    static File file(File folder, UUID id) {
        return new File(new File(folder, "recovery"), id + ".yml");
    }

    void save(File folder, UUID id) throws IOException {
        File destination = file(folder, id);
        Files.createDirectories(destination.getParentFile().toPath());
        if (destination.exists()) throw new IOException("An unrestored player backup already exists");
        var tmp = Files.createTempFile(destination.getParentFile().toPath(), "snapshot-", ".tmp");
        try {
            YamlConfiguration y = new YamlConfiguration();
            y.set("schema", 1);
            y.set("location", location);
            y.set("mode", mode.name());
            y.set("respawn", respawn);
            y.set("inventory", Arrays.asList(inventory));
            y.set("held", held);
            y.set("level", level);
            y.set("exp", exp);
            y.set("total-exp", totalExp);
            y.set("health", health);
            y.set("food", food);
            y.set("saturation", saturation);
            y.set("exhaustion", exhaustion);
            y.set("fire", fireTicks);
            y.set("air", air);
            y.set("allow-flight", allowFlight);
            y.set("flying", flying);
            y.set("effects", effects);
            y.set("header", header);
            y.set("footer", footer);
            y.save(tmp.toFile());
            Files.move(tmp, destination.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static PlayerSnapshot load(File folder, UUID id) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file(folder, id));
            List<?> contents = y.getList("inventory");
            List<?> savedEffects = y.getList("effects");
            Location location = y.getLocation("location");
            if (y.getInt("schema") != 1 || location == null || contents == null || savedEffects == null) {
                throw new IOException("Incomplete player backup");
            }
            return new PlayerSnapshot(location, y.getLocation("respawn"), GameMode.valueOf(y.getString("mode")),
                    contents.stream().map(ItemStack.class::cast).toArray(ItemStack[]::new), y.getInt("held"),
                    y.getInt("level"), (float) y.getDouble("exp"), y.getInt("total-exp"),
                    y.getDouble("health"), y.getInt("food"), (float) y.getDouble("saturation"),
                    (float) y.getDouble("exhaustion"), y.getInt("fire"), y.getInt("air"),
                    y.getBoolean("allow-flight"), y.getBoolean("flying"),
                    savedEffects.stream().map(PotionEffect.class::cast).toList(),
                    y.getString("header"), y.getString("footer"));
        } catch (org.bukkit.configuration.InvalidConfigurationException | RuntimeException e) {
            throw new IOException("Unreadable player backup", e);
        }
    }

    void restore(Player p) {
        p.closeInventory();
        if (location.getWorld() == null || !p.teleport(location)) {
            throw new IllegalStateException("Could not return player to saved location");
        }
        p.setGameMode(mode);
        p.setRespawnLocation(respawn, true);
        p.getInventory().setContents(inventory);
        p.getInventory().setHeldItemSlot(held);
        p.setTotalExperience(totalExp);
        p.setLevel(level);
        p.setExp(exp);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        effects.forEach(p::addPotionEffect);
        p.setHealth(Math.max(0.01, Math.min(health, p.getAttribute(Attribute.MAX_HEALTH).getValue())));
        p.setFoodLevel(food);
        p.setSaturation(saturation);
        p.setExhaustion(exhaustion);
        p.setFireTicks(fireTicks);
        p.setRemainingAir(air);
        p.setFallDistance(0);
        p.setAllowFlight(allowFlight);
        p.setFlying(allowFlight && flying);
        p.setPlayerListHeaderFooter(header == null ? "" : header, footer == null ? "" : footer);
    }
}
