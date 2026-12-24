package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NotificationBatchTest {
    @Test
    public void onlyReleaseResourcesOnceForEachScheduledBatch() {
        NotificationBatch batch = new NotificationBatch();
        assertFalse(batch.clear());
        batch.schedule(0, true, false);
        batch.schedule(20, false, true);
        assertTrue(batch.clear());
        assertFalse(batch.clear());
    }

    @Test
    public void burstDoesNotPostponeFirstAlert() {
        NotificationBatch batch = new NotificationBatch();
        assertEquals(350, batch.schedule(0, false, true));
        for (int time = 10; time <= 350; time += 10) {
            assertEquals(-1, batch.schedule(time, false, true));
        }
        batch.clear();
        assertEquals(350, batch.schedule(360, false, true));
    }

    @Test
    public void onlineGracePeriodCanBeShortenedButNotExtended() {
        NotificationBatch batch = new NotificationBatch();
        assertEquals(3000, batch.schedule(100, true, true));
        assertEquals(-1, batch.schedule(1000, true, false));
        assertEquals(1000, batch.schedule(1100, false, false));
        assertEquals(-1, batch.schedule(1200, true, true));
    }

    @Test
    public void silentUpdatesDoNotConsumeAnotherChatsPendingDeadline() {
        NotificationBatch batch = new NotificationBatch();
        assertFalse(batch.pending());
        assertEquals(350, batch.schedule(100, false, true));
        assertTrue(batch.pending());
        assertEquals(-1, batch.schedule(250, true, true));
        assertTrue(batch.pending());
        assertTrue(batch.clear());
        assertFalse(batch.pending());
        assertEquals(3000, batch.schedule(260, true, true));
    }

    @Test
    public void cancellationAndAccountsAreIndependent() {
        NotificationBatch a = new NotificationBatch(), b = new NotificationBatch();
        assertEquals(1000, a.schedule(0, false, false));
        assertEquals(350, b.schedule(0, false, true));
        a.clear();
        assertEquals(3000, a.schedule(20, true, true));
        assertEquals(-1, b.schedule(20, false, true));
    }

    @Test
    public void handlesNegativeAndNearOverflowTimestamps() {
        NotificationBatch overflow = new NotificationBatch();
        assertEquals(3000, overflow.schedule(Long.MAX_VALUE - 100, true, false));
        assertTrue(overflow.pending());
        assertEquals(-1, overflow.schedule(Long.MAX_VALUE - 50, false, true));
        assertTrue(overflow.clear());
        assertFalse(overflow.pending());

        NotificationBatch negative = new NotificationBatch();
        assertEquals(350, negative.schedule(-500, false, true));
        assertTrue(negative.pending());
        assertEquals(-1, negative.schedule(-400, false, true));
        assertTrue(negative.clear());
        assertFalse(negative.pending());
    }
}
