package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GiftReleasePollScheduleTest {
    @Test public void initialCheckIsImmediateAndForegroundResumeDoesNotCatchUp() {
        assertEquals(0, GiftReleasePollSchedule.delay(10_000, 0, 0, 0));
        assertEquals(59_000, GiftReleasePollSchedule.delay(11_000, 10_000, 0, 0));
        assertEquals(0, GiftReleasePollSchedule.delay(180_000, 10_000, 0, 0));
    }

    @Test public void respectsTheLongestOfTheOrdinaryAndServerDeadlines() {
        assertEquals(170_000, GiftReleasePollSchedule.delay(90_000, 60_000, 170_000, 220_000));
        assertEquals(130_000, GiftReleasePollSchedule.delay(90_000, 60_000, 5_000, 220_000));
        assertEquals(30_000, GiftReleasePollSchedule.delay(90_000, 60_000, 0, 0));
    }

    @Test public void waitsOnlyForTheRestOfTheNativeCacheMinute() {
        assertEquals(1, GiftReleasePollSchedule.nativeFreshnessDelay(true, 69_999, 10_000));
        assertEquals(0, GiftReleasePollSchedule.nativeFreshnessDelay(true, 70_000, 10_000));
        assertEquals(60_000, GiftReleasePollSchedule.nativeFreshnessDelay(true, 9_000, 10_000));
        assertEquals(0, GiftReleasePollSchedule.nativeFreshnessDelay(false, 20_000, 10_000));
    }

    @Test public void fullBaselineCanRecoverAfterAnUnusableFirstAttempt() {
        assertTrue(GiftReleasePollSchedule.baselineRefreshDue(10_000, 0));
        assertFalse(GiftReleasePollSchedule.baselineRefreshDue(70_000, 10_000));
        assertFalse(GiftReleasePollSchedule.baselineRefreshDue(909_999, 10_000));
        assertTrue(GiftReleasePollSchedule.baselineRefreshDue(910_000, 10_000));
        assertFalse(GiftReleasePollSchedule.baselineRefreshDue(0, 0));
        assertTrue(GiftReleasePollSchedule.baselineRefreshDue(9_000, 10_000));
    }

    @Test public void nativeHashThatAdvancedWhilePausedNeedsAFullVector() {
        assertTrue(GiftReleasePollSchedule.isReconciled(true, 101, 101));
        assertFalse(GiftReleasePollSchedule.isReconciled(true, 101, 102));
        assertTrue(GiftReleasePollSchedule.isReconciled(true, 102, 102));
        assertFalse(GiftReleasePollSchedule.isReconciled(true, null, 102));
        assertFalse(GiftReleasePollSchedule.isReconciled(false, 102, 102));
    }

    @Test public void transientFailuresBackOffAndCap() {
        assertEquals(120_000, GiftReleasePollSchedule.retryDelay(1));
        assertEquals(240_000, GiftReleasePollSchedule.retryDelay(2));
        assertEquals(480_000, GiftReleasePollSchedule.retryDelay(3));
        assertEquals(900_000, GiftReleasePollSchedule.retryDelay(4));
        assertEquals(900_000, GiftReleasePollSchedule.retryDelay(12));
    }
}
