package org.telegram.messenger.forkgram;

import android.os.SystemClock;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesStorage;

/** Coalesces only optional tracker timestamp writes, never its actual catalog checks. */
public final class GiftCatalogFreshness {
    private final GiftCatalogTouchPolicy policy = new GiftCatalogTouchPolicy();

    /** Runs on UI thread, SQLite write itself stays on the account's storage queue. */
    public void onUnchanged(int account, int hash, long wallTime) {
        if (!policy.shouldPersist(hash, SystemClock.elapsedRealtime())) return;
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            SQLitePreparedStatement statement = null;
            try {
                statement = storage.getDatabase().executeFast("UPDATE star_gifts2 SET time = ? WHERE hash = ?");
                statement.bindLong(1, wallTime);
                statement.bindLong(2, hash);
                statement.step();
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (statement != null) statement.dispose();
            }
        });
    }
}
