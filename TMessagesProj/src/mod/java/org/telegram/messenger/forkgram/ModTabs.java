package org.telegram.messenger.forkgram;

import org.telegram.messenger.UserConfig;
import org.telegram.ui.DialogsActivity;

/** Per-account pinning uses the old preference and follows Telegram's own logout cleanup. */
public final class ModTabs {
    private static final String HIDDEN = "mainTabsHiddenFork";

    private ModTabs() {}

    public static boolean isHidden(int account) {
        return UserConfig.getInstance(account).getPreferences().getBoolean(HIDDEN, false);
    }

    public static void setHidden(int account, boolean hidden) {
        if (hidden) {
            UserConfig.getInstance(account).getPreferences().edit().putBoolean(HIDDEN, true).apply();
        } else {
            UserConfig.getInstance(account).getPreferences().edit().remove(HIDDEN).apply();
        }
    }

    public static int heightDp() {
        return CustomUiConfig.isCustomMode() ? CustomUiConfig.getDockHeightDp() : DialogsActivity.MAIN_TABS_HEIGHT;
    }

    public static int liftDp() {
        return CustomUiConfig.isCustomMode() ? CustomUiConfig.getDockBottomMarginDp() : 0;
    }
}
