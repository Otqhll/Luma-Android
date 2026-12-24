package org.telegram.messenger.forkgram;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UnreadBadgeTextTest {
    @Test
    public void capsOnlyNumbersAbove99WhenEnabled() {
        assertEquals(String.format("%d", 0), UnreadBadgeText.format(0, true));
        assertEquals(String.format("%d", 99), UnreadBadgeText.format(99, true));
        assertEquals(String.format("%d+", 99), UnreadBadgeText.format(100, true));
        assertEquals(String.format("%d+", 99), UnreadBadgeText.format(Integer.MAX_VALUE, true));
        assertEquals(String.format("%d", 100), UnreadBadgeText.format(100, false));
    }

    @Test
    public void clampsNegativeCountsToZero() {
        assertEquals(String.format("%d", 0), UnreadBadgeText.format(-1, true));
        assertEquals(String.format("%d", 0), UnreadBadgeText.format(Integer.MIN_VALUE, false));
    }
}
