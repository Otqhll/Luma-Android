package org.telegram.ui;

import static org.junit.Assert.assertEquals;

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
}
