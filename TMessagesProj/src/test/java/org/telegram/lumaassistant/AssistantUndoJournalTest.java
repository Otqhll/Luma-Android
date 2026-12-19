package org.telegram.lumaassistant;

import com.google.gson.JsonObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class AssistantUndoJournalTest {
    private static AssistantUndoJournal.State state(int density, int transparency, boolean compact) {
        JsonObject profile = new JsonObject();
        profile.addProperty("mode", 1);
        profile.addProperty("rowDensity", density);
        profile.addProperty("tonalCards", true);
        JsonObject local = new JsonObject();
        for (String key : new String[]{"settingsTransparency", "wallpaper", "homeBlur", "homeTransparency",
                "homeGlass", "chatBlur", "chatGlass", "chatTransparency"}) local.addProperty(key, transparency);
        for (String key : new String[]{"hideDock", "wallpaperZoom", "folderCarousel", "autoHideBars"})
            local.addProperty(key, false);
        if (compact) local.addProperty("compact_unread_badges", true);
        return new AssistantUndoJournal.State(profile, local);
    }

    @Test public void roundTripPreservesPreviousOverrides() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        String saved = AssistantUndoJournal.encode(52, before, after);
        assertNotNull(saved);
        assertEquals(new AssistantUndoJournal.Entry(before, after), AssistantUndoJournal.decode(52, saved));
        assertNull(AssistantUndoJournal.decode(53, saved));
        assertNull(AssistantUndoJournal.decode(0, saved));
        assertFalse(AssistantUndoJournal.decode(52, saved).before().local().has("compact_unread_badges"));
    }

    @Test public void rejectsOldVersionMissingKeysAndTextData() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        String saved = AssistantUndoJournal.encode(52, before, after);
        assertNull(AssistantUndoJournal.decode(52, saved.replace("\"version\":\"1\"", "\"version\":\"2\"")));
        assertNull(AssistantUndoJournal.decode(52, saved.replace("\"wallpaper\":24", "\"wallpaper\":\"24\"")));
        assertNull(AssistantUndoJournal.decode(52, "{"));
        assertNull(AssistantUndoJournal.decode(52, "x".repeat(32_769)));
        after.profile().addProperty("transcript", "private text");
        assertNull(AssistantUndoJournal.encode(52, before, after));
    }

    @Test public void reopeningRestoresOnlyIfTheConfigStillMatches() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        String saved = AssistantUndoJournal.encode(52, before, after);
        assertEquals(before, AssistantUndoJournal.restoreIfCurrent(52, saved, state(1, 24, true)).before());
        assertNull(AssistantUndoJournal.restoreIfCurrent(53, saved, after));
        assertNull(AssistantUndoJournal.restoreIfCurrent(52, saved, state(0, 24, true)));
        assertNull(AssistantUndoJournal.restoreIfCurrent(52, saved, state(1, 30, true)));
        assertNull(AssistantUndoJournal.restoreIfCurrent(52, saved, state(1, 24, false)));
    }

    @Test public void aFullVisualProfileDoesNotOverflowTheUndoJournal() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        for (int i = 0; i < 131; i++) {
            before.profile().addProperty("visualFixture" + i, -100);
            after.profile().addProperty("visualFixture" + i, 100);
        }
        String saved = AssistantUndoJournal.encode(52, before, after);
        assertNotNull(saved);
        assertEquals(before, AssistantUndoJournal.restoreIfCurrent(52, saved, after).before());
    }

    @Test public void noUndoForNoOpOrDifferentProfileShape() {
        var before = state(2, 0, false);
        assertNull(AssistantUndoJournal.encode(52, before, before));
        var after = state(1, 24, true);
        after.profile().addProperty("unexpected", false);
        assertNull(AssistantUndoJournal.encode(52, before, after));
    }
}
