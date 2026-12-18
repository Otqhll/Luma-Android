package org.telegram.messenger.forkgram;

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
        values.addProperty(key, value);
    }

    void put(String key, boolean value) {
        values.addProperty(key, value);
    }

    boolean has(String key) {
        return values.has(key);
    }

    int optInt(String key, int fallback) {
        JsonPrimitive value = values.getAsJsonPrimitive(key);
        return value != null ? value.getAsInt() : fallback;
    }

    boolean optBoolean(String key, boolean fallback) {
        JsonPrimitive value = values.getAsJsonPrimitive(key);
        return value != null ? value.getAsBoolean() : fallback;
    }

    boolean intInRange(String key, int min, int max) {
        JsonPrimitive value = values.getAsJsonPrimitive(key);
        return value != null && value.getAsInt() >= min && value.getAsInt() <= max;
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
        if (raw == null || isTooLong(raw)) return null;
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
                JsonPrimitive expected = schema.values.getAsJsonPrimitive(key);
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
