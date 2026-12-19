package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class TryOnRailGeometryTest {
    @Test public void giftTilesMirrorInPlaceWithTheirTouchWidthsUnchanged() {
        for (int width : new int[]{240, 280, 320, 480, 1440}) {
            for (int start = 2; start < width - 58; start += 60) {
                int mirrored = TryOnRailGeometry.mirror(width, start, 56);
                assertEquals(start, TryOnRailGeometry.mirror(width, mirrored, 56));
                assertTrue(mirrored >= 0);
                assertTrue(mirrored + 56 <= width);
            }
        }
    }

    @Test public void initialCatalogArrivesAtLogicalStart() {
        assertEquals(820, TryOnRailGeometry.restoreLogicalStart(0, 0, 820));
        assertEquals(0, TryOnRailGeometry.restoreLogicalStart(0, 0, 0));
    }

    @Test public void rangeAndRotationPreserveTheViewedSide() {
        assertEquals(590, TryOnRailGeometry.restoreLogicalStart(800, 700, 690));
        assertEquals(920, TryOnRailGeometry.restoreLogicalStart(800, 700, 1020));
        assertEquals(0, TryOnRailGeometry.restoreLogicalStart(800, 100, 690));
        assertEquals(810, TryOnRailGeometry.restoreLogicalStart(800, 815, 810));
    }
}
