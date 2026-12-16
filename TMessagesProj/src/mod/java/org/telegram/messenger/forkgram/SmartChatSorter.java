package org.telegram.messenger.forkgram;

import android.app.Activity;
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
import java.util.Collections;
import java.util.HashSet;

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

    private static final String PREF_PREFIX = "fork_chat_sorter_";
    private static final String KEY_FOLDER_ID = "rare_folder_id";
    private static final String KEY_SORTED_IDS = "sorted_dialog_ids";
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
    }

    private static SharedPreferences prefs(int account) {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREF_PREFIX + account, Activity.MODE_PRIVATE);
    }

    /**
     * Records a channel/group visit in O(1) async SharedPreferences write.
     */
    public static void recordDialogVisit(int account, long dialogId) {
        if (dialogId >= 0 || DialogObject.isEncryptedDialog(dialogId) || DialogObject.isFolderDialogId(dialogId)) {
            return;
        }
        try {
            SharedPreferences p = prefs(account);
            int prevCount = p.getInt("cnt_" + dialogId, 0);
            p.edit()
                    .putLong("last_" + dialogId, System.currentTimeMillis())
                    .putInt("cnt_" + dialogId, prevCount + 1)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Scans Main Screen broadcast channels (folder_id == 0, non-pinned) and ranks rarely-opened ones.
     */
    public static ArrayList<Candidate> scanRareChannels(int account, int mode) {
        ArrayList<Candidate> out = new ArrayList<>();
        AccountInstance acc = AccountInstance.getInstance(account);
        MessagesController mc = acc.getMessagesController();
        SharedPreferences p = prefs(account);
        long now = System.currentTimeMillis();

        ArrayList<TLRPC.Dialog> mainDialogs = mc.getDialogs(0);
        if (mainDialogs == null || mainDialogs.isEmpty()) {
            return out;
        }

        int unreadThreshold = mode == MODE_GENTLE ? 40 : (mode == MODE_SMART ? 12 : 5);
        int daysThreshold = mode == MODE_GENTLE ? 14 : (mode == MODE_SMART ? 7 : 3);
        int unvisitedUnreadThreshold = mode == MODE_GENTLE ? 20 : (mode == MODE_SMART ? 8 : 5);

        int nonPinnedRank = 0;
        for (int i = 0; i < mainDialogs.size(); i++) {
            TLRPC.Dialog d = mainDialogs.get(i);
            if (d == null || d.pinned || d.folder_id != 0) {
                continue;
            }
            int currentRank = nonPinnedRank++;
            if (d.id >= 0 || DialogObject.isFolderDialogId(d.id) || DialogObject.isEncryptedDialog(d.id)) {
                continue;
            }
            TLRPC.Chat chat = mc.getChat(-d.id);
            if (chat == null || chat.left || chat.kicked || !ChatObject.isChannelAndNotMegaGroup(chat)) {
                continue;
            }

            int unread = Math.max(0, mc.getDialogUnreadCount(d));
            long lastVisitMs = p.getLong("last_" + d.id, 0L);
            int visits = p.getInt("cnt_" + d.id, 0);
            int daysSince = lastVisitMs > 0 ? (int) Math.max(0L, (now - lastVisitMs) / DAY_MS) : -1;
            boolean muted = mc.isDialogMuted(d.id, 0);
            int postGap = Math.max(0, d.top_message - d.read_inbox_max_id);

            // Always protect active/recently-read channels across ALL modes (including Strict)
            if (daysSince >= 0 && daysSince < daysThreshold && unread < unreadThreshold * 3) {
                continue;
            }
            // Protect top active channels with no unread backlog
            if (currentRank < 6 && unread == 0 && postGap <= 1) {
                continue;
            }
            // Never mark already-read channels with zero unread backlog just because visits == 0
            if (unread == 0 && postGap == 0 && (daysSince < daysThreshold)) {
                continue;
            }

            boolean qualifies = false;
            int score = 0;

            if (unread >= unreadThreshold) {
                qualifies = true;
                score += Math.min(500, unread * 3);
            }
            if (daysSince >= daysThreshold) {
                qualifies = true;
                score += daysSince * 18;
            }
            if (lastVisitMs == 0L && (unread >= unvisitedUnreadThreshold || postGap >= Math.max(8, unreadThreshold))) {
                qualifies = true;
                score += 65 + Math.min(350, Math.max(unread, postGap) * 2);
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
            c.reason = buildReason(unread, daysSince, visits);
            out.add(c);
        }

        Collections.sort(out, (a, b) -> Integer.compare(b.score, a.score));
        return out;
    }

    private static String buildReason(int unread, int daysSince, int visits) {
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
        MessagesController mc = MessagesController.getInstance(account);
        NotificationsController nc = NotificationsController.getInstance(account);
        SharedPreferences p = prefs(account);

        // 1. Mute notifications on every selected channel
        if (muteNotifications) {
            for (int i = 0; i < selectedIds.size(); i++) {
                long did = selectedIds.get(i);
                if (!mc.isDialogMuted(did, 0)) {
                    nc.muteDialog(did, 0, true);
                }
            }
        }

        // 2. Move out of Main Screen (archive folder_id = 1)
        if (hideFromMainScreen) {
            mc.addDialogToFolder(new ArrayList<>(selectedIds), 1, -1, null, 0);
            appendSavedSortedIds(p, selectedIds);
        }

        result.sortedCount = selectedIds.size();

        // 3. Create or update dedicated Telegram Folder "Редкие каналы"
        String folderName = LocaleController.getString(R.string.ChatSorterFolderName);
        int savedFolderId = p.getInt(KEY_FOLDER_ID, -1);
        MessagesController.DialogFilter targetFilter = null;

        if (savedFolderId >= 2) {
            targetFilter = mc.dialogFiltersById.get(savedFolderId);
        }
        if (targetFilter == null) {
            ArrayList<MessagesController.DialogFilter> filters = mc.getDialogFilters();
            if (filters != null) {
                for (int i = 0; i < filters.size(); i++) {
                    MessagesController.DialogFilter f = filters.get(i);
                    if (f != null && !f.isDefault() && f.name != null &&
                            (f.name.equalsIgnoreCase(folderName)
                                    || f.name.equalsIgnoreCase("Редкие каналы")
                                    || f.name.equalsIgnoreCase("Rare Channels"))) {
                        targetFilter = f;
                        break;
                    }
                }
            }
        }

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
                    if (!filters.get(i).isDefault()) {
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

        // Merge existing alwaysShow + newly sorted channels up to Telegram's server limit
        ArrayList<Long> mergedAlwaysShow = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        if (targetFilter.alwaysShow != null) {
            for (int i = 0; i < targetFilter.alwaysShow.size(); i++) {
                long id = targetFilter.alwaysShow.get(i);
                if (seen.add(id) && mergedAlwaysShow.size() < maxChats) {
                    mergedAlwaysShow.add(id);
                }
            }
        }
        for (int i = 0; i < selectedIds.size(); i++) {
            long id = selectedIds.get(i);
            if (seen.add(id) && mergedAlwaysShow.size() < maxChats) {
                mergedAlwaysShow.add(id);
            }
        }

        ArrayList<Long> neverShow = targetFilter.neverShow != null ? new ArrayList<>(targetFilter.neverShow) : new ArrayList<>();
        LongSparseIntArray pinned = targetFilter.pinnedDialogs != null ? targetFilter.pinnedDialogs.clone() : new LongSparseIntArray();
        // Ensure EXCLUDE_ARCHIVED is cleared so archived rare channels appear inside this folder!
        int flags = targetFilter.flags & ~MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_ARCHIVED;
        final int finalFolderId = targetFilter.id;

        FilterCreateActivity.saveFilterToServer(
                targetFilter,
                flags,
                creatingNew ? folderName : targetFilter.name,
                targetFilter.entities != null ? new ArrayList<>(targetFilter.entities) : new ArrayList<>(),
                targetFilter.title_noanimate,
                targetFilter.color,
                mergedAlwaysShow,
                neverShow,
                pinned,
                creatingNew,
                false,
                true,
                false,
                false,
                fragment,
                () -> {
                    p.edit().putInt(KEY_FOLDER_ID, finalFolderId).apply();
                    result.folderUpdated = true;
                    org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                            org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork);
                    if (onDone != null) {
                        onDone.run(result);
                    }
                }
        );
    }

    public static MessagesController.DialogFilter findRareChannelsFilter(int account) {
        MessagesController mc = MessagesController.getInstance(account);
        SharedPreferences p = prefs(account);
        int savedFolderId = p.getInt(KEY_FOLDER_ID, -1);
        if (savedFolderId >= 2) {
            MessagesController.DialogFilter f = mc.dialogFiltersById.get(savedFolderId);
            if (f != null && !f.isDefault()) {
                return f;
            }
        }
        String folderName = LocaleController.getString(R.string.ChatSorterFolderName);
        ArrayList<MessagesController.DialogFilter> filters = mc.getDialogFilters();
        if (filters != null) {
            for (int i = 0; i < filters.size(); i++) {
                MessagesController.DialogFilter f = filters.get(i);
                if (f != null && !f.isDefault() && f.name != null &&
                        (f.name.equalsIgnoreCase(folderName)
                                || f.name.equalsIgnoreCase("Редкие каналы")
                                || f.name.equalsIgnoreCase("Rare Channels"))) {
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * Dynamically reads the live channel count from the actual MessagesController.DialogFilter,
     * counting only dialogs that still exist in MessagesController.
     */
    public static int getPreviouslySortedCount(int account) {
        MessagesController mc = MessagesController.getInstance(account);
        MessagesController.DialogFilter filter = findRareChannelsFilter(account);
        if (filter != null && filter.alwaysShow != null) {
            int alive = 0;
            for (int i = 0; i < filter.alwaysShow.size(); i++) {
                long id = filter.alwaysShow.get(i);
                if (mc.dialogs_dict.get(id) != null) {
                    alive++;
                }
            }
            return alive;
        }
        return loadSavedSortedIds(prefs(account)).size();
    }

    /**
     * Restores channels from the "Rare Channels" folder back to Main Screen (folder_id = 0)
     * and clears them from the folder filter so the live counter resets immediately.
     */
    public static int restoreSortedChannels(BaseFragment fragment) {
        if (fragment == null) {
            return 0;
        }
        int account = fragment.getCurrentAccount();
        SharedPreferences p = prefs(account);
        HashSet<Long> merged = new HashSet<>(loadSavedSortedIds(p));
        MessagesController.DialogFilter filter = findRareChannelsFilter(account);
        if (filter != null && filter.alwaysShow != null) {
            merged.addAll(filter.alwaysShow);
        }
        ArrayList<Long> ids = new ArrayList<>(merged);
        if (ids.isEmpty()) {
            return 0;
        }
        MessagesController.getInstance(account).addDialogToFolder(ids, 0, -1, null, 0);
        p.edit().remove(KEY_SORTED_IDS).apply();
        if (filter != null && filter.alwaysShow != null && !filter.alwaysShow.isEmpty()) {
            ArrayList<Long> neverShow = filter.neverShow != null ? new ArrayList<>(filter.neverShow) : new ArrayList<>();
            LongSparseIntArray pinned = new LongSparseIntArray();
            FilterCreateActivity.saveFilterToServer(
                    filter,
                    filter.flags,
                    filter.name,
                    filter.entities != null ? new ArrayList<>(filter.entities) : new ArrayList<>(),
                    filter.title_noanimate,
                    filter.color,
                    new ArrayList<>(),
                    neverShow,
                    pinned,
                    false,
                    false,
                    true,
                    false,
                    false,
                    fragment,
                    () -> org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                            org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork)
            );
        } else {
            org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                    org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork);
        }
        return ids.size();
    }

    public static int restoreSortedChannels(int account) {
        SharedPreferences p = prefs(account);
        HashSet<Long> merged = new HashSet<>(loadSavedSortedIds(p));
        MessagesController.DialogFilter filter = findRareChannelsFilter(account);
        if (filter != null && filter.alwaysShow != null) {
            merged.addAll(filter.alwaysShow);
        }
        ArrayList<Long> ids = new ArrayList<>(merged);
        if (ids.isEmpty()) {
            return 0;
        }
        MessagesController.getInstance(account).addDialogToFolder(ids, 0, -1, null, 0);
        p.edit().remove(KEY_SORTED_IDS).apply();
        org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                org.telegram.messenger.NotificationCenter.mainScreenBgChangedFork);
        return ids.size();
    }

    private static ArrayList<Long> loadSavedSortedIds(SharedPreferences p) {
        ArrayList<Long> out = new ArrayList<>();
        String raw = p.getString(KEY_SORTED_IDS, "");
        if (TextUtils.isEmpty(raw)) {
            return out;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            try {
                if (!TextUtils.isEmpty(part)) {
                    out.add(Long.parseLong(part.trim()));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private static void appendSavedSortedIds(SharedPreferences p, ArrayList<Long> newIds) {
        HashSet<Long> set = new HashSet<>(loadSavedSortedIds(p));
        set.addAll(newIds);
        StringBuilder sb = new StringBuilder();
        for (Long id : set) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        p.edit().putString(KEY_SORTED_IDS, sb.toString()).apply();
    }
}
