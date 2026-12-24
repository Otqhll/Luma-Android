package org.telegram.lumamotion;

import org.junit.Test;

import static org.junit.Assert.*;

public class MotionCurvesTest {
    private interface Curve { float at(float time); }

    @Test public void normalTransitionsStayBoundedAndDoNotReverse() {
        for (Curve curve : new Curve[]{MotionCurves::standard, MotionCurves::decelerate, MotionCurves::enter,
                MotionCurves::exit, MotionCurves::exitSmooth, MotionCurves::symmetric, MotionCurves::quick, MotionCurves::settle}) {
            float previous = curve.at(0);
            assertEquals(0f, previous, 0f);
            for (int i = 1; i <= 1000; i++) {
                float value = curve.at(i / 1000f);
                assertTrue(value >= previous - 0.000002f && value <= 1.000002f);
                previous = value;
            }
            assertEquals(1f, previous, 0f);
        }
    }

    @Test public void springSettlesWithLessThanFourPercentOvershoot() {
        assertEquals(0f, MotionCurves.spring(0), 0f);
        assertEquals(1f, MotionCurves.spring(1), 0f);
        assertTrue(MotionCurves.spring(.66f) > 1f);
        for (int i = 0; i <= 1000; i++) assertTrue(MotionCurves.spring(i / 1000f) <= 1.04f);
    }

    @Test public void springProfileOvershootIsLimitedToEightPercent() {
        assertEquals(0f, MotionCurves.elastic(0), 0f);
        assertEquals(1f, MotionCurves.elastic(1), 0f);
        assertTrue(MotionCurves.elastic(.5f) > MotionCurves.spring(.5f));
        for (int i = 0; i <= 1000; i++) {
            float value = MotionCurves.elastic(i / 1000f);
            assertTrue(value >= 0 && value <= 1.08f);
        }
    }

    @Test public void transitionsRespectSpeedAndDurationLimits() {
        assertEquals(MotionCurves.SMOOTH, MotionCurves.style(-1));
        assertEquals(MotionCurves.SMOOTH, MotionCurves.style(3));
        for (int style = 0; style <= 2; style++) {
            assertEquals(style, MotionCurves.style(style));
            int normal = MotionCurves.duration(style, true, 1f);
            assertTrue(MotionCurves.duration(style, false, 1f) < normal);
            assertTrue(MotionCurves.duration(style, true, 2f / 3) < normal);
            assertTrue(MotionCurves.duration(style, true, 2f) > normal);
            assertEquals(300, MotionCurves.duration(style, true, 2f));
            assertEquals(90, MotionCurves.duration(style, false, 0f));
        }
        assertTrue(MotionCurves.duration(MotionCurves.QUICK, true, 1f)
                < MotionCurves.duration(MotionCurves.SMOOTH, true, 1f));
        assertTrue(MotionCurves.exitSmooth(0.15f) > MotionCurves.standard(0.15f));
        assertTrue(MotionCurves.scaledDuration(MotionCurves.SMOOTH, false, 0.2f, 1f)
                < MotionCurves.scaledDuration(MotionCurves.SMOOTH, false, 1f, 1f));
        assertTrue(MotionCurves.scaledDuration(MotionCurves.SMOOTH, true, 0f, 0f) >= 75);
        assertTrue(MotionCurves.carouselJumpDuration(MotionCurves.SMOOTH, 0.2f, 1f)
                < MotionCurves.carouselJumpDuration(MotionCurves.SMOOTH, 3f, 1f));
        assertTrue(MotionCurves.carouselJumpDuration(MotionCurves.SPRING, 6f, 2f) <= 330);
        assertTrue(MotionCurves.carouselJumpDuration(MotionCurves.QUICK, 0f, 0f) >= 105);
    }

    @Test public void nonFiniteAndNegativeScaleValuesAreSafelyBounded() {
        for (int style = 0; style <= 2; style++) {
            for (boolean open : new boolean[]{true, false}) {
                int baseline = MotionCurves.duration(style, open, 1f);
                assertEquals(baseline, MotionCurves.duration(style, open, Float.NaN));
                assertEquals(baseline, MotionCurves.duration(style, open, Float.POSITIVE_INFINITY));
                assertEquals(baseline, MotionCurves.duration(style, open, Float.NEGATIVE_INFINITY));
                assertEquals(90, MotionCurves.duration(style, open, -2f));
                assertEquals(300, MotionCurves.duration(style, open, 1e30f));

                int baselineScaled = MotionCurves.scaledDuration(style, open, 1f, 1f);
                assertEquals(baselineScaled, MotionCurves.scaledDuration(style, open, Float.NaN, Float.NaN));
                assertEquals(75, MotionCurves.scaledDuration(style, open, -1f, -5f));
                assertEquals(300, MotionCurves.scaledDuration(style, open, Float.POSITIVE_INFINITY, 1e20f));
            }
            int baselineJump = MotionCurves.carouselJumpDuration(style, 1f, 1f);
            assertEquals(baselineJump, MotionCurves.carouselJumpDuration(style, Float.NaN, Float.NaN));
            assertEquals(baselineJump, MotionCurves.carouselJumpDuration(style, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY));
            assertEquals(105, MotionCurves.carouselJumpDuration(style, -3f, -1f));
        }
    }

    @Test public void curvesClampOutOfRangeAndNonFiniteInputs() {
        for (Curve curve : new Curve[]{MotionCurves::standard, MotionCurves::decelerate, MotionCurves::enter,
                MotionCurves::exit, MotionCurves::exitSmooth, MotionCurves::symmetric, MotionCurves::quick,
                MotionCurves::settle, MotionCurves::spring, MotionCurves::elastic}) {
            assertEquals(0f, curve.at(Float.NaN), 0f);
            assertEquals(0f, curve.at(Float.NEGATIVE_INFINITY), 0f);
            assertEquals(1f, curve.at(Float.POSITIVE_INFINITY), 0f);
            assertEquals(0f, curve.at(-0.5f), 0f);
            assertEquals(1f, curve.at(1.5f), 0f);
        }
    }
}
