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
}
