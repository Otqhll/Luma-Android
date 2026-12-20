package org.telegram.ui;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

/** Extra, curated synonyms for localized labels. Never reads the current values of settings. */
final class SettingsSearchAliases {
    private static final int[] TITLE_AND_ALIASES = {
            R.string.ModContactPhoneShareUnchecked, R.string.LumaSearchAddContactPhone,
            R.string.ModHideHomeStories, R.string.LumaSearchStoryStrip,
            R.string.ModCompactChatStickers, R.string.LumaSearchSmallStickers,
            R.string.ModGiftAlertsTitle, R.string.LumaSearchGiftStock,
            R.string.ModHomeDownloadsShortcut, R.string.LumaSearchDownloads,
            R.string.ModMusicTitle, R.string.ModSearchMusicKeywords,
            R.string.ModChatShortcuts, R.string.ModSearchChatToolsKeywords,
            R.string.ModMessageDetails, R.string.ModSearchReaderKeywords,
            R.string.ModItemWallpapers, R.string.ModSearchWallpaperKeywords,
            R.string.LumaWinterShortcut, R.string.LumaWinterShortcutSearch,
            R.string.MainBgMenuItem, R.string.ModSearchBackgroundKeywords,
            R.string.CustomStudioTitle, R.string.ModSearchStudioKeywords,
            R.string.ModKeepChatAwake, R.string.ModSearchKeepAwakeKeywords,
            R.string.ModNoPreviews, R.string.ModSearchLinkCardKeywords,
            R.string.ModCopyPeerId, R.string.ModSearchPeerIdKeywords,
            R.string.ModBlockDoubleTap, R.string.ModSearchDoubleTapKeywords,
            R.string.ChatSorterTitle, R.string.ModSearchChatOrderKeywords,
            R.string.CustomStudioHaptics, R.string.ModSearchHapticsKeywords,
            R.string.CustomStudioDockPanelTitle, R.string.ModSearchDockKeywords,
            R.string.CustomStudioHeaderPanelTitle, R.string.ModSearchHeaderKeywords,
            R.string.CustomStudioComposerHeader, R.string.ModSearchComposerKeywords,
            R.string.CustomStudioWaveformStyle, R.string.ModSearchWaveformKeywords,
            R.string.CustomStudioWpGyroTilt, R.string.ModSearchGyroKeywords,
            R.string.MainBgBlur, R.string.ModSearchBlurKeywords,
            R.string.MainBgFolderCarousel, R.string.ModSearchCarouselKeywords,
            R.string.CustomStudioFoldersHeader, R.string.ModSearchCarouselKeywords,
            R.string.CustomStudioUnreadBadgeStyle, R.string.ModSearchBadgeKeywords,
            R.string.CustomStudioPresetsHeader, R.string.LumaAuraSearch,
            R.string.LumaMotionStyle, R.string.LumaMotionSearch,
            R.string.CustomStudioAccentHeader, R.string.ModSearchAccentKeywords
    };

    private SettingsSearchAliases() {}

    static String forTitle(int titleRes) {
        for (int i = 0; i < TITLE_AND_ALIASES.length; i += 2) {
            if (TITLE_AND_ALIASES[i] == titleRes) {
                return LocaleController.getString(TITLE_AND_ALIASES[i + 1]);
            }
        }
        return "";
    }
}
