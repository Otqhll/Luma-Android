package org.telegram.messenger.forkgram;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.DialogsActivity;

/** Per-account pinning uses the old preference and follows Telegram's own logout cleanup. */
public final class ModTabs {
    private static final String HIDDEN = "mainTabsHiddenFork";

    private ModTabs() {}

    public static boolean isHidden(int account) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return false;
        return UserConfig.getInstance(account).getPreferences().getBoolean(HIDDEN, false);
    }

    public static void setHidden(int account, boolean hidden) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return;
        if (hidden) {
            UserConfig.getInstance(account).getPreferences().edit().putBoolean(HIDDEN, true).apply();
        } else {
            UserConfig.getInstance(account).getPreferences().edit().remove(HIDDEN).apply();
        }
    }

    public static int heightDp() {
        if (!CustomUiConfig.isCustomMode()) return DialogsActivity.MAIN_TABS_HEIGHT;
        int height = CustomUiConfig.getDockHeightDp();
        if (CustomUiConfig.getDockLabelMode() == CustomUiConfig.DOCK_LABELS_ICONS_ONLY
                || ApplicationLoader.applicationContext == null) return height;
        float fontScale = ApplicationLoader.applicationContext.getResources().getConfiguration().fontScale;
        if (Float.isNaN(fontScale) || Float.isInfinite(fontScale)) return height;
        // A 12sp caption with ascenders/descenders needs ~16dp more height at 200%.
        // This is a layout allowance only; the original preference is never overwritten.
        return height + Math.round(16f * Math.max(0f, Math.min(2f, fontScale - 1f)));
    }

    public static int liftDp() {
        return CustomUiConfig.isCustomMode() ? CustomUiConfig.getDockBottomMarginDp() : 0;
    }
}
