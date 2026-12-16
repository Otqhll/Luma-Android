package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import java.util.EnumSet;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Explicit groups keep accounts, privacy, saved profiles and imported files outside a reset. */
public enum ModResetGroup {
    NOTIFICATIONS(P_FAST_NOTIFICATIONS),
    GIFTS(P_GIFT_ANIMATIONS, "personal_gift_animations"),
    MODE(P_MODE),
    WALLPAPER(P_CHANNEL_WALLPAPER, PREF_SOURCE, PREF_BLUR, PREF_TRANSPARENCY, PREF_STYLE, PREF_ZOOM),
    MOTION(P_WP_SWIPE_ENABLED, P_WP_SWIPE_INTENSITY, P_WP_TOUCH_RIPPLES, P_WP_SPRING_INERTIA,
            P_WP_SYSTEM_FORWARD, P_WP_CHAT_PARALLAX, P_WP_GYRO_TILT, P_WP_SYNC_TO_CHATS, P_WP_ANIM_SPEED,
            P_WP_THEME_TINT, P_WP_TOUCH_EFFECT, P_WP_PARALLAX_INVERT),
    HOME(PREF_FOLDER_CAROUSEL, PREF_AUTO_HIDE_BARS, PREF_CLIENT_TITLE),
    APPEARANCE(P_ACCENT_OVERRIDE, P_CORNER_SCALE, P_PRESS_BOUNCE, P_GLASS_SHEEN, P_HAPTIC_LEVEL,
            P_SWITCH_STYLE, P_POPUP_GLASS_RIM, P_SHEET_DRAG_HANDLE, P_UI_ANIM_SPEED, P_BULLETIN_STYLE,
            P_SETTINGS_ICON_STYLE, P_GLASS_PRISM_RIM),
    BUTTONS(P_FAB_SHAPE, P_FAB_STYLE, P_FAB_RADIUS, P_FAB_SIZE, P_FAB_ICON_SCALE, P_FAB_ALPHA, P_FAB_BORDER,
            P_FAB_HIDE_STORIES, P_INLINE_BTN_STYLE, P_SEC_FAB_ACTION, P_PROFILE_BTN_STYLE,
            P_PROFILE_BTN_RADIUS, P_ALERT_BTN_STYLE),
    PANELS(P_HEADER_STYLE, P_HEADER_BTN_STYLE, P_HEADER_BTN_RADIUS, P_HEADER_TITLE_CENTER, P_HEADER_HAIRLINE,
            P_DOCK_STYLE, P_DOCK_RADIUS, P_DOCK_OPACITY, P_DOCK_BOTTOM_MARGIN, P_DOCK_HEIGHT, P_DOCK_BORDER,
            P_DOCK_INDICATOR, P_DOCK_LABELS, P_DOCK_ICON_SCALE, P_DOCK_TAB_BOUNCE, P_SEARCH_BAR_STYLE),
    ROWS(P_ROW_STYLE, P_ROW_RADIUS, P_ROW_MARGIN_H, P_ROW_GAP_V, P_ROW_OPACITY, P_ROW_DIVIDER, P_AVATAR_SHAPE,
            P_AVATAR_RING, P_BADGE_STYLE, P_BADGE_RADIUS, P_PINNED_ACCENT, P_FOLDER_RADIUS, P_FOLDER_TILT,
            P_FOLDER_OPACITY, P_ROW_DENSITY, P_ROW_SHADOW, P_ONLINE_DOT_STYLE),
    CHAT(P_BUBBLE_RADIUS, P_BUBBLE_IN_ALPHA, P_BUBBLE_OUT_ALPHA, P_BUBBLE_GLASS_RIM, P_BUBBLE_RIM_STRENGTH,
            P_COMPOSER_STYLE, P_COMPOSER_RADIUS, P_COMPOSER_OPACITY, P_SEND_BTN_SHAPE, P_SEND_BTN_STYLE,
            P_COMPOSER_SIDE_BTN, P_REACTION_PILL_STYLE, P_SERVICE_PILL_STYLE, P_WAVEFORM_STYLE,
            P_PINNED_BAR_STYLE, P_REPLY_BAR_STYLE, P_BUBBLE_SHADOW_GLOW),
    GLASS(PREF_CHAT_BLUR, PREF_CHAT_STYLE, PREF_CHAT_TRANSLUCENT_BUBBLES, PREF_CHAT_BUBBLE_TRANSPARENCY_STEP);

    private final String[] keys;

    ModResetGroup(String... keys) {
        this.keys = keys;
    }

    boolean hasSettings(Predicate<String> contains) {
        for (String key : keys) {
            if (contains.test(key)) return true;
        }
        return false;
    }

    static void remove(EnumSet<ModResetGroup> selection, Consumer<String> remove) {
        for (ModResetGroup group : selection) {
            for (String key : group.keys) remove.accept(key);
        }
    }
}
