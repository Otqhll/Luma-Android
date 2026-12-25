package org.telegram.messenger.forkgram;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;

/** A versioned appearance profile containing only scalar settings. */
final class ProfileJsonEnvelope {
    static final int VERSION = 1;
    // The full v1 export is under 2.5k chars even pretty-printed.
    static final int MAX_CHARS = 4096;

    private final JsonObject values = new JsonObject();
    private int skippedFields;

    int skippedFields() {
        return skippedFields;
    }

    void put(String key, int value) {
        if (key != null) values.addProperty(key, value);
    }

    void put(String key, boolean value) {
        if (key != null) values.addProperty(key, value);
    }

    boolean has(String key) {
        return key != null && values.has(key);
    }

    /** Both envelopes use the same validated scalar schema. Keep missing legacy fields unchanged. */
    boolean copySetting(ProfileJsonEnvelope source, String key) {
        if (!has(key) || !source.has(key) || values.get(key).equals(source.values.get(key))) return false;
        values.add(key, source.values.get(key));
        return true;
    }

    private Integer readInt(String key) {
        if (key == null) return null;
        JsonElement element = values.get(key);
        if (!(element instanceof JsonPrimitive value) || !value.isNumber()) return null;
        Number num = value.getAsNumber();
        if (num instanceof Integer || num instanceof Short || num instanceof Byte) {
            return num.intValue();
        }
        if (num instanceof Long) {
            long l = num.longValue();
            return l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE ? (int) l : null;
        }
        double d = num.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || Math.rint(d) != d
                || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            return null;
        }
        return (int) d;
    }

    int optInt(String key, int fallback) {
        Integer value = readInt(key);
        return value != null ? value : fallback;
    }

    boolean optBoolean(String key, boolean fallback) {
        if (key == null) return fallback;
        JsonElement element = values.get(key);
        if (!(element instanceof JsonPrimitive value) || !value.isBoolean()) return fallback;
        return value.getAsBoolean();
    }

    boolean intInRange(String key, int min, int max) {
        Integer value = readInt(key);
        return value != null && value >= min && value <= max;
    }

    String serialize() {
        return values.toString();
    }

    static boolean isTooLong(CharSequence raw) {
        return raw != null && raw.length() > MAX_CHARS;
    }

    static boolean isBlank(CharSequence raw) {
        if (raw == null) return true;
        // Don't copy or walk an oversized paste just to show a hint.
        if (isTooLong(raw)) return false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c != '\uFEFF' && !Character.isWhitespace(c) && !Character.isSpaceChar(c)) return false;
        }
        return true;
    }

    /** The exporter supplies the field schema so added settings are validated without a second field list. */
    static ProfileJsonEnvelope read(CharSequence raw, ProfileJsonEnvelope schema) {
        if (raw == null || schema == null || isTooLong(raw)) return null;
        String snapshot = raw.toString();
        if (isTooLong(snapshot)) return null;
        try (JsonReader in = new JsonReader(new StringReader(snapshot))) {
            in.setStrictness(Strictness.STRICT);
            if (in.peek() != JsonToken.BEGIN_OBJECT) return null;
            ProfileJsonEnvelope result = new ProfileJsonEnvelope();
            HashSet<String> seen = new HashSet<>();
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (!seen.add(key)) return null;
                JsonToken token = in.peek();
                JsonElement expectedElement = schema.values.get(key);
                JsonPrimitive expected = expectedElement instanceof JsonPrimitive ? (JsonPrimitive) expectedElement : null;
                if (expected == null) {
                    // Ignore unknown scalar fields for compatibility, but keep the profile flat.
                    if (token == JsonToken.BEGIN_OBJECT || token == JsonToken.BEGIN_ARRAY) return null;
                    in.skipValue();
                    result.skippedFields++;
                } else if (expected.isBoolean() && token == JsonToken.BOOLEAN) {
                    result.put(key, in.nextBoolean());
                } else if (expected.isNumber() && token == JsonToken.NUMBER) {
                    result.put(key, Integer.parseInt(in.nextString()));
                } else {
                    return null;
                }
            }
            in.endObject();
            return in.peek() == JsonToken.END_DOCUMENT ? result : null;
        } catch (IOException | IllegalStateException | NumberFormatException ignored) {
            // Parser errors may include the pasted text. Keep it out of diagnostics.
            return null;
        }
    }
}
