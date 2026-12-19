package org.telegram.lumaassistant;

import com.google.gson.JsonObject;

import org.junit.Test;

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

    @Test public void rejectsEntireBatchOnUnknownKeysOrBadValues() {
        for (String invalid : new String[] {
                "\"user_id\":12", "\"privacy\":true", "\"password\":true", "\"v\":1",
                "\"worker_endpoint\":true", "\"personal_hide_home_stories\":true", "\"lumaMotion\":false",
                "\"wpSpeed\":201", "\"preset\":8", "\"bubbleRad\":3", "\"settingsTransparency\":101",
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
}
