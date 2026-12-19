package org.telegram.lumaassistant;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;

/** Treats model output as untrusted data; only one small, typed proposal may be previewed. */
public final class AssistantSettingsProposal {
    private static final int MAX_CHARS = 256;

    public enum Setting {
        COMPACT_UNREAD_BADGES,
        HIDE_HOME_STORIES,
        COMPACT_CHAT_STICKERS
    }

    public record Proposal(Setting setting, boolean enabled) {}

    private AssistantSettingsProposal() {}

    public static Proposal parse(String output) {
        if (output == null || output.isEmpty() || output.length() > MAX_CHARS) return null;
        try (JsonReader json = new JsonReader(new StringReader(output))) {
            json.setStrictness(Strictness.STRICT);
            json.beginObject();
            Setting setting = null;
            Boolean enabled = null;
            while (json.hasNext()) {
                switch (json.nextName()) {
                    case "setting" -> {
                        if (setting != null || json.peek() != JsonToken.STRING) return null;
                        setting = switch (json.nextString()) {
                            case "compact_unread_badges" -> Setting.COMPACT_UNREAD_BADGES;
                            case "hide_home_stories" -> Setting.HIDE_HOME_STORIES;
                            case "compact_chat_stickers" -> Setting.COMPACT_CHAT_STICKERS;
                            default -> null;
                        };
                        if (setting == null) return null;
                    }
                    case "enabled" -> {
                        if (enabled != null || json.peek() != JsonToken.BOOLEAN) return null;
                        enabled = json.nextBoolean();
                    }
                    default -> { return null; }
                }
            }
            json.endObject();
            if (setting == null || enabled == null || json.peek() != JsonToken.END_DOCUMENT) return null;
            return new Proposal(setting, enabled);
        } catch (IOException | IllegalStateException ignored) {
            return null;
        }
    }
}
