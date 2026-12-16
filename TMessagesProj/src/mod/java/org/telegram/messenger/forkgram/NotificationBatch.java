package org.telegram.messenger.forkgram;

/** One deadline per account, accessed only on Telegram's notifications queue. */
public final class NotificationBatch {
    private long dueAt = -1;

    /** A burst may advance a pending alert, but must never push the first message back. */
    public int schedule(long now, boolean otherDeviceOnline, boolean fast) {
        int delay = otherDeviceOnline ? 3000 : fast ? 350 : 1000;
        if (dueAt >= 0 && dueAt <= now + delay) return -1;
        dueAt = now + delay;
        return delay;
    }

    /** A silent count update in another chat must not consume a pending alert. */
    public boolean pending() {
        return dueAt >= 0;
    }

    /** Return whether there is a scheduled alert or wake lock to clean up. */
    public boolean clear() {
        if (dueAt < 0) return false;
        dueAt = -1;
        return true;
    }
}
