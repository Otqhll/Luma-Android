package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class WinterShortcutSearchTest {
    @Test
    public void localizedWinterControlsAreDiscoverableWithoutAutoOpening() throws Exception {
        check("values", "Winter appearance",
                "winter wallpaper", "holiday lights", "christmas", "northern aurora", "warm snow", "garland");
        check("values-ru", "Зимнее оформление",
                "зимние обои", "зимний фон", "новогодние огни", "гирлянда", "северное сияние", "тёплый снег", "теплый снег");
    }

    private static void check(String locale, String title, String... queries) throws Exception {
        Path file = Path.of("src/mod/res", locale, "mod_winter_shortcut.xml");
        if (!Files.isRegularFile(file)) file = Path.of("TMessagesProj").resolve(file);
        Matcher aliases = Pattern.compile("<string name=\"LumaWinterShortcutSearch\">([^<]+)</string>")
                .matcher(Files.readString(file));
        assertTrue("Missing locale aliases: " + locale, aliases.find());
        var index = new SettingsSearchIndex();
        AtomicInteger openings = new AtomicInteger();
        index.addSetting(title, title, title, aliases.group(1), openings::incrementAndGet);
        for (String query : queries) {
            index.search(query);
            assertEquals(query, 1, index.size());
            assertEquals(query, title, index.get(0).title);
            assertEquals(query, null, index.get(0).suggestion);
        }
        assertEquals(0, openings.get());
        assertTrue(index.submit());
        assertEquals(1, openings.get());
    }
}
