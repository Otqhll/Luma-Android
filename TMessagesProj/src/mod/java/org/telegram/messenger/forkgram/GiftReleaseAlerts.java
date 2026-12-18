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

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.Stars.StarsController;

import java.util.List;

/** Local, explicitly enabled per logged-in account. Catalog reads only; no purchase, bid, or resale RPC. */
public final class GiftReleaseAlerts {
    private static final String ENABLED = "luma_gift_alerts_v1";
    private static final String SEEN = "luma_gift_types_seen_v1";
    private static final String WAIT = "luma_gift_alerts_wait_until_v1";
    private static final String CHANNEL = "luma_gift_releases_v1";
    private static final String TAG = "luma.gift.releases";
    private static final long INTERVAL = 15 * 60 * 1000L;
    private static final long[] slotOwner = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] lastTick = new long[UserConfig.MAX_ACCOUNT_COUNT];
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
        if (UserConfig.selectedAccount != account || !storeAvailable(account) || !canNotify(true)) return false;
        if (!enabled(account)) {
            generation[account]++;
            prefs(account).edit().remove(SEEN).putLong(ENABLED, UserConfig.getInstance(account).getClientUserId()).apply();
        }
        foreground(account);
        return true;
    }

    public static void reset(int account) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return;
        generation[account]++;
        // The server-imposed cooldown is transport state, not tracking history. Keep it until expiry
        // or normal account logout, including when a user disables and re-enables after a restart.
        prefs(account).edit().remove(ENABLED).remove(SEEN).apply();
        if (active == account) pause();
        cancelNotification(account);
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
        if (ApplicationLoader.mainInterfacePaused || UserConfig.selectedAccount != account || !enabled(account)) return;
        if (!ModPrivacy.isVisibleActivatedAccount(account)) return;
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (slotOwner[account] != owner) {
            slotOwner[account] = owner;
            lastTick[account] = 0;
            elapsedNotBefore[account] = 0;
        }
        active = account;
        tick();
    }

    private static void tick() {
        int account = active;
        if (account < 0 || ApplicationLoader.mainInterfacePaused || UserConfig.selectedAccount != account
                || !enabled(account) || !ModPrivacy.isVisibleActivatedAccount(account)) { pause(); return; }
        long now = SystemClock.elapsedRealtime();
        // Keep the cadence across rapid pause/resume, account switches and off/on taps; normal store
        // refreshes can deliver a result sooner. No scheduled jobs when the app is in background.
        long delay = lastTick[account] == 0 ? 0 : INTERVAL - (now - lastTick[account]);
        if (delay <= 0) {
            lastTick[account] = Math.max(1L, now);
            long serverWait = remainingWait(account, now);
            if (serverWait > 0) {
                AndroidUtilities.runOnUIThread(tick, serverWait);
                return;
            }
            if (canNotify(false) && storeAvailable(account)) StarsController.getInstance(account).loadStarGifts();
            delay = INTERVAL;
        }
        AndroidUtilities.runOnUIThread(tick, delay);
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
            delay = INTERVAL;
        }
        if (delay > 0) elapsedNotBefore[account] = nowElapsed + delay;
        return delay;
    }

    public static void onRemoteError(int account, Session request, String error) {
        if (!current(account, request)) return;
        long ms = GiftReleaseLedger.waitMillis(error);
        if (ms == 0) return;
        long remaining = Math.max(remainingWait(account, SystemClock.elapsedRealtime()), ms);
        elapsedNotBefore[account] = SystemClock.elapsedRealtime() + remaining;
        prefs(account).edit().putLong(WAIT, System.currentTimeMillis() + remaining).apply();
    }

    public static final class Session {
        final long owner;
        final int generation;
        Session(long owner, int generation) { this.owner = owner; this.generation = generation; }
    }

    public static Session capture(int account) {
        if (UserConfig.selectedAccount != account || !enabled(account) || !storeAvailable(account)) return null;
        return new Session(UserConfig.getInstance(account).getClientUserId(), generation[account]);
    }

    private static boolean current(int account, Session request) {
        return request != null && request.owner != 0 && UserConfig.selectedAccount == account
                && enabled(account) && generation[account] == request.generation
                && request.owner == UserConfig.getInstance(account).getClientUserId() && storeAvailable(account);
    }

    public static void received(int account, Session request, List<TL_stars.StarGift> catalog) {
        // No cache events or failed replies call here. Validate the requesting consent/account again.
        if (!current(account, request) || catalog == null) return;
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
        if (!ledger.shouldSave()) return;
        p.edit().putStringSet(SEEN, ledger.history).apply();
        if (ledger.newCount > 0 && canNotify(true)) {
            try {
                post(account);
            } catch (RuntimeException unavailableSystemService) {
                // A notification permission, channel or binder may disappear after the preflight.
                // Never crash the stock loader or retry already recorded/possibly stale releases.
            }
        }
    }

    private static void post(int account) {
        Context c = ApplicationLoader.applicationContext;
        NotificationCompat.Builder note = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle(LocaleController.getString(R.string.ModGiftAlertsTitle))
                .setContentText(LocaleController.getString(R.string.ModGiftAlertsMessage))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true).setOnlyAlertOnce(false);
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open != null) {
            note.setContentIntent(PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE));
        }
        NotificationManagerCompat.from(c).notify(TAG, account, note.build());
    }
}
