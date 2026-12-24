package org.telegram.ui.Components;

import org.junit.Test;
import static org.junit.Assert.*;

public class ContactsRowTypographyTest {
    @Test public void actualAndroidSpPixelsAreQuantizedWithoutDroppingNativeSize() {
        for (int density : new int[]{1, 2, 3, 4}) {
            assertEquals(15, ContactsRowTypography.largerDp(15 * density, density, 15));
            assertEquals(13, ContactsRowTypography.largerDp(13 * density, density, 13));
            assertEquals(30, ContactsRowTypography.largerDp(30 * density, density, 15));
            assertEquals(26, ContactsRowTypography.largerDp(26 * density, density, 13));
            assertEquals(15, ContactsRowTypography.largerDp(12 * density, density, 15));
            assertEquals(34, ContactsRowTypography.largerDp(60 * density, density, 15));
        }
    }

    @Test public void largerRenderedFontLinesCannotOverlapOrClashWithReachedControls() {
        for (int density : new int[]{1, 2, 3, 4}) {
            final int nameTop = 10 * density, nameHeight = 38 * density;
            final int statusTop = ContactsRowTypography.nextLineTop(nameTop, nameHeight, 2 * density);
            final int statusHeight = 34 * density;
            final int rowHeight = ContactsRowTypography.rowHeight(56 * density, statusTop, statusHeight, 8 * density);
            assertEquals(2 * density, statusTop - nameTop - nameHeight);
            assertEquals(8 * density, rowHeight - statusTop - statusHeight);
            assertTrue(rowHeight >= 56 * density);
            assertEquals(92 * density, rowHeight);
        }
    }

    @Test public void originalMinimumAndInvalidDimensionsKeepConservativeValues() {
        assertEquals(56, ContactsRowTypography.rowHeight(56, 20, 20, 8));
        assertEquals(13, ContactsRowTypography.largerDp(12, 0, 13));
        assertEquals(15, ContactsRowTypography.largerDp(Float.NaN, 2, 15));
        assertEquals(13, ContactsRowTypography.largerDp(12, Float.NaN, 13));
        assertEquals(15, ContactsRowTypography.largerDp(40, Float.POSITIVE_INFINITY, 15));
        assertEquals(10, ContactsRowTypography.nextLineTop(10, -20, -5));
        assertEquals(56, ContactsRowTypography.rowHeight(56, 20, -10, -4));
    }
}
