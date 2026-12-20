package org.telegram.messenger.forkgram;

/** Resettable mod preferences. Keep stored names stable across upgrades. */
public final class ModPreferenceKeys {
    private ModPreferenceKeys() {}

    static final String P_MUSIC_TITLE_SWIPE = "personal_music_title_swipe";
    static final String P_HOME_DOWNLOADS_SHORTCUT = "personal_home_downloads_shortcut";
    static final String P_HOME_ARCHIVE_SHORTCUT = "personal_home_archive_shortcut";
    static final String P_HIDE_HOME_STORIES = "personal_hide_home_stories";
    static final String P_HIDE_HOME_COMPOSE = "personal_hide_home_compose";
    static final String P_TAP_ONLY_FOLDERS = "personal_tap_only_folders";
    static final String P_COMPACT_UNREAD_BADGES = "personal_compact_unread_badges";
    static final String P_COMPACT_CHAT_STICKERS = "personal_compact_chat_stickers";
    static final String P_FIRST_MESSAGE = "personal_first_message";
    static final String P_COPY_PEER_ID = "personal_copy_peer_id";
    static final String P_MESSAGE_SECONDS = "personal_message_seconds";
    static final String P_CONTACT_PHONE_SHARE_UNCHECKED = "personal_contact_phone_share_unchecked";
    static final String P_CONFIRM_CALLS = "personal_confirm_calls";
    static final String P_BLOCK_DOUBLE_TAP = "personal_block_double_tap";
    static final String P_BLOCK_NEXT_SWIPE = "personal_block_next_swipe";

    static final String P_MESSAGE_DETAILS = "personal_message_details";
    static final String P_QUICK_ACCESS = "personal_quick_access";
    static final String P_HIDE_KEYBOARD_SCROLL = "personal_hide_keyboard_scroll";
    static final String P_KEEP_CHAT_AWAKE = "personal_keep_chat_awake";
    static final String P_NO_LINK_PREVIEWS = "personal_no_link_previews";
    static final String P_REMOVE_ONE_RECENT_EMOJI = "personal_remove_one_recent_emoji";
    static final String P_CONFIRM_STICKER = "personal_confirm_sticker";
    static final String P_CONFIRM_GIF = "personal_confirm_gif";

    static final String P_MODE = "fork_ui_mode";
    static final String P_FAST_NOTIFICATIONS = "personal_fast_notifications";
    static final String P_CHANNEL_WALLPAPER = "personal_channel_wallpaper";
    static final String P_PROFILE_CARDS = "personal_profile_cards";
    static final String P_GIFT_ANIMATIONS = "personal_gift_reveal";

    static final String PREF_SOURCE = "fork_main_bg_source";
    static final String PREF_BLUR = "fork_main_bg_blur";
    static final String PREF_TRANSPARENCY = "fork_main_bg_transparency";
    public static final String PREF_SETTINGS_CARD_TRANSPARENCY = "luma_settings_card_transparency_pct";
    public static final String PREF_SHOW_ON_HOME = "luma_wp_show_home";
    public static final String PREF_SHOW_ON_SETTINGS = "luma_wp_show_settings";
    public static final String PREF_SHOW_ON_PROFILE = "luma_wp_show_profile";
    public static final String PREF_SHOW_ON_MOD = "luma_wp_show_mod";
    public static final String PREF_SHOW_ON_CONTACTS = "luma_wp_show_contacts";
    static final String PREF_STYLE = "fork_main_bg_style";
    static final String PREF_ZOOM = "fork_main_bg_zoom";

    static final String P_WP_SWIPE_ENABLED = "fork_ui_wp_swipe_enabled";
    static final String P_WP_SWIPE_INTENSITY = "fork_ui_wp_swipe_intensity";
    static final String P_WP_TOUCH_RIPPLES = "fork_ui_wp_touch_ripples";
    static final String P_WP_SPRING_INERTIA = "fork_ui_wp_spring_inertia";
    static final String P_WP_SYSTEM_FORWARD = "fork_ui_wp_system_forward";
    static final String P_WP_CHAT_PARALLAX = "fork_ui_wp_chat_parallax";
    static final String P_WP_GYRO_TILT = "fork_ui_wp_gyro_tilt";
    static final String P_WP_SYNC_TO_CHATS = "fork_ui_wp_sync_to_chats";
    static final String P_WP_ANIM_SPEED = "fork_ui_wp_anim_speed";
    static final String P_WP_THEME_TINT = "fork_ui_wp_theme_tint";
    static final String P_WP_TOUCH_EFFECT = "fork_ui_wp_touch_effect";
    static final String P_WP_PARALLAX_INVERT = "fork_ui_wp_parallax_invert";

    static final String PREF_FOLDER_CAROUSEL = "fork_main_folder_carousel";
    static final String PREF_AUTO_HIDE_BARS = "fork_main_auto_hide_bars";
    static final String PREF_CLIENT_TITLE = "forkCustomTitle";
    public static final String PREF_WINTER_LIGHTS = "luma_winter_lights";
    public static final String PREF_WINTER_LIGHTS_ICE = "luma_winter_lights_ice";

    static final String P_SYSTEM_ACCENT = "luma_system_accent";
    static final String P_TONAL_CARDS = "luma_tonal_cards";
    static final String P_MOTION_STYLE = "luma_motion_style";
    static final String P_ACCENT_OVERRIDE = "fork_ui_accent_override";
    static final String P_CORNER_SCALE = "fork_ui_corner_scale";
    static final String P_PRESS_BOUNCE = "fork_ui_press_bounce";
    static final String P_GLASS_SHEEN = "fork_ui_glass_sheen";
    static final String P_HAPTIC_LEVEL = "fork_ui_haptic_level";
    static final String P_SWITCH_STYLE = "fork_ui_switch_style";
    static final String P_POPUP_GLASS_RIM = "fork_ui_popup_glass_rim";
    static final String P_SHEET_DRAG_HANDLE = "fork_ui_sheet_drag_handle";
    static final String P_LUMA_MOTION = "luma_motion";
    static final String P_UI_ANIM_SPEED = "fork_ui_anim_speed";
    static final String P_BULLETIN_STYLE = "fork_ui_bulletin_style";
    static final String P_SETTINGS_ICON_STYLE = "fork_ui_settings_icon_style";
    static final String P_GLASS_PRISM_RIM = "fork_ui_glass_prism_rim";

    static final String P_FAB_SHAPE = "fork_ui_fab_shape";
    static final String P_FAB_STYLE = "fork_ui_fab_style";
    static final String P_FAB_RADIUS = "fork_ui_fab_radius";
    static final String P_FAB_SIZE = "fork_ui_fab_size";
    static final String P_FAB_ICON_SCALE = "fork_ui_fab_icon_scale";
    static final String P_FAB_ALPHA = "fork_ui_fab_alpha";
    static final String P_FAB_BORDER = "fork_ui_fab_border";
    static final String P_FAB_HIDE_STORIES = "fork_ui_fab_hide_stories";
    static final String P_INLINE_BTN_STYLE = "fork_ui_inline_btn_style";
    static final String P_SEC_FAB_ACTION = "fork_ui_sec_fab_action";
    static final String P_PROFILE_BTN_STYLE = "fork_ui_profile_btn_style";
    static final String P_PROFILE_BTN_RADIUS = "fork_ui_profile_btn_radius";
    static final String P_ALERT_BTN_STYLE = "fork_ui_alert_btn_style";

    static final String P_HEADER_STYLE = "fork_ui_header_style";
    static final String P_HEADER_BTN_STYLE = "fork_ui_header_btn_style";
    static final String P_HEADER_BTN_RADIUS = "fork_ui_header_btn_radius";
    static final String P_HEADER_TITLE_CENTER = "fork_ui_header_title_center";
    static final String P_HEADER_HAIRLINE = "fork_ui_header_hairline";
    static final String P_DOCK_STYLE = "fork_ui_dock_style";
    static final String P_DOCK_RADIUS = "fork_ui_dock_radius";
    static final String P_DOCK_OPACITY = "fork_ui_dock_opacity";
    static final String P_DOCK_BOTTOM_MARGIN = "fork_ui_dock_bottom_margin";
    static final String P_DOCK_HEIGHT = "fork_ui_dock_height";
    static final String P_DOCK_BORDER = "fork_ui_dock_border";
    static final String P_DOCK_INDICATOR = "fork_ui_dock_indicator";
    static final String P_DOCK_LABELS = "fork_ui_dock_labels";
    static final String P_DOCK_ICON_SCALE = "fork_ui_dock_icon_scale";
    static final String P_DOCK_TAB_BOUNCE = "fork_ui_dock_tab_bounce";
    static final String P_SEARCH_BAR_STYLE = "fork_ui_search_bar_style";

    static final String P_ROW_STYLE = "fork_ui_row_style";
    static final String P_ROW_RADIUS = "fork_ui_row_radius";
    static final String P_ROW_MARGIN_H = "fork_ui_row_margin_h";
    static final String P_ROW_GAP_V = "fork_ui_row_gap_v";
    static final String P_ROW_OPACITY = "fork_ui_row_opacity";
    static final String P_ROW_DIVIDER = "fork_ui_row_divider";
    static final String P_AVATAR_SHAPE = "fork_ui_avatar_shape";
    static final String P_AVATAR_RING = "fork_ui_avatar_ring";
    static final String P_BADGE_STYLE = "fork_ui_badge_style";
    static final String P_BADGE_RADIUS = "fork_ui_badge_radius";
    static final String P_PINNED_ACCENT = "fork_ui_pinned_accent";
    static final String P_FOLDER_RADIUS = "fork_ui_folder_radius";
    static final String P_FOLDER_TILT = "fork_ui_folder_tilt";
    static final String P_FOLDER_OPACITY = "fork_ui_folder_opacity";
    static final String P_ROW_DENSITY = "fork_ui_row_density";
    static final String P_ROW_SHADOW = "fork_ui_row_shadow";
    static final String P_ONLINE_DOT_STYLE = "fork_ui_online_dot_style";

    static final String P_BUBBLE_RADIUS = "fork_ui_bubble_radius";
    static final String P_BUBBLE_IN_ALPHA = "fork_ui_bubble_in_alpha";
    static final String P_BUBBLE_OUT_ALPHA = "fork_ui_bubble_out_alpha";
    static final String P_BUBBLE_GLASS_RIM = "fork_ui_bubble_glass_rim";
    static final String P_BUBBLE_RIM_STRENGTH = "fork_ui_bubble_rim_strength";
    static final String P_COMPOSER_STYLE = "fork_ui_composer_style";
    static final String P_COMPOSER_RADIUS = "fork_ui_composer_radius";
    static final String P_COMPOSER_OPACITY = "fork_ui_composer_opacity";
    static final String P_SEND_BTN_SHAPE = "fork_ui_send_btn_shape";
    static final String P_SEND_BTN_STYLE = "fork_ui_send_btn_style";
    static final String P_COMPOSER_SIDE_BTN = "fork_ui_composer_side_btn";
    static final String P_REACTION_PILL_STYLE = "fork_ui_reaction_pill_style";
    static final String P_SERVICE_PILL_STYLE = "fork_ui_service_pill_style";
    static final String P_WAVEFORM_STYLE = "fork_ui_waveform_style";
    static final String P_PINNED_BAR_STYLE = "fork_ui_pinned_bar_style";
    static final String P_REPLY_BAR_STYLE = "fork_ui_reply_bar_style";
    static final String P_BUBBLE_SHADOW_GLOW = "fork_ui_bubble_shadow_glow";

    static final String PREF_CHAT_BLUR = "fork_chat_blur_step";
    static final String PREF_CHAT_STYLE = "fork_chat_glass_style";
    static final String PREF_CHAT_TRANSLUCENT_BUBBLES = "fork_chat_translucent_bubbles";
    static final String PREF_CHAT_BUBBLE_TRANSPARENCY_STEP = "fork_chat_bubble_trans_step";
}
