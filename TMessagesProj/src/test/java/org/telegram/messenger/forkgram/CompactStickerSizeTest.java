package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.*;

public class CompactStickerSizeTest {
    @Test public void offLeavesExactStockPixelBounds() {
        for (int w = 0; w <= 4000; w++) assertEquals(w, CompactStickerSize.bound(w, 96, false));
    }
    @Test public void usesTwoThirdsOnTypicalPhoneAndTablet() {
        assertEquals(120, CompactStickerSize.bound(180, 96, true));
        assertEquals(200, CompactStickerSize.bound(300, 96, true));
        assertEquals(216, CompactStickerSize.bound(324, 192, true));
    }
    @Test public void neverUpscalesOrMakesSmallWindowsUnusable() {
        for (int floor : new int[]{72, 96, 144, 192, 336, 384}) {
            int previous = 0;
            for (int w = 0; w <= 4000; w++) {
                int got = CompactStickerSize.bound(w, floor, true);
                assertTrue(got >= Math.min(w, floor));
                assertTrue(got <= w);
                assertTrue(got >= previous);
                previous = got;
            }
        }
    }

    @Test public void handlesNonPositiveBoundsNegativeFloorAndLargeWidthsWithoutPrecisionLoss() {
        assertEquals(0, CompactStickerSize.bound(0, -10, true));
        assertEquals(-20, CompactStickerSize.bound(-20, -50, true));
        assertEquals(120, CompactStickerSize.bound(180, -10, true));
        assertEquals(20, CompactStickerSize.bound(30, -10, true));
        assertEquals(1431655765, CompactStickerSize.bound(Integer.MAX_VALUE, 96, true));
    }
}
