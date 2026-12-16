package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class MessageTextToolsTest {
    @Test
    public void countsUnicodeCodePointsWithoutSplittingEmoji() {
        assertEquals(4, MessageTextTools.characters("Я🚀\nA"));
        assertEquals(0, MessageTextTools.characters(""));
    }

    @Test
    public void wordsIgnoreWhitespacePunctuationAndStandaloneEmoji() {
        assertEquals(0, MessageTextTools.words("  … 🚀  !!!"));
        assertEquals(4, MessageTextTools.words("Привет, мир!\nLuma 8 🎵"));
        assertEquals(0, MessageTextTools.words(""));
    }

    @Test
    public void fixesKeyboardKeysIncludingCaseWithoutTouchingEmoji() {
        assertEquals("Привет мир! 🚀", MessageTextTools.keyboard("Ghbdtn vbh! 🚀", true));
        assertEquals("Hello", MessageTextTools.keyboard("Руддщ", false));
        String text = "ЁёЯя ЖЭбюЙцХЪ";
        assertEquals(text, MessageTextTools.keyboard(MessageTextTools.keyboard(text, false), true));
    }

    @Test
    public void cleansSpacesWithoutJoiningParagraphs() {
        assertEquals("Это текст\n\nЕщё строка", MessageTextTools.cleanSpaces("  Это \t текст   \n  \n  Ещё  строка  "));
    }

    @Test
    public void acceptsOnlyPositiveServerIds() {
        assertEquals(7, MessageTextTools.messageId("0007"));
        assertEquals(123, MessageTextTools.messageId("١٢٣"));
        assertEquals(Integer.MAX_VALUE, MessageTextTools.messageId("2147483647"));
        for (String id : new String[]{null, "", "0", "-1", "3.5", "1a", "1 2", "2147483648", "00000000001"}) {
            assertEquals(id, 0, MessageTextTools.messageId(id));
        }
    }
}
