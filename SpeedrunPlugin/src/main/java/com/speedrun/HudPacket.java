package com.speedrun;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

record HudPacket(int phase, long elapsedMillis, String goal, String modifier) {
    static final int VERSION = 1;
    static final int IDLE = 0;
    static final int COUNTDOWN = 1;
    static final int RUNNING = 2;
    static final int PAUSED = 3;
    static final int MAX_STRING_BYTES = 512;
    static final HudPacket INACTIVE = new HudPacket(IDLE, 0, "", "");

    byte[] encode() {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                out.writeByte(VERSION);
                out.writeByte(phase);
                out.writeLong(Math.max(0, elapsedMillis));
                writeString(out, goal);
                writeString(out, modifier);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void writeString(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        // Long, server-customized labels are optional; don't split Unicode in the middle.
        if (bytes.length > MAX_STRING_BYTES) bytes = new byte[0];
        out.writeShort(bytes.length);
        out.write(bytes);
    }
}
