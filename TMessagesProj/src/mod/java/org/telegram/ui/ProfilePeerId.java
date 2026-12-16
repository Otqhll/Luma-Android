package org.telegram.ui;

/** Telegram Bot API dialog IDs. Zero denotes an unsupported peer. See core.telegram.org/api/bots/ids. */
final class ProfilePeerId {
    private static final long CHANNEL_OFFSET = 1_000_000_000_000L;

    static long user(long id) {
        return id > 0 && id <= 0xffffffffffL ? id : 0;
    }

    static long chat(long id, boolean channel, boolean monoForum) {
        if (monoForum) {
            if (id < 1_002_147_483_649L || id > 3_000_000_000_000L) return 0;
        } else if (channel) {
            if (id <= 0 || id > 997_852_516_352L) return 0;
        } else {
            return id > 0 && id < CHANNEL_OFFSET ? -id : 0;
        }
        return -(CHANNEL_OFFSET + id);
    }

    private ProfilePeerId() {}
}
