package org.telegram.ui;

import org.junit.Test;

import static org.junit.Assert.*;

public class ProfileLabelTest {
    @Test
    public void swipeReusesLayoutUntilWidthOrFontChanges() {
        int[] calls = {0};
        ProfileLabel label = new ProfileLabel("Name", (text, width) -> {
            calls[0]++;
            return text;
        });
        for (int i = 0; i < 120; i++) assertEquals("Name", label.fit(180, 20));
        assertEquals(1, calls[0]);
        label.fit(140, 20);
        label.fit(140, 17);
        assertEquals(3, calls[0]);
    }

    @Test
    public void newMaskedCardCannotReuseOldTextAtSameSize() {
        ProfileLabel.Ellipsizer fit = (text, width) -> text;
        ProfileLabel before = new ProfileLabel("Name", fit);
        assertEquals("Name", before.fit(140, 17));
        ProfileLabel after = new ProfileLabel("Account 1", fit);
        assertEquals("Account 1", after.fit(140, 17));
    }

    @Test
    public void narrowCardsHaveNonnegativeLabelWidth() {
        ProfileLabel label = new ProfileLabel("Name", (text, width) -> {
            assertEquals(0f, width, 0f);
            return "";
        });
        assertEquals("", label.fit(-8, 17));
    }

    @Test
    public void sanitizesNonFiniteInputsAndNullCallbacksWithoutCacheThrashing() {
        int[] calls = {0};
        ProfileLabel label = new ProfileLabel(null, (text, width) -> {
            calls[0]++;
            assertEquals("", text);
            assertTrue(Float.isFinite(width) && width >= 0f);
            return null;
        });
        assertEquals("", label.fit(Float.NaN, Float.NaN));
        assertEquals("", label.fit(Float.NaN, Float.NaN));
        assertEquals("", label.fit(-12f, Float.NEGATIVE_INFINITY));
        assertEquals(1, calls[0]);

        label.fit(Float.POSITIVE_INFINITY, 14f);
        assertEquals(2, calls[0]);

        ProfileLabel noEllipsizer = new ProfileLabel("Fallback", null);
        assertEquals("Fallback", noEllipsizer.fit(100f, 16f));
    }
}
