package com.speedrun.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

record HudState(int phase, long elapsedMillis, String targetKey, String modifier) {
    static final int VERSION = 1;
    static final int INACTIVE = 0;
    static final int COUNTDOWN = 1;
    static final int RUNNING = 2;
    static final int PAUSED = 3;
    private static final int MAX_STRING_BYTES = 512;
    private static final int HEADER_BYTES = 14;
    static final int MAX_PAYLOAD_BYTES = HEADER_BYTES + 2 * MAX_STRING_BYTES;
    private static final Pattern TRANSLATION_KEY = Pattern.compile("[a-z0-9._:/-]+");

    static HudState decode(byte[] payload) {
        if (payload.length < HEADER_BYTES || payload.length > MAX_PAYLOAD_BYTES) return null;
        ByteBuffer data = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN);
        int version = Byte.toUnsignedInt(data.get());
        int phase = Byte.toUnsignedInt(data.get());
        long elapsedMillis = data.getLong();
        if (version != VERSION || phase > PAUSED || elapsedMillis < 0) return null;
        try {
            String targetKey = readString(data);
            String modifier = readString(data);
            if (data.hasRemaining() || (phase != INACTIVE && !TRANSLATION_KEY.matcher(targetKey).matches())) return null;
            return new HudState(phase, elapsedMillis, targetKey, modifier);
        } catch (IllegalArgumentException | CharacterCodingException malformed) {
            return null;
        }
    }

    private static String readString(ByteBuffer data) throws CharacterCodingException {
        if (data.remaining() < Short.BYTES) throw new IllegalArgumentException("Missing string length");
        int length = Short.toUnsignedInt(data.getShort());
        if (length > MAX_STRING_BYTES || length > data.remaining()) throw new IllegalArgumentException("Invalid string length");
        ByteBuffer bytes = data.slice(data.position(), length);
        data.position(data.position() + length);
        return StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
    }
}
