package org.telegram.lumamotion;

import org.junit.Test;

import static org.junit.Assert.*;

public class MotionCurvesTest {
    private interface Curve { float at(float time); }

    @Test public void normalTransitionsStayBoundedAndDoNotReverse() {
        for (Curve curve : new Curve[]{MotionCurves::standard, MotionCurves::decelerate, MotionCurves::enter,
                MotionCurves::exit, MotionCurves::symmetric}) {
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
}
