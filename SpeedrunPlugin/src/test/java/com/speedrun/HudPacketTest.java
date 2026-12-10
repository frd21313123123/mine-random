package com.speedrun;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

final class HudPacketTest {
    @Test
    void inactivePacketMatchesProtocol() {
        assertEquals("0100000000000000000000000000",
                HexFormat.of().formatHex(HudPacket.INACTIVE.encode()));
    }

    @Test
    void activePacketUsesBigEndianAndUtf8ByteLengths() throws Exception {
        byte[] packet = new HudPacket(HudPacket.RUNNING, 65_005L, "block.minecraft.oak_planks", "Лунная гравитация").encode();
        try (var in = new DataInputStream(new ByteArrayInputStream(packet))) {
            assertEquals(1, in.readUnsignedByte());
            assertEquals(2, in.readUnsignedByte());
            assertEquals(65_005L, in.readLong());
            assertEquals("block.minecraft.oak_planks", readString(in));
            assertEquals("Лунная гравитация", readString(in));
            assertEquals(0, in.available());
        }
    }

    @Test
    void oversizeOptionalTextAndNegativeClockDoNotProduceInvalidPayload() throws Exception {
        byte[] packet = new HudPacket(HudPacket.PAUSED, -1, "item.minecraft.diamond", "Ж".repeat(257)).encode();
        try (var in = new DataInputStream(new ByteArrayInputStream(packet))) {
            assertEquals(1, in.readUnsignedByte());
            assertEquals(3, in.readUnsignedByte());
            assertEquals(0L, in.readLong());
            assertEquals("item.minecraft.diamond", readString(in));
            assertEquals("", readString(in));
            assertEquals(0, in.available());
        }
    }

    private static String readString(DataInputStream data) throws Exception {
        int n = data.readUnsignedShort();
        byte[] bytes = data.readNBytes(n);
        assertEquals(n, bytes.length);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
