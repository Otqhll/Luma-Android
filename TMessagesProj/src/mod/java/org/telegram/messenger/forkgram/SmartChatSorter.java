package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.support.LongSparseIntArray;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.FilterCreateActivity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;

/**
 * Local smart assistant engine ("Бот-сортировщик чатов"):
 * - Tracks channel visits cleanly per account
 * - Scans main screen broadcast channels that are rarely opened (runs ONLY on explicit user request)
 * - Moves selected rare channels out of Main Screen (to Archive folder_id=1), mutes their notifications,
 *   and organizes them into a dedicated server-synced Telegram Folder ("Редкие каналы") with 1-tap undo.
 */
public class SmartChatSorter {

    public static final int MODE_GENTLE = 0;
    public static final int MODE_SMART = 1;
    public static final int MODE_STRICT = 2;

    private static final String KEY_FOLDER_ID = "luma_sorter_folder";
    private static final String KEY_FOLDER_STAMP = "luma_sorter_folder_stamp";
    private static final String KEY_SORTED_IDS = "luma_sorter_archived_ids";
    private static final String VISITS = "luma_sorter_visit_";
    private static final String VISIT_COUNT = "luma_sorter_visit_count_";
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    public static class Candidate {
        public long dialogId;
        public TLRPC.Chat chat;
        public String title;
        public int unreadCount;
        public int daysSinceVisit; // -1 if never visited locally
        public int visitCount;
        public boolean alreadyMuted;
        public String reason;
        public int score;
        public boolean selected = true;
    }

    public static class SortResult {
        public int sortedCount;
        public boolean folderUpdated;
        public boolean folderLimitReached;
        public boolean selectionChanged;
        public boolean serverRejected;
    }

    private static SharedPreferences prefs(int account) {
        if (ApplicationLoader.applicationContext == null || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) {
            return null;
        }
        // The native logout path clears this account's private preferences before slot reuse.
        return UserConfig.getInstance(account).getPreferences();
    }

    /**
     * Records a channel/group visit in O(1) async SharedPreferences write.
     */
    public static void recordDialogVisit(int account, long dialogId) {
        if (!UserConfig.isValidAccount(account) || !DialogObject.isChatDialog(dialogId)) {
            return;
        }
        SharedPreferences p = prefs(account);
        if (p == null) {
            return;
        }
        int prevCount = 0;
        try {
            prevCount = p.getInt(VISIT_COUNT + dialogId, 0);
        } catch (ClassCastException ignored) {
            // Corrupted count preference is overwritten with a fresh integer count below.
        }
        int nextCount = prevCount < 0 ? 1 : (prevCount < Integer.MAX_VALUE ? prevCount + 1 : Integer.MAX_VALUE);
        p.edit()
                .putLong(VISITS + dialogId, System.currentTimeMillis())
                .putInt(VISIT_COUNT + dialogId, nextCount)
                .apply();
    }

    /**
     * Scans Main Screen broadcast channels (folder_id == 0, non-pinned) and ranks rarely-opened ones.
     */
    public static ArrayList<Candidate> scanRareChannels(int account, int mode) {
        ArrayList<Candidate> out = new ArrayList<>();
        if (!UserConfig.isValidAccount(account)) {
            return out;
        }
        AccountInstance acc = AccountInstance.getInstance(account);
        MessagesController mc = acc.getMessagesController();
        SharedPreferences p = prefs(account);
        if (p == null) {
            return out;
        }
        long now = System.currentTimeMillis();

        ArrayList<TLRPC.Dialog> mainDialogs = mc.getDialogs(0);
        if (mainDialogs == null || mainDialogs.isEmpty()) {
            return out;
        }

        int normalizedMode = (mode == MODE_GENTLE || mode == MODE_SMART || mode == MODE_STRICT) ? mode : MODE_SMART;
        int unreadThreshold = normalizedMode == MODE_GENTLE ? 40 : (normalizedMode == MODE_SMART ? 12 : 5);
        int daysThreshold = normalizedMode == MODE_GENTLE ? 14 : (normalizedMode == MODE_SMART ? 7 : 3);
        int unvisitedUnreadThreshold = normalizedMode == MODE_GENTLE ? 20 : (normalizedMode == MODE_SMART ? 8 : 5);

        int nonPinnedRank = 0;
        for (int i = 0; i < mainDialogs.size(); i++) {
            TLRPC.Dialog d = mainDialogs.get(i);
            if (d == null || d.pinned || d.folder_id != 0) {
                continue;
            }
            int currentRank = nonPinnedRank++;
            if (!DialogObject.isChatDialog(d.id)) {
                continue;
            }
            TLRPC.Chat chat = mc.getChat(-d.id);
            if (chat == null || chat.left || chat.kicked || !ChatObject.isChannelAndNotMegaGroup(chat)) {
                continue;
            }

            int unread = Math.max(0, mc.getDialogUnreadCount(d));
            long lastVisitMs = 0L;
            int visits = 0;
            try {
                lastVisitMs = p.getLong(VISITS + d.id, 0L);
            } catch (ClassCastException ignored) {
                // Ignore corrupted visit timestamp entry rather than aborting scan.
            }
            try {
                visits = Math.max(0, p.getInt(VISIT_COUNT + d.id, 0));
            } catch (ClassCastException ignored) {
                // Ignore corrupted visit counter entry rather than aborting scan.
            }
            long daysRaw = lastVisitMs > 0L ? Math.max(0L, (now - lastVisitMs) / DAY_MS) : -1L;
            int daysSince = daysRaw >= 0L ? (int) Math.min(Integer.MAX_VALUE, daysRaw) : -1;
            boolean muted = mc.isDialogMuted(d.id, 0);
            int postGap = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, (long) d.top_message - d.read_inbox_max_id));

            // Always protect active/recently-read channels across ALL modes (including Strict)
            if (daysSince >= 0 && daysSince < daysThreshold && unread < unreadThreshold * 3) {
                continue;
            }
            // Protect top active channels with no unread backlog
            if (currentRank < 6 && unread == 0 && postGap <= 1) {
                continue;
            }
            // Never mark already-read channels with zero unread backlog just because visits == 0
            if (unread == 0 && postGap == 0 && daysSince < daysThreshold) {
                continue;
            }

            boolean qualifies = false;
            int score = 0;

            if (unread >= unreadThreshold) {
                qualifies = true;
                score += (int) Math.min(500L, unread * 3L);
            }
            if (daysSince >= daysThreshold) {
                qualifies = true;
                score += Math.min(1000, daysSince) * 18;
            }
            if (daysSince < 0 && (unread >= unvisitedUnreadThreshold || postGap >= Math.max(8, unreadThreshold))) {
                qualifies = true;
                score += 65 + (int) Math.min(350L, Math.max(unread, postGap) * 2L);
            }
            if (muted && unread >= Math.max(4, unreadThreshold / 2) && visits <= 1) {
                qualifies = true;
                score += 40;
            }

            if (!qualifies) {
                continue;
            }
            if (visits > 3 && daysSince >= 0 && daysSince < daysThreshold * 2 && unread < unreadThreshold * 3) {
                continue;
            }

            Candidate c = new Candidate();
            c.dialogId = d.id;
            c.chat = chat;
            c.title = !TextUtils.isEmpty(chat.title) ? chat.title : ("Channel " + (-d.id));
            c.unreadCount = unread;
            c.daysSinceVisit = daysSince;
            c.visitCount = visits;
            c.alreadyMuted = muted;
            c.score = score;
            c.reason = buildReason(unread, daysSince);
            out.add(c);
        }

        Collections.sort(out, (a, b) -> Integer.compare(b.score, a.score));
        return out;
    }

    private static String buildReason(int unread, int daysSince) {
        if (daysSince >= 2 && unread > 0) {
            return LocaleController.formatString(R.string.ChatSorterReasonDaysUnread, daysSince, unread);
        } else if (daysSince >= 2) {
            return LocaleController.formatString(R.string.ChatSorterReasonDaysOnly, daysSince);
        } else if (unread > 0) {
            return LocaleController.formatString(R.string.ChatSorterReasonUnreadOnly, unread);
        } else {
            return LocaleController.getString(R.string.ChatSorterReasonNoVisits);
        }
    }

    /**
     * Executes the user-requested sorting:
     * 1) Mutes notifications (optional)
     * 2) Moves selected channels to Archive (folder_id = 1) so they disappear from Main Screen
     * 3) Creates or updates a dedicated Telegram folder ("Редкие каналы") containing them
     */
    public static void applySorting(
            BaseFragment fragment,
            ArrayList<Long> selectedIds,
            boolean muteNotifications,
            boolean hideFromMainScreen,
            Utilities.Callback<SortResult> onDone
    ) {
        SortResult result = new SortResult();
        if (fragment == null || selectedIds == null || selectedIds.isEmpty()) {
            if (onDone != null) {
                onDone.run(result);
            }
            return;
        }

        int account = fragment.getCurrentAccount();
        if (!UserConfig.isValidAccount(account)) {
            result.selectionChanged = true;
            if (onDone != null) onDone.run(result);
            return;
        }
        MessagesController mc = MessagesController.getInstance(account);
        NotificationsController nc = NotificationsController.getInstance(account);
        SharedPreferences p = prefs(account);
        if (p == null) {
            result.serverRejected = true;
            if (onDone != null) onDone.run(result);
            return;
        }

        final long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner == 0 || fragment.getParentActivity() == null || !selectionStillEligible(mc, selectedIds)) {
            result.selectionChanged = true;
            if (onDone != null) onDone.run(result);
            return;
        }
        final ArrayList<Long> selection = new ArrayList<>(new LinkedHashSet<>(selectedIds));
        final String folderName = LocaleController.getString(R.string.ChatSorterFolderName);
        MessagesController.DialogFilter targetFilter = findRareChannelsFilter(account);

        boolean isPremium = UserConfig.getInstance(account).isPremium();
        int maxFolders = isPremium ? mc.config.dialogFiltersLimitPremium.get() : mc.config.dialogFiltersLimitDefault.get();
        int maxChats = isPremium ? mc.config.dialogFiltersChatsLimitPremium.get() : mc.config.dialogFiltersChatsLimitDefault.get();
        if (maxChats <= 0) {
            maxChats = 100;
        }
        if (maxFolders <= 0) {
            maxFolders = 10;
        }

        boolean creatingNew = (targetFilter == null);
        if (creatingNew) {
            int existingCustom = 0;
            ArrayList<MessagesController.DialogFilter> filters = mc.getDialogFilters();
            if (filters != null) {
                for (int i = 0; i < filters.size(); i++) {
                    MessagesController.DialogFilter df = filters.get(i);
                    if (df != null && !df.isDefault()) {
                        existingCustom++;
                    }
                }
            }
            if (existingCustom >= maxFolders) {
                result.folderUpdated = false;
                result.folderLimitReached = true;
                if (onDone != null) {
                    onDone.run(result);
                }
                return;
            }
            targetFilter = new MessagesController.DialogFilter();
            targetFilter.id = 2;
            while (mc.dialogFiltersById.get(targetFilter.id) != null) {
                targetFilter.id++;
            }
            targetFilter.name = folderName;
            targetFilter.color = 4; // Cyan accent
            targetFilter.flags = 0; // Explicit alwaysShow list; exclude_archived = false so archived rare channels show here!
        }

        ArrayList<Long> mergedAlwaysShow = SorterFolderPlan.mergeWithinLimit(targetFilter.alwaysShow, selection, maxChats);
        if (mergedAlwaysShow == null) {
            result.folderLimitReached = true;
            if (onDone != null) onDone.run(result);
            return;
        }

        ArrayList<Long> neverShow = targetFilter.neverShow != null ? new ArrayList<>(targetFilter.neverShow) : new ArrayList<>();
        LongSparseIntArray pinned = targetFilter.pinnedDialogs != null ? targetFilter.pinnedDialogs.clone() : new LongSparseIntArray();
        // Ensure EXCLUDE_ARCHIVED is cleared so archived rare channels appear inside this folder!
        int flags = targetFilter.flags & ~MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_ARCHIVED;
        final MessagesController.DialogFilter intendedFilter = targetFilter;
        FilterCreateActivity.saveFilterToServerChecked(
                intendedFilter,
                flags,
                creatingNew ? folderName : intendedFilter.name,
                intendedFilter.entities != null ? new ArrayList<>(intendedFilter.entities) : new ArrayList<>(),
                intendedFilter.title_noanimate,
                intendedFilter.color,
                mergedAlwaysShow,
                neverShow,
                pinned,
                creatingNew,
                fragment,
                () -> {
                    if (!UserConfig.isValidAccount(account) || UserConfig.getInstance(account).getClientUserId() != owner) {
                        result.serverRejected = true;
                        if (onDone != null) onDone.run(result);
                        return;
                    }
                    p.edit().putInt(KEY_FOLDER_ID, intendedFilter.id)
                            .putString(KEY_FOLDER_STAMP, stamp(intendedFilter)).apply();
                    result.folderUpdated = true;
                    // Do not archive/mute stale selections after waiting for the server.
                    if (selectionStillEligible(mc, selection)) {
                        if (muteNotifications) {
                            for (long did : selection) if (!mc.isDialogMuted(did, 0)) nc.muteDialog(did, 0, true);
                        }
                        if (hideFromMainScreen) {
                            mc.addDialogToFolder(new ArrayList<>(selection), 1, -1, null, 0);
                            appendSavedSortedIds(p, selection);
                        }
                        result.sortedCount = selection.size();
                    } else {
                        result.selectionChanged = true;
                    }
                    org.telegram.messenger.NotificationCenter.getInstance(account).postNotificationName(
                            org.telegram.messenger.NotificationCenter.dialogFiltersUpdated);
                    org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                            org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork);
                    if (onDone != null) onDone.run(result);
                },
                () -> {
                    result.serverRejected = true;
                    if (onDone != null) onDone.run(result);
                }
        );
    }

    private static boolean selectionStillEligible(MessagesController mc, ArrayList<Long> ids) {
        for (Long did : ids) {
            if (did == null || !DialogObject.isChatDialog(did)) return false;
            TLRPC.Dialog dialog = mc.getDialog(did);
            TLRPC.Chat chat = mc.getChat(-did);
            if (dialog == null || dialog.pinned || dialog.folder_id != 0 || chat == null
                    || chat.left || chat.kicked || !ChatObject.isChannelAndNotMegaGroup(chat)) return false;
        }
        return !ids.isEmpty();
    }

    private static String stamp(MessagesController.DialogFilter f) {
        if (f == null || f.name == null) return "";
        return SorterFolderPlan.stamp(f.name, f.color, f.flags, f.alwaysShow, f.neverShow, f.pinnedDialogs != null && f.pinnedDialogs.size() != 0);
    }

    public static MessagesController.DialogFilter findRareChannelsFilter(int account) {
        if (!UserConfig.isValidAccount(account)) return null;
        SharedPreferences p = prefs(account);
        if (p == null) return null;
        MessagesController mc = MessagesController.getInstance(account);
        int id;
        String expected;
        try {
            id = p.getInt(KEY_FOLDER_ID, -1);
            expected = p.getString(KEY_FOLDER_STAMP, "");
        } catch (ClassCastException ignored) {
            return null;
        }
        MessagesController.DialogFilter f = id >= 2 ? mc.dialogFiltersById.get(id) : null;
        // A matching title (or reused numeric ID) is not ownership.
        return f != null && !f.isDefault() && !TextUtils.isEmpty(expected) && expected.equals(stamp(f)) ? f : null;
    }

    public static int getPreviouslySortedCount(int account) {
        return restorable(account).size();
    }

    private static ArrayList<Long> restorable(int account) {
        ArrayList<Long> result = new ArrayList<>();
        if (!UserConfig.isValidAccount(account)) return result;
        SharedPreferences p = prefs(account);
        if (p == null) return result;
        MessagesController mc = MessagesController.getInstance(account);
        for (long id : loadSavedSortedIds(p)) {
            TLRPC.Dialog dialog = mc.getDialog(id);
            if (DialogObject.isChatDialog(id) && dialog != null && dialog.folder_id == 1 && !dialog.pinned) result.add(id);
        }
        return result;
    }

    public static int restoreSortedChannels(BaseFragment fragment) {
        return fragment == null ? 0 : restoreSortedChannels(fragment.getCurrentAccount());
    }

    public static int restoreSortedChannels(int account) {
        if (!UserConfig.isValidAccount(account)) return 0;
        ArrayList<Long> ids = restorable(account);
        if (ids.isEmpty()) return 0;
        final SharedPreferences p = prefs(account);
        if (p == null) return 0;
        MessagesController.getInstance(account).addDialogToFolder(ids, 0, -1, null, 0);
        // Do not touch custom folders or forget tracked chats absent from the current cache.
        final ArrayList<Long> remaining = loadSavedSortedIds(p);
        remaining.removeAll(ids);
        saveSortedIds(p, remaining);
        org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork);
        return ids.size();
    }

    private static ArrayList<Long> loadSavedSortedIds(SharedPreferences p) {
        ArrayList<Long> out = new ArrayList<>();
        if (p == null) {
            return out;
        }
        String raw;
        try {
            raw = p.getString(KEY_SORTED_IDS, "");
        } catch (ClassCastException ignored) {
            return out;
        }
        if (TextUtils.isEmpty(raw)) {
            return out;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                long parsed = Long.parseLong(trimmed);
                if (DialogObject.isChatDialog(parsed)) {
                    out.add(parsed);
                }
            } catch (NumberFormatException ignored) {
                // Skip malformed token so valid tracked IDs remain restorable.
            }
        }
        return out;
    }

    private static void appendSavedSortedIds(SharedPreferences p, ArrayList<Long> newIds) {
        LinkedHashSet<Long> set = new LinkedHashSet<>(loadSavedSortedIds(p));
        set.addAll(newIds);
        saveSortedIds(p, set);
    }

    private static void saveSortedIds(SharedPreferences p, Collection<Long> ids) {
        if (ids.isEmpty()) {
            p.edit().remove(KEY_SORTED_IDS).apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        p.edit().putString(KEY_SORTED_IDS, sb.toString()).apply();
    }
}
