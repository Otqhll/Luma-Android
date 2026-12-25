package org.telegram.ui;

import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_BUTTONS;
import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_CHAT;
import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_PANELS;
import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_ROWS;
import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_STYLES;
import static org.telegram.ui.CustomInterfaceStudioActivity.CAT_WALLPAPER;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

/** The editor and local search share these labels and stable destinations. */
enum StudioEntry {
    PRESETS(CAT_STYLES, R.string.CustomStudioPresetsHeader),

    PROFILES(CAT_STYLES, R.string.CustomStudioSlotsHeader),

    ACCENT(CAT_STYLES, R.string.CustomStudioAccentHeader),

    SYSTEM_ACCENT(ACCENT, R.string.LumaSystemAccent),
    TONAL_CARDS(ACCENT, R.string.LumaTonalCards),

    EFFECTS(CAT_STYLES, R.string.CustomStudioMicroHeader),
    LUMA_MOTION(EFFECTS, R.string.LumaMotionTitle),
    MOTION_STYLE(EFFECTS, R.string.LumaMotionStyle),
    ANIM_SPEED(EFFECTS, R.string.CustomStudioAnimSpeed),
    PRESS_BOUNCE(EFFECTS, R.string.CustomStudioPressBounce),
    HAPTICS(EFFECTS, R.string.CustomStudioHaptics),
    CORNERS(EFFECTS, R.string.CustomStudioCornerScale),
    GLASS_SHEEN(EFFECTS, R.string.CustomStudioGlassSheen),
    PRISM_RIM(EFFECTS, R.string.CustomStudioPrismRim),

    WALLPAPERS(CAT_WALLPAPER, R.string.CustomStudioWpLiveHeader),
    OPEN_WP_EDITOR(WALLPAPERS, R.string.CustomStudioOpenWpEditor),
    QUICK_LIVE_PICK(WALLPAPERS, R.string.CustomStudioQuickLivePick),
    MAIN_BG_BLUR(WALLPAPERS, R.string.MainBgBlur),
    MAIN_BG_TRANSPARENCY(WALLPAPERS, R.string.MainBgTransparency),
    MAIN_BG_STYLE_HEADER(WALLPAPERS, R.string.MainBgStyleHeader),

    MOTION(CAT_WALLPAPER, R.string.CustomStudioWpSwipeHeader),
    WP_SWIPE_ENABLE(MOTION, R.string.CustomStudioWpSwipeEnable),
    WP_SWIPE_POWER(MOTION, R.string.CustomStudioWpSwipePower),
    WP_INVERT(MOTION, R.string.CustomStudioWpParallaxInvert),
    WP_SPEED(MOTION, R.string.CustomStudioWpAnimSpeed),
    WP_TOUCH(MOTION, R.string.CustomStudioWpTouchFxLabel),
    WP_THEME_TINT(MOTION, R.string.CustomStudioWpThemeTint),
    WP_GYRO_TILT(MOTION, R.string.CustomStudioWpGyroTilt),
    WP_SYNC_CHATS(MOTION, R.string.CustomStudioWpSyncChats),

    FAB(CAT_BUTTONS, R.string.CustomStudioFabHeader),
    SHAPE(FAB, R.string.CustomStudioShapeLabel),
    FAB_STYLE(FAB, R.string.CustomStudioStyleLabel),
    FAB_SIZE(FAB, R.string.CustomStudioSizeLabel),
    FAB_ICON(FAB, R.string.CustomStudioIconScaleLabel),
    SEC_FAB(FAB, R.string.CustomStudioSecFabLabel),

    HEADER_BUTTONS(CAT_BUTTONS, R.string.CustomStudioHeaderButtonsHeader),

    CHAT_BUTTONS(CAT_BUTTONS, R.string.CustomStudioChatButtonsHeader),
    SEND_BTN_SHAPE(CHAT_BUTTONS, R.string.CustomStudioSendBtnShape),
    SEND_BTN_STYLE(CHAT_BUTTONS, R.string.CustomStudioSendBtnStyle),
    COMPOSER_BUTTONS(CHAT_BUTTONS, R.string.CustomStudioComposerSideBtns),

    BUTTON_STYLES(CAT_BUTTONS, R.string.CustomStudioSwitchesInlineHeader),
    SWITCH_STYLE(BUTTON_STYLES, R.string.CustomStudioSwitchStyleLabel),
    INLINE_BTN(BUTTON_STYLES, R.string.CustomStudioInlineBtnLabel),

    SURFACES(CAT_BUTTONS, R.string.CustomStudioSurfacesHeader),
    PROFILE_BTN_STYLE(SURFACES, R.string.CustomStudioProfileBtnStyle),
    ALERT_BTN_STYLE(SURFACES, R.string.CustomStudioAlertBtnStyle),
    SETTINGS_ICONS(SURFACES, R.string.CustomStudioSettingsIcons),
    POPUP_RIM(SURFACES, R.string.CustomStudioPopupGlassRim),
    SHEET_HANDLE(SURFACES, R.string.CustomStudioSheetDragHandle),

    HEADER(CAT_PANELS, R.string.CustomStudioHeaderPanelTitle),
    HEADER_CENTER_TITLE(HEADER, R.string.CustomStudioHeaderCenterTitle),
    CLIENT_TITLE(HEADER, R.string.CustomStudioClientTitle),
    SEARCH_BAR_STYLE(HEADER, R.string.CustomStudioSearchBarStyle),
    HEADER_LINE(HEADER, R.string.CustomStudioHeaderHairline),

    DOCK(CAT_PANELS, R.string.CustomStudioDockPanelTitle),
    DOCK_STYLE(DOCK, R.string.CustomStudioStyleLabel),
    DOCK_INDICATOR(DOCK, R.string.CustomStudioDockIndicator),
    DOCK_LABELS(DOCK, R.string.CustomStudioDockLabels),
    DOCK_OPACITY(DOCK, R.string.CustomStudioOpacityLabel),
    DOCK_HEIGHT(DOCK, R.string.CustomStudioDockHeight),
    DOCK_BOTTOM(DOCK, R.string.CustomStudioDockMargin),
    DOCK_RADIUS(DOCK, R.string.CustomStudioRadiusLabel),
    DOCK_ICONS(DOCK, R.string.CustomStudioIconScaleLabel),
    DOCK_BORDER(DOCK, R.string.CustomStudioDockBorder),
    DOCK_BOUNCE(DOCK, R.string.CustomStudioDockTabBounce),
    MAIN_BG_AUTO_HIDE_BARS(DOCK, R.string.MainBgAutoHideBars),

    ROWS(CAT_ROWS, R.string.CustomStudioRowsHeader),
    ROWS_OPACITY(ROWS, R.string.CustomStudioOpacityLabel),
    ROW_RADIUS(ROWS, R.string.CustomStudioRadiusLabel),
    ROW_MARGIN(ROWS, R.string.CustomStudioRowMarginH),
    ROW_GAP(ROWS, R.string.CustomStudioRowGapV),
    ROW_SHADOW(ROWS, R.string.CustomStudioRowShadow),
    PINNED(ROWS, R.string.CustomStudioPinnedHighlight),
    ROW_DIVIDERS(ROWS, R.string.CustomStudioRowDividers),
    ROW_DENSITY(ROWS, R.string.CustomStudioRowDensity),

    AVATARS(CAT_ROWS, R.string.CustomStudioAvatarsBadgesHeader),
    AVATAR_SHAPE(AVATARS, R.string.AvatarShape),
    AVATAR_RING(AVATARS, R.string.CustomStudioAvatarRing),
    RING_UNREAD_ONLY(AVATARS, R.string.CustomStudioRingUnreadOnly),
    RING_WIDTH(AVATARS, R.string.CustomStudioRingWidth),
    ONLINE_DOT(AVATARS, R.string.CustomStudioOnlineDotStyle),
    UNREAD_BADGE_STYLE(AVATARS, R.string.CustomStudioUnreadBadgeStyle),
    BADGE_COLOR(AVATARS, R.string.CustomStudioBadgeColor),
    BADGE_RADIUS(AVATARS, R.string.CustomStudioBadgeRadius),
    BADGE_COMPACT(AVATARS, R.string.ModCompactUnreadBadges),

    FOLDERS(CAT_ROWS, R.string.CustomStudioFoldersHeader),
    MAIN_BG_FOLDER_CAROUSEL(FOLDERS, R.string.MainBgFolderCarousel),
    FOLDERS_OPACITY(FOLDERS, R.string.CustomStudioOpacityLabel),
    FOLDER_RADIUS(FOLDERS, R.string.CustomStudioRadiusLabel),
    FOLDER_TILT(FOLDERS, R.string.CustomStudioFolderTilt),

    BUBBLES(CAT_CHAT, R.string.CustomStudioBubblesHeader),
    BUBBLE_RADIUS(BUBBLES, R.string.CustomStudioBubbleRadius),
    BUBBLE_IN_ALPHA(BUBBLES, R.string.CustomStudioBubbleInAlpha),
    BUBBLE_OUT_ALPHA(BUBBLES, R.string.CustomStudioBubbleOutAlpha),
    BUBBLE_RIM(BUBBLES, R.string.CustomStudioBubbleRim),
    RIM_STRENGTH(BUBBLES, R.string.CustomStudioBubbleRimStrength),
    BUBBLE_GLOW(BUBBLES, R.string.CustomStudioBubbleShadowGlow),
    CHAT_STYLE_MENU_ITEM(BUBBLES, R.string.ChatStyleMenuItem),

    COMPOSER(CAT_CHAT, R.string.CustomStudioComposerHeader),
    COMPOSER_OPACITY(COMPOSER, R.string.CustomStudioOpacityLabel),
    COMPOSER_RADIUS(COMPOSER, R.string.CustomStudioRadiusLabel),

    PILLS(CAT_CHAT, R.string.CustomStudioChatPillsHeader),
    REACTION_PILL_STYLE(PILLS, R.string.CustomStudioReactionPillStyle),
    WAVEFORM(PILLS, R.string.CustomStudioWaveformStyle),
    REPLY_LINE(PILLS, R.string.CustomStudioReplyBarStyle),
    SERVICE_PILL_STYLE(PILLS, R.string.CustomStudioServicePillStyle);

    static final int[] CATEGORY_TITLES = {R.string.CustomStudioCatStyles, R.string.CustomStudioCatWallpaper,
            R.string.CustomStudioCatButtons, R.string.CustomStudioCatPanels,
            R.string.CustomStudioCatRows, R.string.CustomStudioCatChat};

    final int category;
    final StudioEntry section;
    private final int label;

    StudioEntry(int category, int label) {
        this.category = category;
        this.section = null;
        this.label = label;
    }

    StudioEntry(StudioEntry section, int label) {
        this.category = section.category;
        this.section = section;
        this.label = label;
    }

    String title() {
        return LocaleController.getString(label);
    }

    String searchAliases() {
        return SettingsSearchAliases.forTitle(label);
    }

    String path() {
        String categoryName = LocaleController.getString(CATEGORY_TITLES[category]);
        if (section == null) return categoryName;
        String heading = section.title();
        return categoryName.equalsIgnoreCase(heading) ? categoryName : categoryName + " · " + heading;
    }
}
