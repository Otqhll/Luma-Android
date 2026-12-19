package org.telegram.lumaassistant;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Set;

/** Versioned, account-bound local receipt. Does not read or store assistant chats. */
final class AssistantUndoJournal {
    private static final int MAX_CHARS = 32_768;
    private static final String VERSION = "1";
    private static final Set<String> NUMBERS = Set.of("settingsTransparency", "wallpaper", "homeBlur",
            "homeTransparency", "homeGlass", "chatBlur", "chatGlass", "chatTransparency");
    private static final Set<String> BOOLEANS = Set.of("hideDock", "wallpaperZoom", "folderCarousel", "autoHideBars");

    record State(JsonObject profile, JsonObject local) {}
    record Entry(State before, State after) {}

    private AssistantUndoJournal() {}

    static String encode(long userId, State before, State after) {
        if (userId <= 0 || !validPair(before, after)) return null;
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.addProperty("user", Long.toString(userId));
        root.add("before", stateJson(before));
        root.add("after", stateJson(after));
        String text = root.toString();
        return text.length() <= MAX_CHARS ? text : null;
    }

    static Entry decode(long userId, String text) {
        if (userId <= 0 || text == null || text.isEmpty() || text.length() > MAX_CHARS) return null;
        try {
            JsonObject root = object(JsonParser.parseString(text));
            if (root == null || root.size() != 4 || !VERSION.equals(string(root.get("version")))
                    || !Long.toString(userId).equals(string(root.get("user")))) return null;
            State before = fromJson(root.get("before"));
            State after = fromJson(root.get("after"));
            return validPair(before, after) ? new Entry(before, after) : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static Entry restoreIfCurrent(long userId, String text, State current) {
        Entry entry = decode(userId, text);
        return entry != null && entry.after.equals(current) ? entry : null;
    }

    private static JsonObject stateJson(State s) {
        JsonObject o = new JsonObject();
        o.add("profile", s.profile);
        o.add("local", s.local);
        return o;
    }

    private static State fromJson(JsonElement e) {
        JsonObject o = object(e);
        if (o == null || o.size() != 2) return null;
        return new State(object(o.get("profile")), object(o.get("local")));
    }

    private static boolean validPair(State a, State b) {
        if (!valid(a) || !valid(b) || a.equals(b) || !a.profile.keySet().equals(b.profile.keySet())) return false;
        // A stored predecessor must use the same schema and value types as the current snapshot.
        for (String key : a.profile.keySet()) {
            var av = a.profile.getAsJsonPrimitive(key);
            var bv = b.profile.getAsJsonPrimitive(key);
            if (av.isBoolean() != bv.isBoolean() || av.isNumber() != bv.isNumber()) return false;
        }
        return true;
    }

    private static boolean valid(State state) {
        if (state == null || state.profile == null || state.local == null || state.profile.isEmpty()
                || state.profile.size() > 300 || state.local.size() > 200) return false;
        for (JsonElement value : state.profile.asMap().values()) {
            if (!value.isJsonPrimitive() || value.getAsJsonPrimitive().isString()) return false;
        }
        if (!state.local.keySet().containsAll(NUMBERS) || !state.local.keySet().containsAll(BOOLEANS)) return false;
        for (var entry : state.local.asMap().entrySet()) {
            JsonElement value = entry.getValue();
            if (!value.isJsonPrimitive()) return false;
            if (NUMBERS.contains(entry.getKey())) {
                if (!value.getAsJsonPrimitive().isNumber()
                        || !value.getAsString().matches("-?[0-9]{1,9}")) return false;
            } else if (!value.getAsJsonPrimitive().isBoolean()) return false;
        }
        return true;
    }

    private static JsonObject object(JsonElement e) {
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    private static String string(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }
}
