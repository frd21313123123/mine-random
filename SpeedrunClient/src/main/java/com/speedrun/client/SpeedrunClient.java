package com.speedrun.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import com.speedrun.client.HudNetworking.HelloPayload;
import com.speedrun.client.HudNetworking.StatePayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SpeedrunClient implements ClientModInitializer {
    private static final long TIMEOUT_NANOS = 5_000_000_000L;
    private static final int PANEL_FILL = 0xD91B2333;
    private static final int TEXT_COLOR = 0xFFF2F6FF;
    private ClientPacketListener connection;
    private boolean sentHello;
    private HudState lastState;
    private long receivedAt;
    private long frameStarted;
    private List<ItemStack> cards = List.of();
    private List<Component> lines = List.of();

    @Override
    public void onInitializeClient() {
        // Fabric announces this registered receiver to the server when PLAY starts.
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
            if (connection != null && context.client().getConnection() == connection && payload.state() != null) {
                accept(payload.state());
            }
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            reset();
            connection = handler;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (connection == handler) reset();
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("hud"), this::render);
    }

    private void onTick(Minecraft client) {
        // JOIN fires before Fabric's initial channel advertisement, so send only on a later
        // client tick, after both registrations have been queued in connection order.
        if (connection != null && client.getConnection() == connection && !sentHello
                && ClientPlayNetworking.canSend(HelloPayload.TYPE)) {
            sentHello = true;
            ClientPlayNetworking.send(new HelloPayload());
        }
        if (lastState != null && System.nanoTime() - receivedAt >= TIMEOUT_NANOS) clearHud();
    }

    private void accept(HudState state) {
        receivedAt = System.nanoTime();
        if (state.phase() == HudState.INACTIVE) {
            clearHud();
            return;
        }
        if (state.equals(lastState)) return;
        lastState = state;
        if (state.isRoulette()) {
            frameStarted = receivedAt;
            cards = java.util.Arrays.stream(state.modifier().split(",", -1)).map(Identifier::tryParse)
                    .map(id -> id == null ? null : BuiltInRegistries.ITEM.getValue(id))
                    .map(item -> item == null ? ItemStack.EMPTY : new ItemStack(item)).toList();
            lines = List.of();
            return;
        }
        cards = List.of();
        long seconds = state.elapsedMillis() / 1000;
        String timer = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        List<Component> display = new ArrayList<>(3);
        display.add(switch (state.phase()) {
            case HudState.COUNTDOWN -> seconds > 0
                    ? Component.translatable("hud.speedrun.countdown_seconds", seconds)
                    : Component.translatable("hud.speedrun.countdown");
            case HudState.PAUSED -> Component.translatable("hud.speedrun.paused", timer);
            default -> Component.translatable("hud.speedrun.running", timer);
        });
        display.add(Component.translatable("hud.speedrun.target", Component.translatable(state.targetKey())));
        if (!state.modifier().isBlank()) display.add(Component.literal(state.modifier()));
        lines = List.copyOf(display);
    }

    private void reset() {
        connection = null;
        sentHello = false;
        clearHud();
    }

    private void clearHud() {
        lastState = null;
        cards = List.of();
        lines = List.of();
    }

    private void render(GuiGraphicsExtractor graphics) {
        if (lastState == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() != connection) return;
        if (lastState.isRoulette()) {
            renderRoulette(graphics, client);
            return;
        }
        if (lines.isEmpty()) return;
        int maxWidth = client.getWindow().getGuiScaledWidth() - 34;
        if (maxWidth < 40) return;
        int longest = lines.stream().mapToInt(client.font::width).max().orElse(0);
        int width = Math.min(maxWidth, longest);
        int height = lines.size() * 12 + 10;
        graphics.fill(8, 8, 23 + width, 8 + height, PANEL_FILL);
        int accent = lastState.phase() == HudState.PAUSED ? 0xFFFFC46B : 0xFF72E0BF;
        graphics.fill(8, 8, 11, 8 + height, accent);
        int y = 14;
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            if (client.font.width(line) > width) {
                line = Component.literal(client.font.plainSubstrByWidth(line.getString(), width - client.font.width("…")) + "…");
            }
            graphics.text(client.font, line, 16, y, i == 0 ? accent : TEXT_COLOR, true);
            y += 12;
        }
    }

    private void renderRoulette(GuiGraphicsExtractor graphics, Minecraft client) {
        if (cards.size() != 5) return;
        int screenWidth = client.getWindow().getGuiScaledWidth();
        int halfWidth = Math.min(98, (screenWidth - 16) / 2);
        if (halfWidth < 44) return;
        int center = screenWidth / 2;
        int left = center - halfWidth;
        int right = center + halfWidth;
        int y = Math.max(12, client.getWindow().getGuiScaledHeight() / 4 - 24);
        int color = switch (lastState.phase()) {
            case HudState.REVEALED -> 0xFFFFCF64;
            case HudState.ROULETTE_PAUSED -> 0xFFFFA86A;
            default -> 0xFF72E0BF;
        };
        String title = switch (lastState.phase()) {
            case HudState.REVEALED -> "hud.speedrun.roulette_reveal";
            case HudState.ROULETTE_PAUSED -> "hud.speedrun.roulette_paused";
            default -> "hud.speedrun.roulette_spin";
        };
        graphics.fill(left, y, right, y + 71, PANEL_FILL);
        graphics.fill(left, y, right, y + 2, color);
        graphics.centeredText(client.font, Component.translatable(title), center, y + 8, color);
        int reelHalfWidth = Math.min(48, halfWidth - 8);
        graphics.fill(center - reelHalfWidth, y + 22, center + reelHalfWidth, y + 52, 0xF5101928);
        graphics.fill(center - 14, y + 22, center + 14, y + 52, 0xFF394852);
        graphics.fill(center - 14, y + 22, center + 14, y + 23, color);
        graphics.fill(center - 14, y + 51, center + 14, y + 52, color);

        int spacing = 33;
        int offset = 0;
        if (lastState.phase() == HudState.ROLLING && lastState.elapsedMillis() > 0) {
            double progress = Math.clamp((System.nanoTime() - frameStarted)
                    / (lastState.elapsedMillis() * 1_000_000.0), 0.0, 1.0);
            offset = (int) Math.round(progress * spacing);
        }
        graphics.enableScissor(center - reelHalfWidth, y + 22, center + reelHalfWidth, y + 52);
        for (int i = 0; i < cards.size(); i++) {
            int x = center + (i - 2) * spacing - offset;
            graphics.fill(x - 12, y + 25, x + 12, y + 49,
                    lastState.phase() == HudState.REVEALED && i == 2 ? 0xFF5C492C : 0xFF223046);
            graphics.item(cards.get(i), x - 8, y + 29);
        }
        graphics.disableScissor();

        Component name = Component.translatable(lastState.targetKey());
        if (client.font.width(name) > 2 * halfWidth - 14) {
            name = Component.literal(client.font.plainSubstrByWidth(name.getString(), 2 * halfWidth - 26) + "…");
        }
        graphics.centeredText(client.font, name, center, y + 58, TEXT_COLOR);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("speedrun", path);
    }

}
