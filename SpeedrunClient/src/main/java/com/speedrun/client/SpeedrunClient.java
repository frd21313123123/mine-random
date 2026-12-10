package com.speedrun.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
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
    private List<Component> lines = List.of();

    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.serverboundPlay().register(HelloPayload.TYPE, HelloPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
        // Fabric announces this registered receiver to the server when PLAY starts.
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
            if (sentHello && context.client().getConnection() == connection && payload.state() != null) {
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
        long seconds = state.elapsedMillis() / 1000;
        String timer = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        List<Component> display = new ArrayList<>(3);
        display.add(switch (state.phase()) {
            case HudState.COUNTDOWN -> Component.translatable("hud.speedrun.countdown");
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
        lines = List.of();
    }

    private void render(GuiGraphicsExtractor graphics) {
        if (lines.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() != connection) return;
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

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("speedrun", path);
    }

    private record HelloPayload() implements CustomPacketPayload {
        static final Type<HelloPayload> TYPE = new Type<>(id("hud_hello"));
        static final StreamCodec<RegistryFriendlyByteBuf, HelloPayload> CODEC = new StreamCodec<>() {
            @Override
            public HelloPayload decode(RegistryFriendlyByteBuf buf) {
                if (buf.readableBytes() != 1 || buf.readUnsignedByte() != HudState.VERSION) {
                    throw new IllegalArgumentException("Invalid HUD hello");
                }
                return new HelloPayload();
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, HelloPayload payload) {
                buf.writeByte(HudState.VERSION);
            }
        };

        @Override
        public Type<HelloPayload> type() {
            return TYPE;
        }
    }

    private record StatePayload(HudState state) implements CustomPacketPayload {
        static final Type<StatePayload> TYPE = new Type<>(id("hud_state"));
        static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = new StreamCodec<>() {
            @Override
            public StatePayload decode(RegistryFriendlyByteBuf buf) {
                int length = buf.readableBytes();
                if (length > HudState.MAX_PAYLOAD_BYTES) {
                    buf.skipBytes(length);
                    return new StatePayload(null);
                }
                byte[] payload = new byte[length];
                buf.readBytes(payload);
                return new StatePayload(HudState.decode(payload));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, StatePayload payload) {
                HudState state = payload.state();
                if (state == null) throw new IllegalArgumentException("Cannot send invalid HUD state");
                buf.writeByte(HudState.VERSION).writeByte(state.phase()).writeLong(state.elapsedMillis());
                writeString(buf, state.targetKey());
                writeString(buf, state.modifier());
            }
        };

        private static void writeString(RegistryFriendlyByteBuf buf, String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > 512) throw new IllegalArgumentException("HUD text is too long");
            buf.writeShort(bytes.length).writeBytes(bytes);
        }

        @Override
        public Type<StatePayload> type() {
            return TYPE;
        }
    }
}
