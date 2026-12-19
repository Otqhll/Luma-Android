package org.telegram.lumamotion;

import org.junit.Test;

import static org.junit.Assert.*;

public class MotionCurvesTest {
    private interface Curve { float at(float time); }

    @Test public void normalTransitionsStayBoundedAndDoNotReverse() {
        for (Curve curve : new Curve[]{MotionCurves::standard, MotionCurves::decelerate, MotionCurves::enter,
                MotionCurves::exit, MotionCurves::symmetric, MotionCurves::quick, MotionCurves::settle}) {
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
    }
}
