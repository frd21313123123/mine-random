package com.speedrun.shared;

import java.util.List;
import java.util.function.Function;

public final class HudProtocol {
    public static final int VERSION = 1;
    public static final int IDLE = 0;
    public static final int COUNTDOWN = 1;
    public static final int RUNNING = 2;
    public static final int PAUSED = 3;
    public static final int ROLLING = 4;
    public static final int REVEALED = 5;
    public static final int ROULETTE_PAUSED = 6;
    public static final int DEFAULT_COUNTDOWN_SECONDS = 10;

    public static final List<String> RANDOM_GOAL_IDS = List.of(
            "minecraft:diamond", "minecraft:shears", "minecraft:compass", "minecraft:clock",
            "minecraft:pumpkin_pie", "minecraft:cake", "minecraft:saddle", "minecraft:book",
            "minecraft:brick", "minecraft:paper", "minecraft:bowl", "minecraft:flower_pot",
            "minecraft:anvil", "minecraft:shield", "minecraft:glass_bottle", "minecraft:bucket",
            "minecraft:lantern", "minecraft:spyglass", "minecraft:fermented_spider_eye", "minecraft:painting",
            "minecraft:item_frame", "minecraft:lapis_lazuli", "minecraft:map", "minecraft:golden_apple",
            "minecraft:rabbit_stew", "minecraft:copper_ingot", "minecraft:campfire", "minecraft:redstone_torch",
            "minecraft:bread", "minecraft:arrow");

    private HudProtocol() {}

    public record ReelFrame(int phase, long frameMillis, String targetKey, String cards) {}

    public static <T> ReelFrame reel(Roulette<T> roulette, boolean paused,
            Function<T, String> itemId, Function<T, String> translation) {
        int phase = paused ? ROULETTE_PAUSED : roulette.revealed() ? REVEALED : ROLLING;
        return new ReelFrame(phase, roulette.frameMillis(), translation.apply(roulette.center()),
                String.join(",", roulette.cards().stream().map(itemId).toList()));
    }
}
