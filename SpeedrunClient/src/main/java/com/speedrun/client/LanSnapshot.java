package com.speedrun.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class LanSnapshot {
    private static final List<EquipmentSlot> EXTRA = List.of(EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    static Path file(MinecraftServer server, UUID id) {
        return server.getWorldPath(LevelResource.ROOT).resolve("speedrun-recovery").resolve(id + ".nbt");
    }

    static void save(MinecraftServer server, ServerPlayer player) throws IOException {
        var inv = player.getInventory();
        var ops = RegistryOps.create(NbtOps.INSTANCE, server.registryAccess());
        var inventory = new ArrayList<ItemStack>();
        var equipment = new ArrayList<ItemStack>();
        for (int i = 0; i < inv.getContainerSize(); i++) inventory.add(inv.getItem(i).copy());
        for (var slot : EXTRA) equipment.add(player.getItemBySlot(slot).copy());

        var tag = new CompoundTag();
        tag.putInt("schema", 1);
        tag.put("inventory", ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops, inventory).getOrThrow());
        tag.put("equipment", ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops, equipment).getOrThrow());
        tag.putInt("selected", inv.getSelectedSlot());
        tag.putInt("xp_level", player.experienceLevel);
        tag.putInt("xp_total", player.totalExperience);
        tag.putFloat("xp_progress", player.experienceProgress);
        tag.putFloat("health", player.getHealth());
        tag.putInt("food", player.getFoodData().getFoodLevel());
        tag.putFloat("saturation", player.getFoodData().getSaturationLevel());
        tag.putString("mode", player.gameMode.getGameModeForPlayer().getName());

        var path = file(server, player.getUUID());
        Files.createDirectories(path.getParent());
        if (Files.exists(path)) throw new IOException("Unrestored LAN backup exists");
        var tmp = Files.createTempFile(path.getParent(), "p-", ".tmp");
        try {
            NbtIo.writeCompressed(tag, tmp);
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static void begin(ServerPlayer player) {
        player.getInventory().clearContent();
        for (var slot : EXTRA) player.setItemSlot(slot, ItemStack.EMPTY);
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.totalExperience = 0;
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5f);
    }

    static boolean restore(MinecraftServer server, ServerPlayer player) throws IOException {
        var path = file(server, player.getUUID());
        if (!Files.isRegularFile(path) || !player.isAlive()) return false;
        var tag = NbtIo.readCompressed(path, NbtAccounter.create(32L * 1024 * 1024));
        if (tag.getIntOr("schema", -1) != 1) throw new IOException("Unknown backup schema");
        var ops = RegistryOps.create(NbtOps.INSTANCE, server.registryAccess());
        var inv = player.getInventory();
        var contents = tag.read("inventory", ItemStack.OPTIONAL_CODEC.listOf(), ops).orElseThrow();
        var equipment = tag.read("equipment", ItemStack.OPTIONAL_CODEC.listOf(), ops).orElseThrow();
        if (contents.size() != inv.getContainerSize() || equipment.size() != EXTRA.size()) {
            throw new IOException("LAN backup has unexpected slot count");
        }
        player.closeContainer();
        for (int i = 0; i < contents.size(); i++) inv.setItem(i, contents.get(i));
        for (int i = 0; i < EXTRA.size(); i++) player.setItemSlot(EXTRA.get(i), equipment.get(i));
        inv.setSelectedSlot(Math.clamp(tag.getIntOr("selected", 0), 0, 8));
        player.setExperienceLevels(tag.getIntOr("xp_level", 0));
        player.experienceProgress = tag.getFloatOr("xp_progress", 0);
        player.totalExperience = tag.getIntOr("xp_total", 0);
        player.setHealth(Math.clamp(tag.getFloatOr("health", 20), 0.01f, player.getMaxHealth()));
        player.getFoodData().setFoodLevel(tag.getIntOr("food", 20));
        player.getFoodData().setSaturation(tag.getFloatOr("saturation", 5f));
        player.setGameMode(GameType.byName(tag.getStringOr("mode", "survival"), GameType.SURVIVAL));
        player.containerMenu.broadcastChanges();
        return true;
    }
}
