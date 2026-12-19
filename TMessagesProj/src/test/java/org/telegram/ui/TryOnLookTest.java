package org.telegram.ui;

import org.junit.Test;

import static org.junit.Assert.*;

public class TryOnLookTest {
    @Test public void replacesOnlyTheFinalLook() {
        String original = "Мой профиль ✨";
        String first = TryOnLook.create("PlushPepe-42", "@sun", "Аня").applyTo(original, 70);
        assertEquals("PlushPepe-42", TryOnLook.parse(first).gift);
        String second = TryOnLook.create("#-5623456", "новый", "").applyTo(first, 70);
        assertEquals("новый", TryOnLook.parse(second).tag);
        assertEquals(original, TryOnLook.without(second));
        assertNull(TryOnLook.parse(first + " ordinary words"));
        assertEquals("", TryOnLook.without(TryOnLook.create("", "@sun", "").applyTo(null, 70)));
    }

    @Test public void noTruncationOrBrokenEmoji() {
        TryOnLook look = TryOnLook.create("", "", "Лена 🌙");
        String bio = look.applyTo("✨", 70);
        int size = bio.codePointCount(0, bio.length());
        assertEquals(bio, look.applyTo("✨", size));
        assertNull(look.applyTo("✨", size - 1));
        assertEquals("Лена 🌙", TryOnLook.parse(bio).name);
    }

    @Test public void roundTripsCompoundEmojiWithoutAcceptingOtherFormatControls() {
        for (String name : new String[]{"Семья 👩‍👩‍👧‍👦", "Разработчик 👩‍💻"}) {
            TryOnLook look = TryOnLook.create("", "", name);
            assertNotNull(look);
            assertEquals(name, TryOnLook.parse(look.applyTo("", 70)).name);
        }
        assertNull(TryOnLook.create("", "", "a\u200Db".repeat(22)));
        assertNull(TryOnLook.create("", "", "\u200DLead"));
        assertNull(TryOnLook.create("", "", "Double\u200D\u200DJoin"));
        assertNull(TryOnLook.create("", "", "👩‍💻\u202Ehide"));
    }

    @Test public void neverAcceptsLinksOrControlSequences() {
        for (String id : new String[]{"#0", "#9223372036854775808", "t.me/nft/Test-1", "x:y", "abc", "A-0"}) {
            assertNull(TryOnLook.create(id, "tag", "name"));
        }
        assertNull(TryOnLook.create("", "", ""));
        assertNull(TryOnLook.create("", "a|b", "name"));
        for (String name : new String[]{"a|b", "a\nb", "[a]", "A\u202eB", "a".repeat(65)}) {
            assertNull(TryOnLook.create("Cat-1", "", name));
        }
        assertNull(TryOnLook.parse("✦ Luma Try-on [Cat-1|tag|name|bad]"));
        String malformed = "bio ✦ Luma Try-on [https://example.org|@tag|]";
        assertEquals(malformed, TryOnLook.without(malformed));
    }
}
