package com.speedrun.client;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

final class HudStateTest {
    @Test
    void acceptsPaperDataOutputStreamFormat() throws IOException {
        byte[] frame = frame(1, 2, 125_250L, utf8("block.minecraft.oak_planks"), utf8("Только хотбар"));
        assertEquals(new HudState(2, 125_250L, "block.minecraft.oak_planks", "Только хотбар"), HudState.decode(frame));
    }

    @Test
    void handlesIdleCountdownAndPaused() throws IOException {
        assertEquals(new HudState(0, 0, "", ""), HudState.decode(frame(1, 0, 0, utf8(""), utf8(""))));
        for (int phase : new int[]{1, 3}) {
            assertEquals(phase, HudState.decode(frame(1, phase, 10, utf8("item.minecraft.diamond"), utf8(""))).phase());
        }
    }

    @Test
    void acceptsFiveRouletteCardsWithoutChangingPaperWireFormat() throws IOException {
        String cards = "minecraft:paper,minecraft:oak_log,minecraft:diamond,minecraft:brick,minecraft:bow";
        HudState state = HudState.decode(frame(1, HudState.ROLLING, 350, utf8("item.minecraft.diamond"), utf8(cards)));
        assertNotNull(state);
        assertTrue(state.isRoulette());
        assertEquals(cards, state.modifier());
        assertNull(HudState.decode(frame(1, HudState.ROLLING, 3_000, utf8("item.minecraft.diamond"), utf8(cards))));
        assertNull(HudState.decode(frame(1, HudState.ROLLING, 350, utf8("item.minecraft.diamond"), utf8("minecraft:diamond"))));
    }

    @Test
    void toleratesNoInvalidFrames() throws IOException {
        byte[] valid = frame(1, 2, 0, utf8("item.minecraft.diamond"), utf8(""));
        for (int length = 0; length < valid.length; length++) {
            assertNull(HudState.decode(Arrays.copyOf(valid, length)), "truncated at " + length);
        }
        assertNull(HudState.decode(Arrays.copyOf(valid, valid.length + 1)));
        assertNull(HudState.decode(frame(2, 2, 0, utf8("item.minecraft.diamond"), utf8(""))));
        assertNull(HudState.decode(frame(1, 4, 0, utf8("item.minecraft.diamond"), utf8(""))));
        assertNull(HudState.decode(frame(1, 2, -1, utf8("item.minecraft.diamond"), utf8(""))));
        assertNull(HudState.decode(frame(1, 2, 0, utf8(""), utf8(""))));
        assertNull(HudState.decode(frame(1, 2, 0, utf8("item.minecraft.diamond"), new byte[]{(byte) 0xC0, (byte) 0xAF})));
        assertNull(HudState.decode(frame(1, 2, 0, utf8("item.minecraft.diamond"), utf8("x".repeat(513)))));
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] frame(int version, int phase, long elapsed, byte[] target, byte[] modifier) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(version);
            out.writeByte(phase);
            out.writeLong(elapsed);
            out.writeShort(target.length);
            out.write(target);
            out.writeShort(modifier.length);
            out.write(modifier);
        }
        return bytes.toByteArray();
    }
}
