package org.telegram.ui;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

/** Extra, curated synonyms for localized labels. Never reads the current values of settings. */
final class SettingsSearchAliases {
    private static final int[] TITLE_AND_ALIASES = {
            R.string.ModContactPhoneShareUnchecked, R.string.LumaSearchAddContactPhone,
            R.string.ModHideHomeStories, R.string.LumaSearchStoryStrip,
            R.string.ModMusicTitle, R.string.ModSearchMusicKeywords,
            R.string.ModChatShortcuts, R.string.ModSearchChatToolsKeywords,
            R.string.ModMessageDetails, R.string.ModSearchReaderKeywords,
            R.string.ModItemWallpapers, R.string.ModSearchWallpaperKeywords,
            R.string.LumaWinterShortcut, R.string.LumaWinterShortcutSearch,
            R.string.MainBgMenuItem, R.string.ModSearchBackgroundKeywords,
            R.string.CustomStudioTitle, R.string.ModSearchStudioKeywords,
            R.string.ModCopyPeerId, R.string.ModSearchPeerIdKeywords,
            R.string.ChatSorterTitle, R.string.ModSearchChatOrderKeywords,
            R.string.CustomStudioDockPanelTitle, R.string.ModSearchDockKeywords,
            R.string.CustomStudioHeaderPanelTitle, R.string.ModSearchHeaderKeywords,
            R.string.CustomStudioComposerHeader, R.string.ModSearchComposerKeywords,
            R.string.CustomStudioWpGyroTilt, R.string.ModSearchGyroKeywords,
            R.string.MainBgBlur, R.string.ModSearchBlurKeywords,
            R.string.MainBgFolderCarousel, R.string.ModSearchCarouselKeywords,
            R.string.CustomStudioFoldersHeader, R.string.ModSearchCarouselKeywords,
            R.string.CustomStudioUnreadBadgeStyle, R.string.ModSearchBadgeKeywords,
            R.string.CustomStudioBadgeColor, R.string.ModSearchBadgeKeywords,
            R.string.ModCompactUnreadBadges, R.string.ModSearchBadgeKeywords,
            R.string.CustomStudioAnimSpeed, R.string.LumaMotionSearch,
            R.string.CustomStudioPresetsHeader, R.string.LumaAuraSearch,
            R.string.LumaMotionTitle, R.string.LumaMotionSearch,
            R.string.LumaMotionStyle, R.string.LumaMotionSearch,
            R.string.CustomStudioAccentHeader, R.string.ModSearchAccentKeywords
    };

    private SettingsSearchAliases() {}

    static String forTitle(int titleRes) {
        for (int i = 0; i < TITLE_AND_ALIASES.length; i += 2) {
            if (TITLE_AND_ALIASES[i] == titleRes) {
                String value = LocaleController.getString(TITLE_AND_ALIASES[i + 1]);
                return value == null ? "" : value;
            }
        }
        return "";
    }
}
