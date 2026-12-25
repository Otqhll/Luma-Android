package org.telegram.lumaassistant;

import com.google.gson.JsonObject;

import org.junit.Test;
import org.telegram.lumastyle.StyleCatalog;

import static org.junit.Assert.*;
import static org.telegram.lumaassistant.AssistantSettingsProposal.parse;

public class AssistantSettingsProposalTest {
    @Test public void decodesMultiSettingRequestsWithoutCoercion() {
        JsonObject patch = parse("{\"settingsTransparency\":100,\"lumaMotion\":true,"
                + "\"hide_home_stories\":false,\"accent\":\"#01feb0\",\"preset\":7,\"bubbleRad\":26}");
        assertNotNull(patch);
        assertEquals(6, patch.size());
        assertEquals(100, patch.get("settingsTransparency").getAsInt());
        assertEquals(0xff01feb0, patch.get("accent").getAsInt());
        assertFalse(patch.get("hide_home_stories").getAsBoolean());
        assertTrue(patch.get("lumaMotion").getAsBoolean());
    }

    @Test public void galleryAndAssistantSkipTheSavedManualProfileId() {
        assertEquals(-1, StyleCatalog.indexOf(8));
        assertEquals(-1, StyleCatalog.indexOf(-1));
        assertEquals(-1, StyleCatalog.indexOf(13));
        for (int i = 0; i <= 11; i++) {
            int id = parse("{\"preset\":" + i + "}").get("preset").getAsInt();
            assertEquals(i < 8 ? i : i + 1, id);
            assertEquals(i, StyleCatalog.indexOf(id));
        }
        assertEquals(StyleCatalog.PRISM_NOIR, parse("{\"preset\":9}").get("preset").getAsInt());
        assertEquals(StyleCatalog.SILK_EDITORIAL, parse("{\"preset\":10}").get("preset").getAsInt());
        assertEquals(StyleCatalog.CRYSTAL_HALO, parse("{\"preset\":11}").get("preset").getAsInt());
    }

    @Test public void acceptsAuraAndMotionButRejectsConflictingAccents() {
        JsonObject patch = parse("{\"preset\":8,\"motionStyle\":2,\"lumaMotion\":true,\"systemAccent\":true,\"tonalCards\":true}");
        assertEquals(StyleCatalog.AURA, patch.get("preset").getAsInt());
        assertEquals(2, patch.get("motionStyle").getAsInt());
        assertNull(parse("{\"systemAccent\":true,\"accent\":\"#235699\"}"));
        assertNotNull(parse("{\"accent\":\"#235699\",\"systemAccent\":false}"));
        assertNull(parse("{\"motionStyle\":3}"));
    }

    @Test public void badgeStyleCanKeepSystemAccentAndRejectsInvalidColors() {
        JsonObject patch = parse("""
                {"badgeCompact":true,"badgeColor":"#234567","systemAccent":true}
                """);
        assertEquals(0xff234567, patch.get("badgeColor").getAsInt());
        assertTrue(patch.get("badgeCompact").getAsBoolean());
        assertNull(parse("{\"badgeColor\":123}"));
        assertNull(parse("{\"badgeColor\":\"#bad\"}"));
        assertNull(parse("{\"badgeCompact\":0}"));
    }

    @Test public void rejectsEntireBatchOnUnknownKeysOrBadValues() {
        for (String invalid : new String[] {
                "\"user_id\":12", "\"privacy\":true", "\"password\":true", "\"v\":1",
                "\"worker_endpoint\":true", "\"personal_hide_home_stories\":true", "\"lumaMotion\":false",
                "\"wpSpeed\":201", "\"preset\":12", "\"bubbleRad\":3", "\"settingsTransparency\":101",
                "\"settingsTransparency\":-1", "\"settingsTransparency\":1.0", "\"uiSpeed\":1e2",
                "\"hide_home_stories\":null", "\"hide_home_stories\":1", "\"hide_home_stories\":\"true\"",
                "\"accent\":\"#112233ff\"", "\"accent\":\"bad\"", "\"confirm_calls\":false",
                "\"no_link_previews\":false", "\"confirm_sticker\":false", "\"confirm_gif\":false",
                "\"contact_phone_share_unchecked\":false", "\"wpSpring\":{}", "\"chatGlass\":[]"
        }) assertNull(invalid, parse("{\"lumaMotion\":true," + invalid + "}"));
    }

    @Test public void rejectsNonJsonAndTruncatedOrOversizedResponses() {
        for (String invalid : new String[]{null, "", "{}", "[]", "true", "{", "{\"mode\":1", "{mode:1}",
                "{\"mode\":1}{}", "{\"mode\":1} //extra", "text: {\"mode\":1}",
                " ".repeat(4096) + "{\"mode\":1}"}) assertNull(invalid, parse(invalid));
    }

    @Test public void allListedKeysHaveAValidValueAndPromptFitsOneMessage() {
        String prompt = AssistantSettingsProposal.SYSTEM_PROMPT;
        assertTrue(prompt.length() + " chars", prompt.length() <= 4000);
        String[] parts = prompt.split("Booleans: ")[1].split("\\. Other keys: ");
        for (String key : parts[0].split(" ")) {
            assertNotNull(key, parse("{\"" + key + "\":true}"));
            assertNotNull(key, parse("{\"" + key + "\":false}"));
        }
        for (String entry : parts[1].split(" ")) {
            String[] pair = entry.split("=");
            String key = pair[0], spec = pair[1];
            if (spec.equals("true")) {
                assertNotNull(key, parse("{\"" + key + "\":true}"));
                assertNull(key, parse("{\"" + key + "\":false}"));
            } else if (spec.equals("#RRGGBB")) {
                assertNotNull(parse("{\"accent\":\"#000000\"}"));
            } else {
                String[] limits = spec.split("\\.\\.");
                int min = limits.length == 2 ? Integer.parseInt(limits[0]) : 0;
                int max = limits.length == 2 ? Integer.parseInt(limits[1]) : spec.split("/").length - 1;
                assertNotNull(key, parse("{\"" + key + "\":" + min + "}"));
                assertNotNull(key, parse("{\"" + key + "\":" + max + "}"));
                assertNull(key, parse("{\"" + key + "\":" + (min - 1) + "}"));
                assertNull(key, parse("{\"" + key + "\":" + (max + 1) + "}"));
            }
        }
    }

    @Test public void rejectsRemovedOrUnimplementedPersonalOptionKeys() {
        for (String legacy : new String[]{
                "compact_unread_badges", "compact_chat_stickers", "home_downloads_shortcut",
                "home_archive_shortcut", "block_double_tap", "block_next_swipe",
                "keep_chat_awake", "remove_one_recent_emoji", "fast_notifications", "no_link_previews"
        }) {
            assertNull(legacy, parse("{\"" + legacy + "\":true}"));
            assertFalse(legacy, AssistantSettingsProposal.SYSTEM_PROMPT.contains(legacy));
        }
    }

    @Test public void rejectsDuplicateKeysNonFiniteNumbersAndContradictionsAtBoundaries() {
        assertNull(parse("{\"lumaMotion\":true,\"lumaMotion\":false}"));
        assertNull(parse("{\"settingsTransparency\":01}"));
        assertNull(parse("{\"settingsTransparency\":NaN}"));
        assertNull(parse("{\"settingsTransparency\":Infinity}"));
        assertNull(parse("{\"settingsTransparency\":9999999999}"));
        assertNull(parse("{\"lumaMotion\":true,}"));
        assertNull(parse("{\"lumaMotion\":true/*comment*/}"));
        assertNull(parse("{\"preset\":0,\"mode\":0}"));
        assertNotNull(parse("{\"preset\":0,\"mode\":1}"));
        assertNull(parse("{\"accent\":\"#123456\\n\"}"));
        assertNull(parse("{\"accent\":\"123456\"}"));
        assertNull(parse("{\"accent\":\"#12345g\"}"));
        assertEquals(0xffabcdef, parse("{\"accent\":\"#AbCdEf\"}").get("accent").getAsInt());

        String base = "{\"mode\":1}";
        assertNotNull(parse(" ".repeat(4096 - base.length()) + base));
        assertNull(parse(" ".repeat(4097 - base.length()) + base));
    }
}
