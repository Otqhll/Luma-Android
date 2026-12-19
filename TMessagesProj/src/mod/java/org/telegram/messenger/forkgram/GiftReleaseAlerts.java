package org.telegram.messenger.forkgram;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.net.Uri;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.Stars.StarsController;

import java.util.List;

/** Local, explicitly enabled per logged-in account. Catalog reads only; no purchase, bid, or resale RPC. */
public final class GiftReleaseAlerts {
    private static final String ENABLED = "luma_gift_alerts_v1";
    private static final String SEEN = "luma_gift_types_seen_v1";
    private static final String RECONCILED_HASH = "luma_gift_ledger_hash_v1";
    private static final String OLD_INITIAL_QUERY = "luma_gift_initial_query_v1";
    private static final String BASELINE_QUERY_AT = "luma_gift_baseline_query_at_v1";
    private static final String WAIT = "luma_gift_alerts_wait_until_v1";
    private static final String CHANNEL = "luma_gift_releases_v1";
    private static final String TAG = "luma.gift.releases";
    private static final int OPEN_APP = 0x4c475246; // separate identity from stock notification PendingIntents
    private static final long INVALID_WAIT_FALLBACK = 15 * 60 * 1000L;
    private static final long[] verifiedAt = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] slotOwner = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] lastTick = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int[] failures = new int[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] retryNotBefore = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] elapsedNotBefore = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int[] generation = new int[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Runnable tick = GiftReleaseAlerts::tick;
    private static int active = -1;

    private GiftReleaseAlerts() {}

    // UserConfig clears these private preferences on logout. Read only our own keys, never enumerate.
    private static SharedPreferences prefs(int account) { return UserConfig.getInstance(account).getPreferences(); }

    public static boolean enabled(int account) {
        if (!UserConfig.isValidAccount(account)) return false;
        try {
            long owner = UserConfig.getInstance(account).getClientUserId();
            return owner != 0 && prefs(account).getLong(ENABLED, 0) == owner;
        } catch (ClassCastException corruptPreference) {
            // Corrupt local settings cannot grant consent.
            return false;
        }
    }

    public static long consentVersion(int account) {
        return generation[account];
    }

    /** The app passcode is distinct from Android lock-screen visibility and hidden account slots. */
    public static boolean foregroundUnlocked(int account) {
        return UserConfig.selectedAccount == account && !ApplicationLoader.mainInterfacePaused
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && (SharedConfig.passcodeHash.isEmpty() || !AndroidUtilities.needShowPasscode());
    }

    public static boolean storeAvailable(int account) {
        if (!ModPrivacy.isVisibleActivatedAccount(account)) return false;
        // Respect the same Telegram account/server rollout flags as its own store UI.
        final org.telegram.messenger.AppGlobalConfig c = MessagesController.getInstance(account).config;
        return c.starsGiftsEnabled.get() && !c.stargiftsBlocked.get();
    }

    public static boolean canNotify(boolean createChannel) {
        try {
            return canNotifyInternal(createChannel);
        } catch (RuntimeException unavailableSystemService) {
            return false;
        }
    }

    private static boolean canNotifyInternal(boolean createChannel) {
        Context c = ApplicationLoader.applicationContext;
        if (c == null || (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED)) return false;
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            if (m == null) return false;
            NotificationChannel channel = m.getNotificationChannel(CHANNEL);
            if (createChannel && channel == null) {
                m.createNotificationChannel(new NotificationChannel(CHANNEL,
                        LocaleController.getString(R.string.ModGiftAlertsTitle), NotificationManager.IMPORTANCE_DEFAULT));
                channel = m.getNotificationChannel(CHANNEL);
            }
            return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        }
        return true;
    }

    // All entry points run on the UI thread; StarsController dispatches its callbacks there.
    public static boolean enable(int account) {
        if (!foregroundUnlocked(account) || !storeAvailable(account) || !canNotify(true)) return false;
        if (!enabled(account)) {
            generation[account]++;
            verifiedAt[account] = 0;
            prefs(account).edit().remove(SEEN).remove(RECONCILED_HASH).remove(OLD_INITIAL_QUERY).remove(BASELINE_QUERY_AT)
                    .putLong(ENABLED, UserConfig.getInstance(account).getClientUserId()).apply();
        }
        foreground(account);
        return true;
    }

    public static void reset(int account) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return;
        generation[account]++;
        // The server-imposed cooldown is transport state, not tracking history. Keep it until expiry
        // or normal account logout, including when a user disables and re-enables after a restart.
        prefs(account).edit().remove(ENABLED).remove(SEEN).remove(RECONCILED_HASH).remove(OLD_INITIAL_QUERY).remove(BASELINE_QUERY_AT).apply();
        verifiedAt[account] = 0;
        if (active == account) pause();
        cancelNotification(account);
        changed(account);
    }

    public static void cancelNotification(int account) {
        try {
            Context c = ApplicationLoader.applicationContext;
            if (c != null) NotificationManagerCompat.from(c).cancel(TAG, account);
        } catch (RuntimeException unavailableSystemService) {
            // Optional Luma notifications must never block Telegram logout.
        }
    }

    public static void pause() {
        active = -1;
        AndroidUtilities.cancelRunOnUIThread(tick);
    }

    public static void foreground(int account) {
        pause();
        if (!foregroundUnlocked(account) || !enabled(account)) return;
        if (!ModPrivacy.isVisibleActivatedAccount(account)) return;
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (slotOwner[account] != owner) {
            slotOwner[account] = owner;
            verifiedAt[account] = 0;
            lastTick[account] = 0;
            elapsedNotBefore[account] = 0;
            retryNotBefore[account] = 0;
            failures[account] = 0;
        }
        active = account;
        tick();
    }

    private static void tick() {
        int account = active;
        if (account < 0 || !foregroundUnlocked(account)
                || !enabled(account) || !ModPrivacy.isVisibleActivatedAccount(account)) { pause(); return; }
        final long now = SystemClock.elapsedRealtime();
        final long delay = GiftReleasePollSchedule.delay(now, lastTick[account], remainingWait(account, now),
                retryNotBefore[account]);
        if (delay > 0) {
            AndroidUtilities.runOnUIThread(tick, delay);
            return;
        }
        // Never enqueue a background/offline request or invalidate the native hash/cache. The
        // normal loader keeps a single request in flight and its transport enforces flood waits.
        if (canNotify(false) && storeAvailable(account) && ApplicationLoader.isNetworkOnline()) {
            final StarsController catalog = StarsController.getInstance(account);
            if (!catalog.giftsLoading) {
                long nativeDelay = GiftReleasePollSchedule.nativeFreshnessDelay(catalog.giftsLoaded,
                        System.currentTimeMillis(), catalog.giftsRemoteTime);
                if (nativeDelay > 0) {
                    AndroidUtilities.runOnUIThread(tick, nativeDelay);
                    return;
                }
                lastTick[account] = Math.max(1L, now);
                catalog.loadStarGifts();
            } else {
                lastTick[account] = Math.max(1L, now);
            }
        } else {
            lastTick[account] = Math.max(1L, now);
        }
        AndroidUtilities.runOnUIThread(tick, GiftReleasePollSchedule.INTERVAL);
    }

    private static long remainingWait(int account, long nowElapsed) {
        // Within a process a clock change must neither bypass a server wait nor stretch it forever.
        // On cold start use the saved deadline once, then use an elapsed-time clock again.
        if (elapsedNotBefore[account] != 0) return Math.max(0, elapsedNotBefore[account] - nowElapsed);
        long delay;
        try {
            long wall = prefs(account).getLong(WAIT, 0);
            delay = Math.min(1000L * Integer.MAX_VALUE, Math.max(0, wall - System.currentTimeMillis()));
            if (wall != 0 && delay == 0) prefs(account).edit().remove(WAIT).apply();
        } catch (ClassCastException corruptWait) {
            delay = INVALID_WAIT_FALLBACK;
        }
        if (delay > 0) elapsedNotBefore[account] = nowElapsed + delay;
        return delay;
    }

    private static boolean sameTransportOwner(int account, Session request) {
        return request != null && request.account == account && request.owner != 0
                && request.owner == UserConfig.getInstance(account).getClientUserId();
    }

    private static void reschedule(int account, long now) {
        if (active != account || !foregroundUnlocked(account) || !enabled(account)) return;
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, Math.max(1L, GiftReleasePollSchedule.delay(now, lastTick[account],
                remainingWait(account, now), retryNotBefore[account])));
    }

    public static void onRemoteSuccess(int account, Session request) {
        if (!sameTransportOwner(account, request)) return;
        final long now = SystemClock.elapsedRealtime();
        failures[account] = 0;
        retryNotBefore[account] = 0;
        // The native one-minute freshness timer starts at the response, not the request.
        lastTick[account] = Math.max(1L, now);
        reschedule(account, now);
    }

    public static void onRemoteError(int account, Session request, String error) {
        if (!sameTransportOwner(account, request)) return;
        final long now = SystemClock.elapsedRealtime();
        final long ms = GiftReleaseLedger.waitMillis(error);
        lastTick[account] = Math.max(1L, now);
        if (ms > 0) {
            final long remaining = Math.max(remainingWait(account, now), ms);
            elapsedNotBefore[account] = now + remaining;
            prefs(account).edit().putLong(WAIT, System.currentTimeMillis() + remaining).apply();
        } else {
            failures[account] = Math.min(4, failures[account] + 1);
            retryNotBefore[account] = now + GiftReleasePollSchedule.retryDelay(failures[account]);
        }
        reschedule(account, now);
        // Keep transport state even if the request finished after locking or disabling alerts.
        if (active == account && foregroundUnlocked(account) && enabled(account)) changed(account);
    }

    /** Local UI status only. No account IDs, gift history or check times leave this device. */
    public static boolean hasBaseline(int account) {
        if (!enabled(account)) return false;
        try {
            java.util.Set<String> ids = prefs(account).getStringSet(SEEN, null);
            return ids != null && !ids.isEmpty();
        } catch (ClassCastException corruptHistory) {
            return false;
        }
    }

    public static long lastVerified(int account) {
        return enabled(account) && slotOwner[account] == UserConfig.getInstance(account).getClientUserId()
                ? verifiedAt[account] : 0;
    }

    public static long nextAllowedAt(int account) {
        if (!enabled(account)) return 0;
        long nowWall = System.currentTimeMillis();
        long remaining;
        long currentOwner = UserConfig.getInstance(account).getClientUserId();
        if (slotOwner[account] == currentOwner && elapsedNotBefore[account] != 0) {
            remaining = Math.max(0, elapsedNotBefore[account] - SystemClock.elapsedRealtime());
        } else {
            // Status is a read-only snapshot, not an entry point for the transport wait clock.
            try {
                long savedUntil = prefs(account).getLong(WAIT, 0);
                remaining = Math.min(1000L * Integer.MAX_VALUE, Math.max(0, savedUntil - nowWall));
            } catch (ClassCastException corruptWait) {
                remaining = INVALID_WAIT_FALLBACK;
            }
        }
        return remaining > 0 ? nowWall + remaining : 0;
    }

    public static long nextRetryAt(int account) {
        if (!enabled(account) || slotOwner[account] != UserConfig.getInstance(account).getClientUserId()) return 0;
        long remaining = retryNotBefore[account] - SystemClock.elapsedRealtime();
        return remaining > 0 ? System.currentTimeMillis() + remaining : 0;
    }

    private static void changed(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.lumaGiftReleaseStatusChanged);
    }

    /** User-tapped route only; this returns an Intent and grants no permission by itself. */
    public static Intent androidSettings(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager manager = c.getSystemService(NotificationManager.class);
                NotificationChannel channel = manager == null ? null : manager.getNotificationChannel(CHANNEL);
                if (NotificationManagerCompat.from(c).areNotificationsEnabled() && channel != null
                        && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                    return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL);
                }
            } catch (RuntimeException unavailableSystemService) {
                // App notification settings are still a useful fallback.
            }
            return new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        }
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null));
    }

    public static final class Session {
        final int account, generation;
        final long owner;
        Session(int account, long owner, int generation) { this.account = account; this.owner = owner; this.generation = generation; }
    }

    public static Session capture(int account) {
        if (active != account || !foregroundUnlocked(account) || !enabled(account) || !storeAvailable(account)) return null;
        return new Session(account, UserConfig.getInstance(account).getClientUserId(), generation[account]);
    }

    private static boolean sameConsent(int account, Session request) {
        return request != null && enabled(account) && GiftReleaseLedger.sameConsent(request.account, request.owner, request.generation,
                account, UserConfig.getInstance(account).getClientUserId(), generation[account]);
    }

    private static boolean current(int account, Session request) {
        return sameConsent(account, request) && UserConfig.selectedAccount == account && storeAvailable(account);
    }

    private static boolean live(int account, Session request) {
        return active == account && foregroundUnlocked(account) && current(account, request);
    }

    /** Reconcile from a full vector only on an already due native request; never add a poll. */
    public static int initialCatalogHash(int account, Session request, int cachedHash) {
        if (!live(account, request) || !canNotify(false) || hasReconciled(account, cachedHash)) return cachedHash;
        final long nowElapsed = SystemClock.elapsedRealtime();
        if (remainingWait(account, nowElapsed) > 0 || retryNotBefore[account] > nowElapsed) return cachedHash;
        try {
            SharedPreferences p = prefs(account);
            long nowWall = System.currentTimeMillis();
            if (!GiftReleasePollSchedule.baselineRefreshDue(nowWall, p.getLong(BASELINE_QUERY_AT, 0))) return cachedHash;
            // The native catalog may have absorbed a new hash while alerts were inactive. A hash
            // mismatch needs a real vector, not SQLite rows, but those retries are still paced.
            p.edit().putLong(BASELINE_QUERY_AT, nowWall).remove(OLD_INITIAL_QUERY).apply();
            return 0;
        } catch (RuntimeException unavailablePreferences) {
            return cachedHash; // the optional feature must never block the native catalog
        }
    }

    private static boolean hasReconciled(int account, int catalogHash) {
        try {
            SharedPreferences p = prefs(account);
            Integer reconciled = p.contains(RECONCILED_HASH) ? p.getInt(RECONCILED_HASH, 0) : null;
            return GiftReleasePollSchedule.isReconciled(hasBaseline(account), reconciled, catalogHash);
        } catch (ClassCastException corruptHash) {
            return false;
        }
    }

    public static void confirmedUnchanged(int account, Session request, int catalogHash) {
        // The hash confirms no server change, not the completeness of rows surviving in local SQLite.
        // Never feed cached entries into the ledger or set up a first baseline from this reply.
        if (live(account, request) && canNotify(false) && hasReconciled(account, catalogHash)) markVerified(account);
    }

    private static void markVerified(int account) {
        verifiedAt[account] = System.currentTimeMillis();
        changed(account);
    }

    public static void received(int account, Session request, int catalogHash, List<TL_stars.StarGift> catalog) {
        // Only a full server vector can enter the ledger. Validate the requesting consent/account again.
        // Native catalog reads still occur while Android notifications are muted. Do not mark
        // their gifts as seen, or record their hash as reconciled, until the tracker can alert.
        if (!live(account, request) || catalog == null || !canNotify(false)) return;
        SharedPreferences p = prefs(account);
        GiftReleaseLedger ledger;
        try {
            ledger = new GiftReleaseLedger(p.getStringSet(SEEN, null));
        } catch (ClassCastException corruptHistory) {
            // Treat a damaged history as first use. Never announce the entire current catalog.
            ledger = new GiftReleaseLedger(null);
        }
        int now = ConnectionsManager.getInstance(account).getCurrentTime();
        boolean premium = UserConfig.getInstance(account).isPremium();
        for (TL_stars.StarGift g : catalog) {
            if (!(g instanceof TL_stars.TL_starGift)) continue;
            ledger.offer(g.id, g.is_new, GiftReleaseLedger.available(g.auction, g.sold_out, g.limited,
                    g.availability_remains, g.limited_per_user, g.per_user_remains, g.require_premium,
                    premium, g.locked_until_date, now, g.stars));
        }
        if (!ledger.hasCatalogType() || !canNotify(false)) return;
        // The ledger and its server hash represent the same processed snapshot.
        SharedPreferences.Editor snapshot = p.edit().putInt(RECONCILED_HASH, catalogHash);
        if (ledger.shouldSave()) snapshot.putStringSet(SEEN, ledger.history);
        snapshot.apply();
        markVerified(account);
        if (ledger.newCount > 0 && canNotify(true)) {
            try {
                post(account, ledger.newCount);
            } catch (RuntimeException unavailableSystemService) {
                // A notification permission, channel or binder may disappear after the preflight.
                // Never crash the stock loader or retry already recorded/possibly stale releases.
            }
        }
    }

    private static void post(int account, int count) {
        Context c = ApplicationLoader.applicationContext;
        NotificationCompat.Builder note = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle(LocaleController.getString(R.string.ModGiftAlertsTitle))
                .setContentText(count == 1 ? LocaleController.getString(R.string.ModGiftAlertsMessage)
                        : LocaleController.formatString(R.string.ModGiftAlertsBatch, count))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true).setOnlyAlertOnce(false);
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open != null) {
            note.setContentIntent(PendingIntent.getActivity(c, OPEN_APP, open, PendingIntent.FLAG_IMMUTABLE));
        }
        NotificationManagerCompat.from(c).notify(TAG, account, note.build());
    }
}
