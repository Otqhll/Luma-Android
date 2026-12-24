package org.telegram.lumastyle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StyleCatalogTest {
    @Test
    public void idAtMapsContiguousPresetsAndRejectsOutOfBounds() {
        assertEquals(-1, StyleCatalog.idAt(-1));
        assertEquals(-1, StyleCatalog.idAt(9));
        assertEquals(-1, StyleCatalog.idAt(Integer.MAX_VALUE));

        for (int i = 0; i < 8; i++) {
            assertEquals(i, StyleCatalog.idAt(i));
            assertEquals(i, StyleCatalog.indexOf(i));
        }
        assertEquals(StyleCatalog.AURA, StyleCatalog.idAt(8));
        assertEquals(8, StyleCatalog.indexOf(StyleCatalog.AURA));
    }

    @Test
    public void indexOfRejectsManualAndUnknownIds() {
        assertEquals(-1, StyleCatalog.indexOf(StyleCatalog.MANUAL));
        assertEquals(-1, StyleCatalog.indexOf(-1));
        assertEquals(-1, StyleCatalog.indexOf(10));
    }
}
