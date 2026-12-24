package org.telegram.ui;

import org.junit.Before;
import org.junit.Test;
import org.telegram.ui.Components.SharedWallpaperMotion;

import static org.junit.Assert.*;

public class SharedWallpaperMotionTest {
    @Before
    public void setUp() {
        SharedWallpaperMotion.resetForTest();
    }

    @Test
    public void continuesPhaseSmoothlyAcrossScreenHandoffs() {
        SharedWallpaperMotion.publish(1000L, 12.5f, 0.3f, -0.2f);
        assertEquals(12.5f, SharedWallpaperMotion.currentTimeSec(), 1e-4f);
        assertEquals(0.3f, SharedWallpaperMotion.parallaxX(), 1e-4f);
        assertEquals(-0.2f, SharedWallpaperMotion.parallaxY(), 1e-4f);

        // 40 ms gap advances by 0.04 * speedScale.
        float synced = SharedWallpaperMotion.syncTime(1040L, 1.5f);
        assertEquals(12.56f, synced, 1e-4f);

        // Long 10-minute pause is clamped to 0.08 s so returning never snaps.
        float afterSleep = SharedWallpaperMotion.syncTime(601_040L, 1.0f);
        assertEquals(12.64f, afterSleep, 1e-4f);
    }

    @Test
    public void clampsInvalidValuesAndIgnoresBackwardsTimestamps() {
        SharedWallpaperMotion.publish(2000L, Float.NaN, 5f, -5f);
        assertEquals(0f, SharedWallpaperMotion.currentTimeSec(), 1e-4f);
        assertEquals(1f, SharedWallpaperMotion.parallaxX(), 1e-4f);
        assertEquals(-1f, SharedWallpaperMotion.parallaxY(), 1e-4f);

        assertEquals(0f, SharedWallpaperMotion.syncTime(1500L, 2f), 1e-4f);
        assertEquals(0.08f, SharedWallpaperMotion.syncTime(5000L, 1f), 1e-4f);
        assertEquals(0.10f, SharedWallpaperMotion.syncTime(5020L, Float.POSITIVE_INFINITY), 1e-4f);
    }

    @Test
    public void staleTimestampsDoNotRewindLastFrameClock() {
        SharedWallpaperMotion.publish(2000L, 1.0f, 0f, 0f);
        // Backwards or non-positive timestamps must not move lastFrameMs backwards.
        assertEquals(1.0f, SharedWallpaperMotion.syncTime(1500L, 1f), 1e-4f);
        assertEquals(1.0f, SharedWallpaperMotion.syncTime(0L, 1f), 1e-4f);
        SharedWallpaperMotion.publish(1200L, -3.0f, 0f, 0f);
        // Next real frame 10 ms after 2000L must advance by 0.01 s, not jump by MAX_GAP_SECONDS (0.08 s).
        assertEquals(1.01f, SharedWallpaperMotion.syncTime(2010L, 1f), 1e-4f);
        // Negative speedScale clamps to 0f.
        assertEquals(1.01f, SharedWallpaperMotion.syncTime(2050L, -2f), 1e-4f);
    }
}
