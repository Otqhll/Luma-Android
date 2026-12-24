package org.telegram.messenger.forkgram;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class LocalStyleLabelTest {
    @Test
    public void invisibleOnlyNamesUseTheNormalFallback() {
        assertEquals("", LocalStyleLabel.clean(null));
        assertEquals("", LocalStyleLabel.clean(""));
        for (int cp : new int[]{0, 9, 0xa0, 0xad, 0x034f, 0x115f, 0x1160, 0x180b, 0x180f,
                0x200b, 0x200c, 0x200d, 0x202f, 0x2067, 0x2800, 0x3164, 0xfe0f, 0xfeff, 0xffa0,
                0xe0100, 0xe01ef}) {
            String invisible = new String(Character.toChars(cp));
            assertEquals(Integer.toHexString(cp), "", LocalStyleLabel.clean(" \t" + invisible + "\u200d "));
        }
    }

    @Test
    public void allLineBreaksAndControlsAreFlattenedWithoutJoiningWords() {
        assertEquals("a b c d e f g h", LocalStyleLabel.clean("a\nb\rc\r\nd\u2028e\u2029f\tg\u0085h"));
        assertEquals("a b c", LocalStyleLabel.clean("a\u0000b\u007fc"));
        assertEquals("a b c", LocalStyleLabel.clean("a\ud800b\udf00c"));
    }

    @Test
    public void visibleTextAndInternalSpacingRemainUnchanged() {
        for (String visible : new String[]{"e\u0301", "А  Б", "A\u00a0B", "A\u202fB", "👨‍👩‍👧‍👦",
                "👩🏽‍💻", "✈️", "می‌روم", "العَرَبِيَّة", "אבג", "a \u2067שלום\u2069 b", "🇪🇪", "🚀\uDB40\uDD00"}) {
            assertEquals(visible, LocalStyleLabel.clean("  " + visible + "  "));
        }
    }

    @Test
    public void repeatedEditingDoesNotKeepAddingSpaces() {
        String label = LocalStyleLabel.clean("  A  B\r\nC  🔭  ");
        assertEquals("A  B C  🔭", label);
        assertEquals(label, LocalStyleLabel.clean(label));
    }

    @Test
    public void trimsOuterUnicodeSpacesWhilePreservingInnerSpacesAndDirectionMarks() {
        assertEquals("Aura", LocalStyleLabel.clean("\u00A0\u2003Aura\u3000\u00A0"));
        assertEquals("A\u00A0B", LocalStyleLabel.clean("\u3000A\u00A0B\u2003"));
        assertEquals("\u2067שלום\u2069", LocalStyleLabel.clean("\u00A0\u2067שלום\u2069\u3000"));
        assertEquals("", LocalStyleLabel.clean("\u00A0\u2003\u3000"));
    }
}
