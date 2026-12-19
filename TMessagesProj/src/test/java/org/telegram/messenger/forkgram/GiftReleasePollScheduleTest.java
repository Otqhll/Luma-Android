package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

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

    @Test public void transientFailuresBackOffAndCap() {
        assertEquals(120_000, GiftReleasePollSchedule.retryDelay(1));
        assertEquals(240_000, GiftReleasePollSchedule.retryDelay(2));
        assertEquals(480_000, GiftReleasePollSchedule.retryDelay(3));
        assertEquals(900_000, GiftReleasePollSchedule.retryDelay(4));
        assertEquals(900_000, GiftReleasePollSchedule.retryDelay(12));
    }
}
