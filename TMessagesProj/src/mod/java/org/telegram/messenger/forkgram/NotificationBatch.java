package org.telegram.messenger.forkgram;

/** One deadline per account, accessed only on Telegram's notifications queue. */
public final class NotificationBatch {
    private boolean hasPending;
    private long dueAt;

    /** A burst may advance a pending alert, but must never push the first message back. */
    public int schedule(long now, boolean otherDeviceOnline, boolean fast) {
        int delay = otherDeviceOnline ? 3000 : fast ? 350 : 1000;
        long target = now > Long.MAX_VALUE - delay ? Long.MAX_VALUE : now + delay;
        if (hasPending && dueAt <= target) return -1;
        dueAt = target;
        hasPending = true;
        return delay;
    }

    /** A silent count update in another chat must not consume a pending alert. */
    public boolean pending() {
        return hasPending;
    }

    /** Return whether there is a scheduled alert or wake lock to clean up. */
    public boolean clear() {
        if (!hasPending) return false;
        hasPending = false;
        return true;
    }
}
