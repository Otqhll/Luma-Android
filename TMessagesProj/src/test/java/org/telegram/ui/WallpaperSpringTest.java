package org.telegram.ui;

import org.junit.Test;
import org.telegram.ui.Components.WallpaperSpring;
import static org.junit.Assert.*;

public class WallpaperSpringTest {
    private static WallpaperSpring run(int frameCount, boolean spring) {
        WallpaperSpring axis = new WallpaperSpring();
        axis.addVelocity(.35f);
        for (int i = 0; i < frameCount; i++) axis.step(.65f, .4f / frameCount, spring);
        return axis;
    }

    @Test public void elapsedTimeNotFrameCountDeterminesResponse() {
        for (boolean spring : new boolean[]{true, false}) {
            WallpaperSpring at30 = run(12, spring);
            WallpaperSpring at60 = run(24, spring);
            WallpaperSpring at120 = run(48, spring);
            assertEquals(at30.position(), at60.position(), .00001f);
            assertEquals(at30.position(), at120.position(), .00001f);
            assertEquals(at30.velocity(), at120.velocity(), .00001f);
        }
    }

    @Test public void fastReleaseGlidesAndSettlesAtRest() {
        WallpaperSpring axis = new WallpaperSpring();
        axis.addVelocity(2f);
        axis.step(0f, .02f, true);
        assertTrue(axis.position() > 0f);
        for (int i = 0; i < 160; i++) axis.step(0f, .016f, true);
        assertEquals(0f, axis.position(), .00001f);
        assertEquals(0f, axis.velocity(), .00001f);
        assertFalse(axis.isMoving(0f));
    }

    @Test public void impactClearsOutwardVelocityAndInvalidInputIsIgnored() {
        WallpaperSpring axis = new WallpaperSpring();
        for (int i = 0; i < 30; i++) {
            axis.addVelocity(1000f);
            axis.step(1.25f, .05f, true);
            assertTrue(Math.abs(axis.position()) <= 1.35f);
            if (axis.position() == 1.35f) assertTrue(axis.velocity() <= 0f);
        }
        float old = axis.position();
        axis.step(Float.NaN, .016f, true);
        axis.step(0f, Float.POSITIVE_INFINITY, true);
        axis.addVelocity(Float.NaN);
        assertEquals(old, axis.position(), 0f);
        assertTrue(Float.isFinite(axis.velocity()));
        axis.reset();
        assertFalse(axis.isMoving(0f));
    }

    @Test public void repeatedFramesAndResumeDoNotFastForward() {
        assertEquals(0f, WallpaperSpring.frameSeconds(0, 100000L), 0f);
        assertEquals(0f, WallpaperSpring.frameSeconds(42, 42), 0f);
        assertEquals(0f, WallpaperSpring.frameSeconds(43, 42), 0f);
        assertEquals(.008f, WallpaperSpring.frameSeconds(42, 50), .00001f);
        assertEquals(.05f, WallpaperSpring.frameSeconds(1, 100000L), 0f);
    }

    @Test public void handlesNonFiniteTargetsAndExtremeDurationsSafely() {
        WallpaperSpring axis = new WallpaperSpring();
        axis.addVelocity(Float.POSITIVE_INFINITY);
        assertEquals(0f, axis.velocity(), 0f);

        axis.addVelocity(1.5f);
        assertTrue(axis.isMoving(Float.NaN));
        assertTrue(axis.isMoving(Float.POSITIVE_INFINITY));

        axis.step(0.5f, 1e38f, true);
        assertTrue(Float.isFinite(axis.position()));
        assertTrue(Float.isFinite(axis.velocity()));
        assertEquals(0.5f, axis.position(), 1e-4f);
        assertFalse(axis.isMoving(Float.NaN));
        assertFalse(axis.isMoving(Float.NEGATIVE_INFINITY));

        axis.step(0.9f, -0.5f, false);
        assertEquals(0.5f, axis.position(), 1e-4f);
    }
}
