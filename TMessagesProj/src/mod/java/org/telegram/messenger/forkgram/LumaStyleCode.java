package org.telegram.messenger.forkgram;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Compact, single-line, checksummed style code (LUMA1:...) safe for chat messages and bios. */
public final class LumaStyleCode {
    public static final String PREFIX = "LUMA1:";
    public static final int MAX_CODE_CHARS = ProfileJsonEnvelope.MAX_CHARS;
    private static final int MAX_DECOMPRESSED_BYTES = 16384;
    private static final int HEADER_BYTES = 4;
    private static final char[] ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();
    private static final byte[] DECODE_TABLE = buildDecodeTable();

    private LumaStyleCode() {}

    private static byte[] buildDecodeTable() {
        byte[] table = new byte[128];
        Arrays.fill(table, (byte) -1);
        for (int i = 0; i < ALPHABET.length; i++) {
            table[ALPHABET[i]] = (byte) i;
        }
        return table;
    }

    /** Checks prefix without copying oversized input. */
    public static boolean isStyleCode(CharSequence raw) {
        if (raw == null || raw.length() > MAX_CODE_CHARS) return false;
        int start = 0;
        int len = raw.length();
        while (start < len && isTrimChar(raw.charAt(start))) start++;
        if (len - start < PREFIX.length()) return false;
        for (int i = 0; i < PREFIX.length(); i++) {
            if (raw.charAt(start + i) != PREFIX.charAt(i)) return false;
        }
        return true;
    }

    private static boolean isTrimChar(char c) {
        return c == '\uFEFF' || Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /** Encodes a flat JSON profile into a compact LUMA1 code with CRC32 integrity check. */
    public static String encode(String json) {
        if (json == null || json.isEmpty()) return null;
        byte[] raw;
        try {
            ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(json));
            raw = new byte[encoded.remaining()];
            encoded.get(raw);
        } catch (CharacterCodingException ignored) {
            return null;
        }
        if (raw.length > MAX_DECOMPRESSED_BYTES) return null;

        CRC32 crc = new CRC32();
        crc.update(raw);
        long checksum = crc.getValue();

        byte[] compressed = deflate(raw);
        byte[] packet = new byte[HEADER_BYTES + compressed.length];
        packet[0] = (byte) ((checksum >>> 24) & 0xFF);
        packet[1] = (byte) ((checksum >>> 16) & 0xFF);
        packet[2] = (byte) ((checksum >>> 8) & 0xFF);
        packet[3] = (byte) (checksum & 0xFF);
        System.arraycopy(compressed, 0, packet, HEADER_BYTES, compressed.length);

        String code = PREFIX + encodeBase64Url(packet);
        return code.length() <= MAX_CODE_CHARS ? code : null;
    }

    /** Decodes and verifies a LUMA1 code back to UTF-8 JSON, or returns null if malformed or corrupted. */
    public static String decode(CharSequence raw) {
        if (!isStyleCode(raw)) return null;
        int start = 0;
        int end = raw.length();
        while (start < end && isTrimChar(raw.charAt(start))) start++;
        while (end > start && isTrimChar(raw.charAt(end - 1))) end--;
        if (end - start <= PREFIX.length()) return null;
        String payload = raw.subSequence(start + PREFIX.length(), end).toString();
        byte[] packet = decodeBase64Url(payload);
        if (packet == null || packet.length <= HEADER_BYTES) return null;

        long expectedCrc = ((packet[0] & 0xFFL) << 24)
                | ((packet[1] & 0xFFL) << 16)
                | ((packet[2] & 0xFFL) << 8)
                | (packet[3] & 0xFFL);

        byte[] inflated = inflate(packet, HEADER_BYTES, packet.length - HEADER_BYTES);
        if (inflated == null || inflated.length == 0) return null;

        CRC32 crc = new CRC32();
        crc.update(inflated);
        if (crc.getValue() != expectedCrc) return null;

        String json;
        try {
            json = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(inflated))
                    .toString();
        } catch (CharacterCodingException ignored) {
            return null;
        }
        return json.length() <= ProfileJsonEnvelope.MAX_CHARS ? json : null;
    }

    private static byte[] deflate(byte[] input) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        try {
            deflater.setInput(input);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length / 2));
            byte[] buf = new byte[256];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n > 0) out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] inflate(byte[] input, int offset, int length) {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(input, offset, length);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(MAX_DECOMPRESSED_BYTES, length * 4));
            byte[] buf = new byte[256];
            int total = 0;
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) return null;
                    continue;
                }
                total += n;
                if (total > MAX_DECOMPRESSED_BYTES) return null;
                out.write(buf, 0, n);
            }
            return inflater.getRemaining() == 0 ? out.toByteArray() : null;
        } catch (DataFormatException ignored) {
            return null;
        } finally {
            inflater.end();
        }
    }

    static String encodeBase64Url(byte[] data) {
        if (data == null) return null;
        StringBuilder sb = new StringBuilder((data.length * 4 + 2) / 3);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int has1 = i < data.length ? 1 : 0;
            int b1 = has1 == 1 ? data[i++] & 0xFF : 0;
            int has2 = i < data.length ? 1 : 0;
            int b2 = has2 == 1 ? data[i++] & 0xFF : 0;
            int triple = (b0 << 16) | (b1 << 8) | b2;
            sb.append(ALPHABET[(triple >>> 18) & 0x3F]);
            sb.append(ALPHABET[(triple >>> 12) & 0x3F]);
            if (has1 == 1) sb.append(ALPHABET[(triple >>> 6) & 0x3F]);
            if (has2 == 1) sb.append(ALPHABET[triple & 0x3F]);
        }
        return sb.toString();
    }

    static byte[] decodeBase64Url(String text) {
        if (text == null) return null;
        int len = text.length();
        int rem = len % 4;
        if (rem == 1 || len == 0) return null;
        int outLen = (len / 4) * 3 + (rem == 2 ? 1 : rem == 3 ? 2 : 0);
        byte[] out = new byte[outLen];
        int i = 0, o = 0;
        while (i < len) {
            int c0 = decodeChar(text.charAt(i++));
            int c1 = decodeChar(text.charAt(i++));
            int c2 = i < len ? decodeChar(text.charAt(i++)) : -2;
            int c3 = i < len ? decodeChar(text.charAt(i++)) : -2;
            if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null;
            // Reject non-canonical non-zero padding bits so decoding is strictly bijective.
            if (c2 == -2 && (c1 & 0x0F) != 0) return null;
            if (c3 == -2 && c2 >= 0 && (c2 & 0x03) != 0) return null;
            int v2 = c2 == -2 ? 0 : c2;
            int v3 = c3 == -2 ? 0 : c3;
            int triple = (c0 << 18) | (c1 << 12) | (v2 << 6) | v3;
            out[o++] = (byte) ((triple >>> 16) & 0xFF);
            if (c2 != -2) out[o++] = (byte) ((triple >>> 8) & 0xFF);
            if (c3 != -2) out[o++] = (byte) (triple & 0xFF);
        }
        return out;
    }

    private static int decodeChar(char c) {
        return c < 128 ? DECODE_TABLE[c] : -1;
    }
}
