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

    @Test public void rejectsNonFiniteFloatOverflowAndTrailingGarbageInProfile() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        before.profile().addProperty("accent", Integer.MIN_VALUE);
        after.profile().addProperty("accent", Integer.MAX_VALUE);
        String validExtremes = AssistantUndoJournal.encode(52, before, after);
        assertNotNull(validExtremes);
        assertEquals(new AssistantUndoJournal.Entry(before, after), AssistantUndoJournal.decode(52, validExtremes));

        assertNull(AssistantUndoJournal.decode(52, validExtremes + " {}"));
        assertNull(AssistantUndoJournal.decode(52, validExtremes + " extra"));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":NaN")));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":Infinity")));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":1.5")));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":1e2")));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":9999999999")));
        assertNull(AssistantUndoJournal.decode(52, validExtremes.replace("\"mode\":1", "\"mode\":01")));

        var nanBefore = state(2, 0, false);
        var nanAfter = state(1, 24, true);
        nanBefore.profile().addProperty("extra", 0);
        nanAfter.profile().addProperty("extra", Double.NaN);
        assertNull(AssistantUndoJournal.encode(52, nanBefore, nanAfter));

        var floatAfter = state(1, 24, true);
        floatAfter.profile().addProperty("extra", 1.5);
        assertNull(AssistantUndoJournal.encode(52, nanBefore, floatAfter));

        var overflowAfter = state(1, 24, true);
        overflowAfter.profile().addProperty("extra", 1L + Integer.MAX_VALUE);
        assertNull(AssistantUndoJournal.encode(52, nanBefore, overflowAfter));
    }

    @Test public void enforcesUserIdAndMaxCharsBoundaries() {
        var before = state(2, 0, false);
        var after = state(1, 24, true);
        assertNull(AssistantUndoJournal.encode(0, before, after));
        assertNull(AssistantUndoJournal.encode(-5, before, after));
        String saved = AssistantUndoJournal.encode(52, before, after);
        assertNotNull(saved);
        assertNull(AssistantUndoJournal.decode(-5, saved));
        assertNull(AssistantUndoJournal.decode(52, saved.replace("\"user\":\"52\"", "\"user\":\"052\"")));
        assertNull(AssistantUndoJournal.decode(52, saved.replace("\"user\":\"52\"", "\"user\":52")));

        before.profile().addProperty("pad", 0);
        after.profile().addProperty("pad", 1);
        int baseLen = AssistantUndoJournal.encode(52, before, after).length();
        String filler = "x".repeat(115);
        int count = Math.max(0, (32_768 - baseLen) / 248 - 1);
        for (int i = 0; i < count; i++) {
            String key = String.format(java.util.Locale.ROOT, "k%03d%s", i, filler);
            before.profile().addProperty(key, 0);
            after.profile().addProperty(key, 1);
        }
        int delta = 32_768 - AssistantUndoJournal.encode(52, before, after).length();
        if ((delta & 1) != 0) {
            after.profile().addProperty("pad", 10);
            delta--;
        }
        String exactKey = "z".repeat((delta - 10) / 2);
        before.profile().addProperty(exactKey, 0);
        after.profile().addProperty(exactKey, 1);
        String exact = AssistantUndoJournal.encode(52, before, after);
        assertNotNull(exact);
        assertEquals(32_768, exact.length());
        assertNotNull(AssistantUndoJournal.decode(52, exact));

        before.profile().addProperty("overflow", 0);
        after.profile().addProperty("overflow", 1);
        assertNull(AssistantUndoJournal.encode(52, before, after));
    }
}
