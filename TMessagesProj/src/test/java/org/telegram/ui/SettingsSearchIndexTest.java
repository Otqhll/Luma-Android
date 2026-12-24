package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SettingsSearchIndexTest {
    @Test
    public void showsControlsInDisplayOrderWithDistinctTabAndGroupNames() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.addSetting("Обои", "Оформление", "Оформление", () -> {});
        index.addSetting("Подтверждать отправку GIF", "Ещё", "Сообщения", () -> {});
        index.addSetting("Музыка", "Ещё", "Инструменты", () -> {});
        index.search("");
        assertEquals(3, index.size());
        assertEquals("Оформление", index.get(0).path);
        assertEquals("Ещё · Сообщения", index.get(1).path);
        index.search("еще");
        assertEquals(2, index.size());
        assertEquals("Музыка", index.get(1).title);
        index.search("GIF ЕЩЕ отправку");
        assertEquals(1, index.size());
        assertEquals("Подтверждать отправку GIF", index.get(0).title);
    }

    @Test
    public void sortsExactBeforePartialBeforePathAndPreservesTies() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.addSetting("Sleep timer", "More", "Music", () -> {});
        index.addSetting("Music folder", "More", "Tools", () -> {});
        index.addSetting("Music", "More", "Tools", () -> {});
        index.addSetting("Music queue", "More", "Tools", () -> {});
        index.search("music");
        assertEquals(4, index.size());
        assertEquals("Music", index.get(0).title);
        assertEquals("Music folder", index.get(1).title);
        assertEquals("Music queue", index.get(2).title);
        assertEquals("Sleep timer", index.get(3).title);
    }

    @Test
    public void studioStillHidesNestedControlsUntilTheyMatch() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.add("Dock", "Panels", true, () -> {});
        index.add("Height", "Panels · Dock", false, () -> {});
        index.search("  ");
        assertEquals(1, index.size());
        assertEquals("Dock", index.get(0).title);
        index.search("Dock");
        assertEquals(1, index.size());
        index.search("Dock height");
        assertEquals(1, index.size());
        assertEquals("Height", index.get(0).title);
    }

    @Test
    public void onlyExplicitlySubmittingASingleMatchNavigates() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        StringBuilder visited = new StringBuilder();
        index.addSetting("Reset by category", "More", "Manage", () -> visited.append("reset"));
        index.addSetting("Review bots", "More", "Manage", () -> visited.append("bots"));
        index.search("reset");
        index.search("absent");
        index.submit();
        index.search("manage");
        index.submit();
        index.search("bots");
        assertEquals("", visited.toString());
        index.submit();
        assertEquals("bots", visited.toString());
        index.search("reset");
        index.search("");
        index.submit();
        assertEquals("bots", visited.toString());
    }

    @Test
    public void noKeyboardActivationWithOnlyOneDefaultRow() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        StringBuilder visited = new StringBuilder();
        index.addSetting("Review bots", "More", "Manage", () -> visited.append("bots"));
        index.search(" \u202f\t");
        assertEquals(1, index.size());
        assertFalse(index.submit());
        assertEquals("", visited.toString());
        assertTrue(index.select(0, index.get(0)));
        assertEquals("bots", visited.toString());
    }

    @Test
    public void stableIdsAndBoundIdentityProtectAReorderedResultList() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        StringBuilder visited = new StringBuilder();
        index.addSetting("Wallpaper", "Appearance", "Main screen", () -> visited.append("main"));
        index.addSetting("Wallpaper", "Appearance", "Chats", () -> visited.append("chat"));
        index.search("wallpaper");
        SettingsSearchIndex.Result main = index.get(0);
        SettingsSearchIndex.Result chat = index.get(1);
        assertNotEquals(main.id, chat.id);

        index.search("wallpaper chats");
        assertEquals(1, index.size());
        assertSame(chat, index.get(0));
        assertFalse(index.select(0, main));
        assertFalse(index.select(1, chat));
        assertEquals("", visited.toString());
        assertTrue(index.select(0, chat));
        assertEquals("chat", visited.toString());
    }

    @Test
    public void localizedAliasesFindTheOriginalRowWithoutDisplacingLiteralMatches() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.addSetting("Тактильный отклик", "Оформление", "Эффекты", "вибрация", () -> {});
        index.addSetting("Вибрация вызовов", "Важное", "Звонки", () -> {});
        index.search("вибрация");
        assertEquals(2, index.size());
        assertEquals("Вибрация вызовов", index.get(0).title);
        assertEquals("Тактильный отклик", index.get(1).title);
    }

    @Test
    public void availabilityIsShownButNotTreatedAsAKeyword() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.add("Button shape", "Buttons", true, "", "Requires Custom mode", () -> {});
        index.search("custom");
        assertEquals(0, index.size());
        index.search("shape");
        assertEquals(1, index.size());
        assertEquals("Requires Custom mode", index.get(0).displayNote);
    }

    @Test
    public void oversizedEditableClearsPriorMatchesWithoutReadingOrTruncatingIt() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        StringBuilder visited = new StringBuilder();
        index.addSetting("Music", "More", "Tools", () -> visited.append("music"));
        index.search(new StringBuilder("Music"));
        SettingsSearchIndex.Result prior = index.get(0);
        index.search(new CharSequence() {
            @Override
            public int length() { return 1_000_000; }

            @Override
            public char charAt(int index) { throw new AssertionError("reading oversized input"); }

            @Override
            public CharSequence subSequence(int start, int end) { throw new AssertionError("truncating oversized input"); }

            @Override
            public String toString() { throw new AssertionError("copying oversized input"); }
        });
        assertTrue(index.isQueryTooLong());
        assertEquals(0, index.size());
        assertFalse(index.select(0, prior));
        assertFalse(index.submit());
        assertEquals("", visited.toString());

        index.search(new StringBuilder("Music"));
        assertFalse(index.isQueryTooLong());
        assertTrue(index.submit());
        assertEquals("music", visited.toString());
    }

    private static SettingsSearchIndex settings(SettingsSearchIndex.Recents recents, StringBuilder visits, int... keys) {
        SettingsSearchIndex index = new SettingsSearchIndex(recents);
        for (int id : keys) {
            index.addSetting(id, "Item " + id, "More", "Tools", "", () -> visits.append(id));
        }
        index.search("");
        return index;
    }

    @Test
    public void recentShortcutsAreBoundedDeduplicatedAndScopedToThisScreen() {
        SettingsSearchIndex.Recents recents = new SettingsSearchIndex.Recents("Recently opened");
        StringBuilder visits = new StringBuilder();
        for (int id : new int[]{5, 2, 3, 4, 2}) {
            SettingsSearchIndex index = settings(recents, visits, 1, 2, 3, 4, 5);
            index.search("item " + id);
            assertTrue(index.submit());
        }
        SettingsSearchIndex reopened = settings(recents, visits, 1, 2, 3, 4, 5);
        assertEquals(5, reopened.size());
        int[] expected = {2, 4, 3, 1, 5};
        for (int i = 0; i < expected.length; i++) {
            assertEquals("Item " + expected[i], reopened.get(i).title);
            assertEquals(i < 3 ? "Recently opened" : "", reopened.get(i).displayNote);
        }
        assertFalse(reopened.submit());
        assertEquals("52342", visits.toString());
        SettingsSearchIndex fresh = settings(new SettingsSearchIndex.Recents("Recent"), visits, 1, 2, 3, 4, 5);
        assertEquals("Item 1", fresh.get(0).title);
        assertEquals("", fresh.get(0).displayNote);
    }

    @Test
    public void previousDestinationsNeverChangeTypedRankingOrReintroduceHiddenRows() {
        SettingsSearchIndex.Recents recents = new SettingsSearchIndex.Recents("Недавно");
        StringBuilder visits = new StringBuilder();
        SettingsSearchIndex first = settings(recents, visits, 1, 2, 3);
        assertTrue(first.select(2, first.get(2)));
        SettingsSearchIndex hidden = settings(recents, visits, 1, 2);
        assertEquals(2, hidden.size());
        assertEquals("Item 1", hidden.get(0).title);
        assertEquals("", hidden.get(0).displayNote);
        SettingsSearchIndex next = settings(recents, visits, 1, 2, 3);
        SettingsSearchIndex.Result shortcut = next.get(0);
        assertEquals("Item 3", shortcut.title);
        assertEquals("Недавно", shortcut.displayNote);
        next.search("item");
        for (int i = 0; i < 3; i++) {
            assertEquals("Item " + (i + 1), next.get(i).title);
            assertEquals("", next.get(i).displayNote);
        }
        assertEquals(shortcut.id, next.get(2).id);
        assertFalse(next.select(0, shortcut));
        assertFalse(next.select(2, shortcut));
        next.search("Недавно");
        assertEquals(0, next.size());
        next.search("  ");
        assertSame(shortcut, next.get(0));
        assertTrue(next.select(0, shortcut));
        assertEquals("33", visits.toString());
    }

    @Test
    public void identicalTitlesNavigateToTheCurrentViewNotAnOldBinding() {
        SettingsSearchIndex.Recents recents = new SettingsSearchIndex.Recents("Recent");
        StringBuilder visits = new StringBuilder();
        SettingsSearchIndex old = new SettingsSearchIndex(recents);
        old.addSetting(1, "Wallpaper", "More", "Chats", "", () -> visits.append('A'));
        old.addSetting(2, "Wallpaper", "More", "Chats", "", () -> visits.append('B'));
        old.search("Wallpaper");
        assertFalse(old.submit());
        assertTrue(old.select(1, old.get(1)));
        SettingsSearchIndex next = new SettingsSearchIndex(recents);
        next.addSetting(1, "Wallpaper", "More", "Chats", "", () -> visits.append('C'));
        next.addSetting(2, "Wallpaper", "More", "Chats", "", () -> visits.append('D'));
        next.search("");
        assertFalse(next.select(0, old.get(1)));
        assertEquals("Recent", next.get(0).displayNote);
        assertTrue(next.select(0, next.get(0)));
        assertEquals("BD", visits.toString());
    }

    @Test
    public void singleWrongMissingExtraOrTransposedLetterOnlyOffersAResult() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        StringBuilder visited = new StringBuilder();
        index.add("Музыка", "Разделы", true, "плеер плейлист", "", () -> visited.append("m"));
        for (String typed : new String[]{"музика", "мзыка", "музыика", "умзыка", "МУЗЫАК", "музыкаа"}) {
            index.search(typed);
            assertEquals(typed, 1, index.size());
            assertEquals("музыка", index.get(0).suggestion);
            assertFalse(typed, index.submit());
        }
        assertEquals("", visited.toString());
        assertTrue(index.select(0, index.get(0)));
        assertEquals("m", visited.toString());
    }

    @Test
    public void literalKeyboardLayoutAliasAndTransliterationAllBeatCorrections() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.add("Музыка", "Настройки", true, "", () -> {});
        index.add("Музика", "Настройки", true, "", () -> {});
        index.add("Музыкальная библиотека", "Чаты", true, "music", () -> {});
        for (String text : new String[]{"Музика", "vepsrf", "muzyka", "music"}) {
            index.search(text);
            assertTrue(text, index.size() > 0);
            for (int i = 0; i < index.size(); i++) assertEquals(null, index.get(i).suggestion);
        }
        index.search("Музика");
        assertEquals("Музика", index.get(0).title);
        assertTrue(index.submit());
    }

    @Test
    public void correctedLabelsBeatAliasesAndNeverDropStudioNotes() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.add("Media", "Library", true, "playback playlist", "Note", () -> {});
        index.add("Current playlist", "Songs", false, "", "Custom controls only", () -> {});
        index.add("Playlist", "Songs", false, "", "", () -> {});
        index.search("Playlsit");
        assertEquals(3, index.size());
        assertEquals("Playlist", index.get(0).title);
        assertEquals("Custom controls only", index.get(1).displayNote);
        assertEquals("playlist", index.get(2).suggestion);
        assertEquals("Note", index.get(2).displayNote);
        assertFalse(index.submit());
    }

    @Test
    public void changingACorrectionCancelsOldBindingAndRecentsNeverShowTheTypo() {
        SettingsSearchIndex.Recents recents = new SettingsSearchIndex.Recents("Recent");
        SettingsSearchIndex index = new SettingsSearchIndex(recents);
        StringBuilder visited = new StringBuilder();
        index.addSetting(17, "Wallpaper", "Look", "Screen", "background", () -> visited.append("w"));
        index.search("wallapaper");
        SettingsSearchIndex.Result first = index.get(0);
        index.search("wallpapre");
        assertFalse(index.select(0, first));
        assertEquals("wallpaper", index.get(0).suggestion);
        assertTrue(index.select(0, index.get(0)));
        assertEquals("w", visited.toString());
        index = new SettingsSearchIndex(recents);
        index.addSetting(18, "Night", "Look", "Theme", "", () -> {});
        index.addSetting(17, "Wallpaper", "Look", "Screen", "", () -> {});
        index.search("");
        assertEquals("Wallpaper", index.get(0).title);
        assertEquals(null, index.get(0).suggestion);
        assertEquals("Recent", index.get(0).displayNote);
    }

    @Test
    public void noCorrectionOfPathsIdsMixedScriptsShortOrUnboundedQueries() {
        SettingsSearchIndex index = new SettingsSearchIndex();
        index.add("Music title 0music music_2", "Playlist", false, "songs", () -> {});
        index.add("Книги", "Тексты", true, "обои", () -> {});
        for (String text : new String[]{"musc", "tіtle", "musiс", "music1", "m%usc", "mussiq", "mu isc",
                "muisc?", "playlisr", "обоии", "mu" + "s".repeat(300)}) {
            index.search(text);
            assertEquals(text, 0, index.size());
            assertFalse(index.submit());
        }
        index.search("musci");
        SettingsSearchIndex.Result corrected = index.get(0);
        index.search("music");
        assertFalse(index.select(0, corrected));
        assertEquals(null, index.get(0).suggestion);
    }
    @Test
    public void liveVisibilityRebuildCannotActivateAStaleRowEvenIfItsIndexIsReused() {
        SettingsSearchIndex index = new SettingsSearchIndex(new SettingsSearchIndex.Recents("Recent"));
        StringBuilder visits = new StringBuilder();
        index.addSetting(11, "Copy ID", "Important", "Chats", "peer", () -> visits.append("hidden"));
        index.search("peer");
        SettingsSearchIndex.Result old = index.get(0);
        index.clearEntries();
        assertFalse(index.submit());
        index.addSetting(22, "Notifications", "Important", "Alerts", "peer", () -> visits.append("visible"));
        index.search("peer");
        assertEquals(old.id, index.get(0).id);
        assertFalse(index.select(0, old));
        assertEquals("", visits.toString());
        assertTrue(index.submit());
        assertEquals("visible", visits.toString());
    }

    @Test
    public void hiddenRecentAndTypoSuggestionsAreRemovedWhileOtherRecentSurvives() {
        SettingsSearchIndex index = new SettingsSearchIndex(new SettingsSearchIndex.Recents("Recent"));
        index.addSetting(10, "Wallpaper", "Studio", "Home", "wallpapers", () -> {});
        index.addSetting(20, "Notifications", "Important", "Alerts", "alerts", () -> {});
        index.search("Notifications");
        assertTrue(index.submit());
        index.search("Wallpaper");
        assertTrue(index.submit());
        index.clearEntries();
        index.addSetting(20, "Notifications", "Important", "Alerts", "alerts", () -> {});
        index.search("");
        assertEquals(1, index.size());
        assertEquals("Notifications", index.get(0).title);
        assertEquals("Recent", index.get(0).displayNote);
        index.search("walpaper");
        assertEquals(0, index.size());
    }

    @Test
    public void handlesNullQueriesMissingPathSegmentsAndNullCallbacksSafely() {
        SettingsSearchIndex index = new SettingsSearchIndex(new SettingsSearchIndex.Recents("Recent"));
        index.addSetting(1, "Dock", "Panels", null, null, null);
        index.addSetting(2, "Theme", null, "Styles", "", null);
        index.addSetting("Hidden", "", "", () -> {});
        index.search(null);
        assertEquals(3, index.size());
        assertEquals("Panels", index.get(0).path);
        assertEquals("Styles", index.get(1).path);
        assertEquals("", index.get(2).path);

        assertFalse(index.select(0, null));
        assertFalse(index.select(0, index.get(0)));
        index.search("Theme");
        assertFalse(index.submit());
        index.search("Hidden");
        assertTrue(index.submit());
    }
}
