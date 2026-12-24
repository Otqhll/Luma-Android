package org.telegram.lumamotion;

import org.junit.Test;

import static org.junit.Assert.*;

public class LumaSpringTest {
    @Test public void profilesAreDistinctAndScaleInverselyWithDuration() {
        float quick = LumaSpring.stiffness(MotionCurves.QUICK, 1f);
        float smooth = LumaSpring.stiffness(MotionCurves.SMOOTH, 1f);
        float spring = LumaSpring.stiffness(MotionCurves.SPRING, 1f);
        assertTrue(quick > smooth && smooth > spring);
        assertTrue(LumaSpring.dampingRatio(MotionCurves.QUICK) > LumaSpring.dampingRatio(MotionCurves.SMOOTH));
        assertTrue(LumaSpring.dampingRatio(MotionCurves.SMOOTH) > LumaSpring.dampingRatio(MotionCurves.SPRING));
        assertTrue(LumaSpring.stiffness(MotionCurves.SMOOTH, 0.7f) > smooth);
        assertTrue(LumaSpring.stiffness(MotionCurves.SMOOTH, 1.4f) < smooth);
    }

    @Test public void convergesCleanlyAt120HzAndPreservesVelocity() {
        LumaSpring.State carried = new LumaSpring.State(0f, 8f);
        LumaSpring.State still = new LumaSpring.State(0f, 0f);
        float k = LumaSpring.stiffness(MotionCurves.SMOOTH, 1f);
        float z = LumaSpring.dampingRatio(MotionCurves.SMOOTH);
        LumaSpring.step(carried, 1f, k, z, 1f / 120f);
        LumaSpring.step(still, 1f, k, z, 1f / 120f);
        assertTrue(carried.position > still.position);

        float maxOvershoot = 0f;
        for (int i = 0; i < 240; i++) {
            LumaSpring.step(still, 1f, k, z, 1f / 120f);
            LumaSpring.step(carried, 1f, k, z, 1f / 120f);
            maxOvershoot = Math.max(maxOvershoot, still.position - 1f);
        }
        assertTrue(maxOvershoot > 0.01f && maxOvershoot < 0.08f);
        assertTrue(LumaSpring.isSettled(still, 1f, 0.002f, 0.02f));
        assertTrue(LumaSpring.isSettled(carried, 1f, 0.002f, 0.02f));
    }

    @Test public void springProfileBouncesMoreThanQuickAndHandlesDtSpikes() {
        LumaSpring.State spring = new LumaSpring.State(0f, 0f);
        LumaSpring.State quick = new LumaSpring.State(0f, 0f);
        float peakSpring = 0f, peakQuick = 0f;
        for (int i = 0; i < 240; i++) {
            LumaSpring.step(spring, 1f, LumaSpring.stiffness(MotionCurves.SPRING, 1f),
                    LumaSpring.dampingRatio(MotionCurves.SPRING), 1f / 120f);
            LumaSpring.step(quick, 1f, LumaSpring.stiffness(MotionCurves.QUICK, 1f),
                    LumaSpring.dampingRatio(MotionCurves.QUICK), 1f / 120f);
            peakSpring = Math.max(peakSpring, spring.position);
            peakQuick = Math.max(peakQuick, quick.position);
        }
        assertTrue(peakSpring > peakQuick + 0.05f);
        assertTrue(peakQuick < 1.02f);

        LumaSpring.State spiked = new LumaSpring.State(0f, 0f);
        LumaSpring.step(spiked, 1f, LumaSpring.stiffness(MotionCurves.SPRING, 1f),
                LumaSpring.dampingRatio(MotionCurves.SPRING), 5.0f);
        assertTrue(Float.isFinite(spiked.position) && Math.abs(spiked.position) < 2f);
    }

    @Test public void stepRecoversFromNonFiniteStateAndExtremeInputs() {
        LumaSpring.State nanPos = new LumaSpring.State(Float.NaN, 5f);
        LumaSpring.step(nanPos, 1f, 440f, 0.72f, 1f / 120f);
        assertEquals(1f, nanPos.position, 0f);
        assertEquals(0f, nanPos.velocity, 0f);
        assertTrue(LumaSpring.isSettled(nanPos, 1f, 0.001f, 0.001f));

        LumaSpring.State infState = new LumaSpring.State(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
        LumaSpring.step(infState, -2f, 440f, 0.72f, 1f / 120f);
        assertEquals(-2f, infState.position, 0f);
        assertEquals(0f, infState.velocity, 0f);

        LumaSpring.State nanVel = new LumaSpring.State(0f, Float.NaN);
        LumaSpring.step(nanVel, 1f, 440f, 0.72f, 1f / 120f);
        assertTrue(Float.isFinite(nanVel.position) && nanVel.position > 0f);
        assertTrue(Float.isFinite(nanVel.velocity) && nanVel.velocity > 0f);

        LumaSpring.State zeroDtSanitize = new LumaSpring.State(Float.NaN, Float.NaN);
        LumaSpring.step(zeroDtSanitize, 3f, 440f, 0.72f, 0f);
        assertEquals(3f, zeroDtSanitize.position, 0f);
        assertEquals(0f, zeroDtSanitize.velocity, 0f);

        LumaSpring.State extremeStiffness = new LumaSpring.State(0f, 0f);
        for (int i = 0; i < 60; i++) {
            LumaSpring.step(extremeStiffness, 1f, Float.MAX_VALUE, Float.NaN, 1f / 60f);
            assertTrue(Float.isFinite(extremeStiffness.position));
            assertTrue(Float.isFinite(extremeStiffness.velocity));
        }
        assertTrue(LumaSpring.isSettled(extremeStiffness, 1f, 0.01f, 0.05f));

        LumaSpring.State overflowState = new LumaSpring.State(Float.MAX_VALUE, Float.MAX_VALUE);
        LumaSpring.step(overflowState, 1f, 1800f, 0.72f, 1f / 60f);
        assertTrue(Float.isFinite(overflowState.position));
        assertTrue(Float.isFinite(overflowState.velocity));

        LumaSpring.State intact = new LumaSpring.State(0.5f, 0.25f);
        LumaSpring.step(intact, Float.NaN, 440f, 0.72f, 1f / 60f);
        assertEquals(0.5f, intact.position, 0f);
        assertEquals(0.25f, intact.velocity, 0f);
        LumaSpring.step(null, 1f, 440f, 0.72f, 1f / 60f);

        float normalK = LumaSpring.stiffness(MotionCurves.SMOOTH, 1f);
        assertEquals(normalK, LumaSpring.stiffness(MotionCurves.SMOOTH, Float.NaN), 0f);
        assertEquals(normalK, LumaSpring.stiffness(MotionCurves.SMOOTH, Float.POSITIVE_INFINITY), 0f);
        assertEquals(LumaSpring.stiffness(MotionCurves.SMOOTH, 0.5f),
                LumaSpring.stiffness(MotionCurves.SMOOTH, -1f), 0f);
    }

    @Test public void isSettledHandlesCorruptedStateAndInvalidTolerances() {
        assertTrue(LumaSpring.isSettled(null, 1f, 0.01f, 0.01f));
        assertTrue(LumaSpring.isSettled(new LumaSpring.State(Float.NaN, 0f), 1f, 0.01f, 0.01f));
        assertTrue(LumaSpring.isSettled(new LumaSpring.State(0f, Float.POSITIVE_INFINITY), 1f, 0.01f, 0.01f));
        assertTrue(LumaSpring.isSettled(new LumaSpring.State(0f, 0f), Float.NaN, 0.01f, 0.01f));

        LumaSpring.State far = new LumaSpring.State(0f, 0f);
        assertFalse(LumaSpring.isSettled(far, 1f, -0.01f, 0.01f));
        assertFalse(LumaSpring.isSettled(far, 1f, Float.NaN, Float.NaN));

        LumaSpring.State atTarget = new LumaSpring.State(1f, 0f);
        assertTrue(LumaSpring.isSettled(atTarget, 1f, -0.01f, -0.01f));
        assertTrue(LumaSpring.isSettled(atTarget, 1f, Float.NaN, Float.NaN));
    }
}
