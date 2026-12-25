package org.telegram.lumastyle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StyleCatalogTest {
    @Test
    public void idAtMapsContiguousPresetsAndRejectsOutOfBounds() {
        assertEquals(-1, StyleCatalog.idAt(-1));
        assertEquals(-1, StyleCatalog.idAt(12));
        assertEquals(-1, StyleCatalog.idAt(Integer.MAX_VALUE));

        for (int i = 0; i < 8; i++) {
            assertEquals(i, StyleCatalog.idAt(i));
            assertEquals(i, StyleCatalog.indexOf(i));
        }
        assertEquals(StyleCatalog.AURA, StyleCatalog.idAt(8));
        assertEquals(8, StyleCatalog.indexOf(StyleCatalog.AURA));
        assertEquals(StyleCatalog.PRISM_NOIR, StyleCatalog.idAt(9));
        assertEquals(9, StyleCatalog.indexOf(StyleCatalog.PRISM_NOIR));
        assertEquals(StyleCatalog.SILK_EDITORIAL, StyleCatalog.idAt(10));
        assertEquals(10, StyleCatalog.indexOf(StyleCatalog.SILK_EDITORIAL));
        assertEquals(StyleCatalog.CRYSTAL_HALO, StyleCatalog.idAt(11));
        assertEquals(11, StyleCatalog.indexOf(StyleCatalog.CRYSTAL_HALO));
    }

    @Test
    public void indexOfRejectsManualAndUnknownIds() {
        assertEquals(-1, StyleCatalog.indexOf(StyleCatalog.MANUAL));
        assertEquals(-1, StyleCatalog.indexOf(-1));
        assertEquals(-1, StyleCatalog.indexOf(13));
    }
}
