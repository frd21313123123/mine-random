package com.speedrun.client;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

final class HudNetworking {
    private HudNetworking() {}

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(HelloPayload.TYPE, HelloPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("speedrun", path);
    }

    record HelloPayload() implements CustomPacketPayload {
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

    record StatePayload(HudState state) implements CustomPacketPayload {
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
