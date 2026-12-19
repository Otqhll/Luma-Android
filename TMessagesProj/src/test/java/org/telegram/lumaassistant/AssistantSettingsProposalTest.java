package org.telegram.lumaassistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.telegram.lumaassistant.AssistantSettingsProposal.Setting.COMPACT_CHAT_STICKERS;
import static org.telegram.lumaassistant.AssistantSettingsProposal.Setting.COMPACT_UNREAD_BADGES;
import static org.telegram.lumaassistant.AssistantSettingsProposal.Setting.HIDE_HOME_STORIES;
import static org.telegram.lumaassistant.AssistantSettingsProposal.parse;

public class AssistantSettingsProposalTest {
    private static final String VALID = "{\"setting\":\"compact_unread_badges\",\"enabled\":true}";

    @Test
    public void decodesOnlyThreeTypedAppearanceSwitches() {
        assertEquals(new AssistantSettingsProposal.Proposal(COMPACT_UNREAD_BADGES, true), parse(VALID));
        assertEquals(new AssistantSettingsProposal.Proposal(HIDE_HOME_STORIES, false),
                parse("{\"enabled\":false, \"setting\":\"hide_home_stories\"}"));
        assertEquals(new AssistantSettingsProposal.Proposal(COMPACT_CHAT_STICKERS, true),
                parse(" \r\n" + VALID.replace("compact_unread_badges", "compact_chat_stickers") + "\t "));
    }

    @Test
    public void rejectsUnknownOrSecurityRelevantSettings() {
        for (String id : new String[] {"privacy", "notifications", "account", "worker_endpoint",
                "COMPACT_UNREAD_BADGES", " compact_unread_badges", "personal_compact_unread_badges"}) {
            assertNull(id, parse(VALID.replace("compact_unread_badges", id)));
        }
        assertNull(parse("{\"setting\":null,\"enabled\":true}"));
    }

    @Test
    public void rejectsDuplicatesExtrasAndMultipleActions() {
        assertNull(parse("{\"setting\":\"hide_home_stories\",\"setting\":\"compact_unread_badges\",\"enabled\":true}"));
        assertNull(parse("{\"setting\":\"hide_home_stories\",\"enabled\":true,\"enabled\":false}"));
        assertNull(parse("{\"setting\":\"hide_home_stories\",\"enabled\":true,\"account\":1}"));
        assertNull(parse("[" + VALID + "," + VALID + "]"));
        assertNull(parse(VALID + VALID));
    }

    @Test
    public void rejectsCoercionAndNonJsonContent() {
        assertNull(parse(VALID.replace("true", "\"true\"")));
        assertNull(parse(VALID.replace("true", "1")));
        assertNull(parse(VALID.replace("true", "null")));
        assertNull(parse(VALID.replace("true", "TRUE")));
        assertNull(parse(VALID.replace("\"enabled\"", "enabled")));
        assertNull(parse("Proposed: " + VALID));
        assertNull(parse("```json\n" + VALID + "\n```"));
        assertNull(parse(VALID + " //extra"));
    }

    @Test
    public void rejectsEmptyIncompleteAndOversizedData() {
        assertNull(parse(null));
        assertNull(parse(""));
        assertNull(parse("{}"));
        assertNull(parse("{\"setting\":\"hide_home_stories\"}"));
        assertNull(parse("{\"enabled\":false}"));
        assertNull(parse(VALID.substring(0, VALID.length() - 1)));
        assertNull(parse(" ".repeat(256) + VALID));
    }
}
