package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.lumamotion.MotionCurves;
import org.telegram.lumastyle.AuraPalette;
import org.telegram.lumastyle.AuraStyle;
import org.telegram.lumastyle.PresetLayout;
import org.telegram.lumastyle.StyleCatalog;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;

/** Cached studio settings. Drawing code reads the volatile fields after initialisation. */
public class CustomUiConfig {

    // Master Interface Modes
    public static final int MODE_BASIC = 0;
    public static final int MODE_CUSTOM = 1;

    // Curated Studio Presets (Custom Mode)
    public static final int PRESET_LIQUID_GLASS = 0;
    public static final int PRESET_NEO_CARDS = 1;
    public static final int PRESET_HYPER_MINIMAL = 2;
    public static final int PRESET_CONTOUR_GLASS = 3;
    public static final int PRESET_SOFT_CAPSULE = 4;
    public static final int PRESET_APPLE_FROST = 5;
    public static final int PRESET_AMOLED_STEALTH = 6;
    public static final int PRESET_DAYLIGHT_SILK = 7;
    public static final int PRESET_MANUAL = StyleCatalog.MANUAL;
    public static final int PRESET_AURA = StyleCatalog.AURA;
    public static final int PRESET_PRISM_NOIR = StyleCatalog.PRISM_NOIR;
    public static final int PRESET_SILK_EDITORIAL = StyleCatalog.SILK_EDITORIAL;
    public static final int PRESET_CRYSTAL_HALO = StyleCatalog.CRYSTAL_HALO;

    // FAB Shapes
    public static final int SHAPE_CIRCLE = 0;
    public static final int SHAPE_SQUIRCLE = 1;
    public static final int SHAPE_ROUNDED_SQUARE = 2;
    public static final int SHAPE_SOFT_PILL = 3;
    public static final int SHAPE_CUT_CORNER = 4;

    // Button Visual Styles (FAB / Send Button)
    public static final int BTN_STYLE_SOLID = 0;
    public static final int BTN_STYLE_GLASS = 1;
    public static final int BTN_STYLE_GRADIENT = 2;
    public static final int BTN_STYLE_OUTLINED_GLASS = 3;
    public static final int BTN_STYLE_GLOWING = 4;

    // Header Styles
    public static final int HEADER_STYLE_NATIVE = 0;
    public static final int HEADER_STYLE_GLASS_CANOPY = 1;
    public static final int HEADER_STYLE_FLOATING_ISLAND = 2;
    public static final int HEADER_STYLE_FROSTED_BAR = 3;

    // Header & Composer Side Button Styles
    public static final int ICON_BTN_BARE = 0;
    public static final int ICON_BTN_CIRCLE_GLASS = 1;
    public static final int ICON_BTN_SQUIRCLE_GLASS = 2;
    public static final int ICON_BTN_OUTLINED_PILL = 3;
    public static final int ICON_BTN_SOFT_TINT = 4;

    // Bottom Dock Styles
    public static final int DOCK_STYLE_GLASS_PILL = 0;
    public static final int DOCK_STYLE_CRYSTAL_FLOATING = 1;
    public static final int DOCK_STYLE_EDGE_TO_EDGE = 2;
    public static final int DOCK_STYLE_MINIMAL_COMPACT = 3;
    public static final int DOCK_STYLE_CONTOUR_GLASS = 4;

    // Active Tab Indicator Styles
    public static final int TAB_IND_SOFT_PILL = 0;
    public static final int TAB_IND_ACCENT_GLOW = 1;
    public static final int TAB_IND_UNDERLINE = 2;
    public static final int TAB_IND_GLOW_DOT = 3;
    public static final int TAB_IND_OUTLINED_RING = 4;
    public static final int TAB_IND_NONE = 5;

    // Dock Label Modes
    public static final int DOCK_LABELS_ALWAYS = 0;
    public static final int DOCK_LABELS_ACTIVE_ONLY = 1;
    public static final int DOCK_LABELS_ICONS_ONLY = 2;

    // Chat Row Layout Styles
    public static final int ROW_STYLE_CLASSIC = 0;
    public static final int ROW_STYLE_FLOATING_GLASS = 1;
    public static final int ROW_STYLE_OUTLINED_CARDS = 2;
    public static final int ROW_STYLE_SOFT_CARDS = 3;
    public static final int ROW_STYLE_AIRY_MINIMAL = 4;

    // Chat Row Divider Modes
    public static final int DIVIDER_DEFAULT = 0;
    public static final int DIVIDER_INSET = 1;
    public static final int DIVIDER_HIDDEN = 2;

    // Chat Avatar Shapes
    public static final int AVATAR_FOLLOW_SYSTEM = 0;
    public static final int AVATAR_CIRCLE = 1;
    public static final int AVATAR_SQUIRCLE = 2;
    public static final int AVATAR_ROUNDED_SQUARE = 3;
    public static final int AVATAR_SOFT_SQUARE = 4;

    // Unread Badge Styles
    public static final int BADGE_CLASSIC_PILL = 0;
    public static final int BADGE_SQUIRCLE = 1;
    public static final int BADGE_OUTLINED = 2;
    public static final int BADGE_GLASS_GLOW = 3;
    public static final int BADGE_SOFT_TINT = 4;

    // Composer Styles
    public static final int COMPOSER_STANDARD = 0;
    public static final int COMPOSER_CRYSTAL_PILL = 1;
    public static final int COMPOSER_OUTLINED_GLASS = 2;
    public static final int COMPOSER_SOFT_CARD = 3;

    // Press Bounce Levels
    public static final int BOUNCE_OFF = 0;
    public static final int BOUNCE_SUBTLE = 1;
    public static final int BOUNCE_SNAPPY = 2;
    public static final int BOUNCE_ELASTIC = 3;

    // Switch Styles
    public static final int SWITCH_CLASSIC = 0;
    public static final int SWITCH_MODERN_PILL = 1;
    public static final int SWITCH_SLIM = 2;
    public static final int SWITCH_GLOWING = 3;

    // Chat Row Density
    public static final int DENSITY_COMPACT = 0;
    public static final int DENSITY_STANDARD = 1;
    public static final int DENSITY_SPACIOUS = 2;

    // Inline Bot / Channel Button Styles
    public static final int INLINE_BTN_NATIVE = 0;
    public static final int INLINE_BTN_GLASS_RIM = 1;
    public static final int INLINE_BTN_OUTLINED = 2;
    public static final int INLINE_BTN_SOFT_CAPSULE = 3;

    // Programmable Secondary FAB Actions
    public static final int SEC_FAB_STORIES = 0;
    public static final int SEC_FAB_CONTROL_CENTER = 1;
    public static final int SEC_FAB_STUDIO = 2;
    public static final int SEC_FAB_SAVED = 3;
    public static final int SEC_FAB_HIDDEN = 4;

    // Profile Action Button Styles
    public static final int PROFILE_BTN_NATIVE = 0;
    public static final int PROFILE_BTN_GLASS_RIM = 1;
    public static final int PROFILE_BTN_OUTLINED = 2;
    public static final int PROFILE_BTN_SOFT_PILL = 3;

    // Chat Reaction Pill Styles
    public static final int REACTION_NATIVE = 0;
    public static final int REACTION_GLASS_RIM = 1;
    public static final int REACTION_OUTLINED = 2;
    public static final int REACTION_SQUIRCLE = 3;

    // Chat Date / Service Pill Styles
    public static final int SERVICE_PILL_NATIVE = 0;
    public static final int SERVICE_PILL_GLASS_RIM = 1;
    public static final int SERVICE_PILL_OUTLINED = 2;
    public static final int SERVICE_PILL_SOFT_CAPSULE = 3;

    // Alert Dialog Action Button Styles
    public static final int ALERT_BTN_NATIVE = 0;
    public static final int ALERT_BTN_FILLED_PILL = 1;
    public static final int ALERT_BTN_SOFT_TINT = 2;
    public static final int ALERT_BTN_OUTLINED = 3;

    // Live Wallpaper Interactive Touch Effect Styles
    public static final int WP_TOUCH_OFF = 0;
    public static final int WP_TOUCH_RIPPLES_SPARKS = 1;
    public static final int WP_TOUCH_MAGNETIC_AURA = 2;
    public static final int WP_TOUCH_STARDUST_BURST = 3;
    public static final int WP_TOUCH_PRISM_RING = 4;

    // Search Bar Capsule Styles
    public static final int SEARCH_BAR_NATIVE = 0;
    public static final int SEARCH_BAR_GLASS_PILL = 1;
    public static final int SEARCH_BAR_OUTLINED = 2;
    public static final int SEARCH_BAR_SOFT_CARD = 3;

    // Voice & Audio Waveform Styles
    public static final int WAVEFORM_NATIVE = 0;
    public static final int WAVEFORM_PILL_BOLD = 1;
    public static final int WAVEFORM_SLIM_NEON = 2;
    public static final int WAVEFORM_ACCENT_GLOW = 3;

    // Pinned Message / Audio Mini-Player Bar Styles
    public static final int PINNED_BAR_NATIVE = 0;
    public static final int PINNED_BAR_GLASS = 1;
    public static final int PINNED_BAR_OUTLINED = 2;
    public static final int PINNED_BAR_SOFT_PILL = 3;

    // Floating Toast / Bulletin Styles
    public static final int BULLETIN_NATIVE = 0;
    public static final int BULLETIN_GLASS = 1;
    public static final int BULLETIN_OUTLINED = 2;
    public static final int BULLETIN_SOFT_TINT = 3;

    // Message Reply & Quote Bar Styles
    public static final int REPLY_BAR_NATIVE = 0;
    public static final int REPLY_BAR_BOLD_CAPSULE = 1;
    public static final int REPLY_BAR_ACCENT_GLOW = 2;
    public static final int REPLY_BAR_GLASS_FRAME = 3;

    // Bubble radius range shared by native settings and Studio in Custom mode.
    public static final int MIN_BUBBLE_RADIUS_DP = 4;
    public static final int MAX_BUBBLE_RADIUS_DP = 26;

    // Settings / Menu Row Icon Tile Styles
    public static final int SETTINGS_ICON_NATIVE = 0;
    public static final int SETTINGS_ICON_SQUIRCLE = 1;
    public static final int SETTINGS_ICON_CIRCLE = 2;
    public static final int SETTINGS_ICON_SOFT_TINT = 3;

    // Online Indicator Dot Styles (Chat List)
    public static final int ONLINE_DOT_NATIVE = 0;
    public static final int ONLINE_DOT_GLOW = 1;
    public static final int ONLINE_DOT_ACCENT = 2;

    public static final int USER_SLOT_COUNT = ModResetSelection.SLOT_COUNT;

    // Curated Accent Swatches (0 = Follow Telegram Theme)
    public static final int[] ACCENT_SWATCHES = {
            0x00000000, // Follow Theme
            0xFF3B82F6, // Cobalt Blue
            0xFF06B6D4, // Cyan Glacier
            0xFF10B981, // Emerald Mint
            0xFF8B5CF6, // Royal Violet
            0xFFEC4899, // Rose Quartz
            0xFFF97316, // Solar Amber
            0xFFEF4444, // Crimson Pulse
            0xFFEAB308, // Champagne Gold
            0xFF6366F1, // Indigo Aura
            0xFF14B8A6, // Deep Teal
            0xFF6750A4, // Lilac
            0xFF3B6A53, // Sage
            0xFFA4472B, // Terracotta
            0xFF50637E  // Slate
    };

    // Preference Keys
    private static final String P_PRESET = "fork_ui_preset";
    private static final String P_BASIC_BUBBLE_RAD = "fork_ui_basic_bubble_radius";
    private static final String P_MODE_RESET = "fork_ui_mode_explicit_reset_v1";

    private static final String P_USER_SLOT_PREFIX = ModResetSelection.SLOT;
    private static final String P_SLOT_NAME_PREFIX = ModResetSelection.NAME;

    private static volatile boolean initialized;

    // Cached volatile state (zero allocations during drawing)
    private static volatile int interfaceMode;
    private static volatile int activePreset;

    private static volatile int accentOverride;
    private static volatile boolean systemAccent;
    private static volatile boolean tonalCards;
    private static volatile int motionStyle;
    private static volatile int cornerScalePct;
    private static volatile int pressBounceLevel;
    private static volatile boolean glassSpecularSheen;
    private static volatile int hapticLevel;

    private static volatile int fabShape;
    private static volatile int fabStyle;
    private static volatile int fabCornerRadiusDp;
    private static volatile int fabSizeDp;
    private static volatile int fabIconScalePct;
    private static volatile int fabGlassAlphaPct;
    private static volatile int fabBorderWidthTenths; // 0..25 => 0.0..2.5dp
    private static volatile boolean fabHideStoriesSub;

    private static volatile int headerStyle;
    private static volatile int headerButtonStyle;
    private static volatile int headerButtonRadiusDp;
    private static volatile boolean headerTitleCenter;
    private static volatile boolean headerHairline;

    private static volatile int dockStyle;
    private static volatile int dockCornerRadiusDp;
    private static volatile int dockOpacityPct;
    private static volatile int dockBottomMarginDp;
    private static volatile int dockHeightDp;
    private static volatile int dockBorderStrength;
    private static volatile int dockIndicatorStyle;
    private static volatile int dockLabelMode;
    private static volatile int dockIconScalePct;
    private static volatile boolean dockTabScaleBounce;

    private static volatile int chatRowStyle;
    private static volatile int chatRowRadiusDp;
    private static volatile int chatRowMarginHDp;
    private static volatile int chatRowGapVDp;
    private static volatile int chatRowOpacityPct;
    private static volatile int chatRowDividerMode;
    private static volatile int chatAvatarShape;
    private static volatile boolean chatAvatarRing;
    private static volatile boolean ringUnreadOnly;
    private static volatile int ringWidthDp;
    private static volatile int unreadBadgeStyle;
    private static volatile int unreadBadgeRadiusDp;
    private static volatile int unreadBadgeColor;
    private static volatile boolean compactUnreadBadges;
    private static volatile boolean pinnedRowAccent;
    private static volatile int folderCardRadiusDp;
    private static volatile int folderTiltPct;
    private static volatile int folderOpacityPct;

    private static volatile int bubbleRadiusDp;
    private static volatile int bubbleIncomingAlphaPct;
    private static volatile int bubbleOutgoingAlphaPct;
    private static volatile boolean bubbleGlassRim;
    private static volatile int bubbleRimStrength;
    private static volatile int composerStyle;
    private static volatile int composerRadiusDp;
    private static volatile int composerOpacityPct;
    private static volatile int sendButtonShape;
    private static volatile int sendButtonStyle;
    private static volatile int composerSideButtonStyle;

    private static volatile boolean wpSwipeEnabled;
    private static volatile int wpSwipeIntensityPct;
    private static volatile boolean wpTouchRipples;
    private static volatile boolean wpSpringInertia;
    private static volatile boolean wpSystemForward;
    private static volatile boolean wpChatParallax;
    private static volatile boolean wpGyroTilt;
    private static volatile boolean wpSyncToChats;
    private static volatile int chatRowDensity;
    private static volatile boolean chatRowShadow;
    private static volatile int switchStyle;
    private static volatile int inlineButtonStyle;
    private static volatile int secondaryFabAction;
    private static volatile int profileBtnStyle;
    private static volatile int profileBtnRadiusDp;
    private static volatile int reactionPillStyle;
    private static volatile int servicePillStyle;
    private static volatile int alertBtnStyle;
    private static volatile boolean popupGlassRim;
    private static volatile boolean sheetDragHandle;
    private static volatile boolean lumaMotion;
    private static volatile int uiAnimSpeedPct;
    private static volatile int wpAnimSpeedPct;
    private static volatile int wpThemeTintPct;
    private static volatile int wpTouchEffectStyle;
    private static volatile int searchBarStyle;
    private static volatile int waveformStyle;
    private static volatile int pinnedBarStyle;
    private static volatile int bulletinStyle;
    private static volatile int replyBarStyle;
    private static volatile boolean bubbleShadowGlow;
    private static volatile boolean wpParallaxInvert;
    private static volatile int settingsIconStyle;
    private static volatile int onlineDotStyle;
    private static volatile boolean glassPrismRim;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext == null ? null : MessagesController.getGlobalMainSettings();
    }

    private static String safeString(SharedPreferences p, String key, String fallback) {
        if (p == null) return fallback;
        try {
            String value = p.getString(key, fallback);
            return value == null ? fallback : value;
        } catch (ClassCastException ignored) {
            return fallback;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** A preference from an old or interrupted import may have the wrong primitive type.
     * Ignore just that value. Do not clear the user's profile or native Telegram settings. */
    private static final class StyleInput {
        private final SharedPreferences values;
        StyleInput(SharedPreferences values) { this.values = values; }
        boolean contains(String key) { return values.contains(key); }
        int getInt(String key, int fallback) {
            try { return values.getInt(key, fallback); }
            catch (ClassCastException oldType) { return fallback; }
        }
        boolean getBoolean(String key, boolean fallback) {
            try { return values.getBoolean(key, fallback); }
            catch (ClassCastException oldType) { return fallback; }
        }
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (CustomUiConfig.class) {
            if (initialized) {
                return;
            }
            SharedPreferences source = prefs();
            if (source == null) {
                return;
            }
            StyleInput p = new StyleInput(source);
            // Older versions defaulted to custom and did not store MODE when the user
            // merely edited an active preset. Retain that explicit pre-upgrade customization.
            int legacyPreset = p.getInt(P_PRESET, -1);
            int nativeRadius = p.getInt(P_BASIC_BUBBLE_RAD, -1);
            if (!p.contains(P_MODE) && !p.contains(P_MODE_RESET) && legacyPreset >= PRESET_LIQUID_GLASS
                    && legacyPreset <= PRESET_CRYSTAL_HALO && nativeRadius >= 1 && nativeRadius <= 26) {
                source.edit().putInt(P_MODE, MODE_CUSTOM).apply();
            }
            interfaceMode = clamp(p.getInt(P_MODE, MODE_BASIC), MODE_BASIC, MODE_CUSTOM);
            activePreset = clamp(p.getInt(P_PRESET, PRESET_MANUAL), PRESET_LIQUID_GLASS, PRESET_CRYSTAL_HALO);

            accentOverride = opaqueOrDefault(p.getInt(P_ACCENT_OVERRIDE, 0));
            systemAccent = p.getBoolean(P_SYSTEM_ACCENT, false);
            tonalCards = p.getBoolean(P_TONAL_CARDS, false);
            motionStyle = MotionCurves.style(p.getInt(P_MOTION_STYLE, MotionCurves.SMOOTH));
            cornerScalePct = clamp(p.getInt(P_CORNER_SCALE, 100), 60, 140);
            pressBounceLevel = clamp(p.getInt(P_PRESS_BOUNCE, BOUNCE_SUBTLE), BOUNCE_OFF, BOUNCE_ELASTIC);
            glassSpecularSheen = p.getBoolean(P_GLASS_SHEEN, false);
            hapticLevel = clamp(p.getInt(P_HAPTIC_LEVEL, 1), 0, 2);

            // Defaults tuned for flagship Liquid Glass reconstructed look
            fabShape = clamp(p.getInt(P_FAB_SHAPE, SHAPE_SQUIRCLE), SHAPE_CIRCLE, SHAPE_CUT_CORNER);
            fabStyle = clamp(p.getInt(P_FAB_STYLE, BTN_STYLE_GRADIENT), BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
            fabCornerRadiusDp = clamp(p.getInt(P_FAB_RADIUS, 18), 6, 28);
            fabSizeDp = clamp(p.getInt(P_FAB_SIZE, 54), 44, 64);
            fabIconScalePct = clamp(p.getInt(P_FAB_ICON_SCALE, 100), 75, 125);
            fabGlassAlphaPct = clamp(p.getInt(P_FAB_ALPHA, 90), 35, 100);
            fabBorderWidthTenths = clamp(p.getInt(P_FAB_BORDER, 10), 0, 25);
            fabHideStoriesSub = p.getBoolean(P_FAB_HIDE_STORIES, false);

            headerStyle = clamp(p.getInt(P_HEADER_STYLE, HEADER_STYLE_GLASS_CANOPY), HEADER_STYLE_NATIVE, HEADER_STYLE_FROSTED_BAR);
            headerButtonStyle = clamp(p.getInt(P_HEADER_BTN_STYLE, ICON_BTN_CIRCLE_GLASS), ICON_BTN_BARE, ICON_BTN_SOFT_TINT);
            headerButtonRadiusDp = clamp(p.getInt(P_HEADER_BTN_RADIUS, 18), 6, 22);
            headerTitleCenter = p.getBoolean(P_HEADER_TITLE_CENTER, false);
            headerHairline = p.getBoolean(P_HEADER_HAIRLINE, false);

            dockStyle = clamp(p.getInt(P_DOCK_STYLE, DOCK_STYLE_CRYSTAL_FLOATING), DOCK_STYLE_GLASS_PILL, DOCK_STYLE_CONTOUR_GLASS);
            dockCornerRadiusDp = clamp(p.getInt(P_DOCK_RADIUS, 28), 0, 34);
            dockOpacityPct = clamp(p.getInt(P_DOCK_OPACITY, 78), 30, 100);
            dockBottomMarginDp = clamp(p.getInt(P_DOCK_BOTTOM_MARGIN, 6), 0, 20);
            dockHeightDp = clamp(p.getInt(P_DOCK_HEIGHT, 56), 46, 64);
            dockBorderStrength = clamp(p.getInt(P_DOCK_BORDER, 3), 0, 5);
            dockIndicatorStyle = clamp(p.getInt(P_DOCK_INDICATOR, TAB_IND_ACCENT_GLOW), TAB_IND_SOFT_PILL, TAB_IND_NONE);
            dockLabelMode = clamp(p.getInt(P_DOCK_LABELS, DOCK_LABELS_ALWAYS), DOCK_LABELS_ALWAYS, DOCK_LABELS_ICONS_ONLY);
            dockIconScalePct = clamp(p.getInt(P_DOCK_ICON_SCALE, 100), 80, 125);
            dockTabScaleBounce = p.getBoolean(P_DOCK_TAB_BOUNCE, false);

            chatRowStyle = clamp(p.getInt(P_ROW_STYLE, ROW_STYLE_FLOATING_GLASS), ROW_STYLE_CLASSIC, ROW_STYLE_AIRY_MINIMAL);
            chatRowRadiusDp = clamp(p.getInt(P_ROW_RADIUS, 18), 6, 26);
            chatRowMarginHDp = clamp(p.getInt(P_ROW_MARGIN_H, 10), 0, 16);
            chatRowGapVDp = clamp(p.getInt(P_ROW_GAP_V, 3), 0, 8);
            chatRowOpacityPct = clamp(p.getInt(P_ROW_OPACITY, 58), 20, 100);
            chatRowDividerMode = clamp(p.getInt(P_ROW_DIVIDER, DIVIDER_HIDDEN), DIVIDER_DEFAULT, DIVIDER_HIDDEN);
            chatAvatarShape = clamp(p.getInt(P_AVATAR_SHAPE, AVATAR_SQUIRCLE), AVATAR_FOLLOW_SYSTEM, AVATAR_SOFT_SQUARE);
            chatAvatarRing = p.getBoolean(P_AVATAR_RING, false);
            ringUnreadOnly = p.getBoolean(P_RING_UNREAD_ONLY, false);
            ringWidthDp = clamp(p.getInt(P_RING_WIDTH, 1), 1, 3);
            unreadBadgeStyle = clamp(p.getInt(P_BADGE_STYLE, BADGE_GLASS_GLOW), BADGE_CLASSIC_PILL, BADGE_SOFT_TINT);
            unreadBadgeRadiusDp = clamp(p.getInt(P_BADGE_RADIUS, 10), 4, 14);
            unreadBadgeColor = opaqueOrDefault(p.getInt(P_BADGE_COLOR, 0));
            compactUnreadBadges = p.getBoolean(P_BADGE_COMPACT, false);
            pinnedRowAccent = p.getBoolean(P_PINNED_ACCENT, false);
            folderCardRadiusDp = clamp(p.getInt(P_FOLDER_RADIUS, 18), 8, 24);
            folderTiltPct = clamp(p.getInt(P_FOLDER_TILT, 110), 0, 150);
            folderOpacityPct = clamp(p.getInt(P_FOLDER_OPACITY, 78), 30, 100);

            bubbleRadiusDp = clamp(p.getInt(P_BUBBLE_RADIUS, 20), MIN_BUBBLE_RADIUS_DP, MAX_BUBBLE_RADIUS_DP);
            bubbleIncomingAlphaPct = clamp(p.getInt(P_BUBBLE_IN_ALPHA, 86), 40, 100);
            bubbleOutgoingAlphaPct = clamp(p.getInt(P_BUBBLE_OUT_ALPHA, 90), 40, 100);
            bubbleGlassRim = p.getBoolean(P_BUBBLE_GLASS_RIM, false);
            bubbleRimStrength = clamp(p.getInt(P_BUBBLE_RIM_STRENGTH, 3), 1, 5);
            composerStyle = clamp(p.getInt(P_COMPOSER_STYLE, COMPOSER_CRYSTAL_PILL), COMPOSER_STANDARD, COMPOSER_SOFT_CARD);
            composerRadiusDp = clamp(p.getInt(P_COMPOSER_RADIUS, 22), 10, 28);
            composerOpacityPct = clamp(p.getInt(P_COMPOSER_OPACITY, 82), 35, 100);
            sendButtonShape = clamp(p.getInt(P_SEND_BTN_SHAPE, SHAPE_SQUIRCLE), SHAPE_CIRCLE, SHAPE_SOFT_PILL);
            sendButtonStyle = clamp(p.getInt(P_SEND_BTN_STYLE, BTN_STYLE_GRADIENT), BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
            composerSideButtonStyle = clamp(p.getInt(P_COMPOSER_SIDE_BTN, ICON_BTN_CIRCLE_GLASS), ICON_BTN_BARE, ICON_BTN_SOFT_TINT);

            wpSwipeEnabled = p.getBoolean(P_WP_SWIPE_ENABLED, false);
            wpSwipeIntensityPct = clamp(p.getInt(P_WP_SWIPE_INTENSITY, 125), 0, 200);
            wpTouchRipples = p.getBoolean(P_WP_TOUCH_RIPPLES, false);
            wpSpringInertia = p.getBoolean(P_WP_SPRING_INERTIA, false);
            wpSystemForward = p.getBoolean(P_WP_SYSTEM_FORWARD, false);
            wpChatParallax = p.getBoolean(P_WP_CHAT_PARALLAX, false);
            wpGyroTilt = p.getBoolean(P_WP_GYRO_TILT, false);
            wpSyncToChats = p.getBoolean(P_WP_SYNC_TO_CHATS, true);
            chatRowDensity = clamp(p.getInt(P_ROW_DENSITY, DENSITY_STANDARD), DENSITY_COMPACT, DENSITY_SPACIOUS);
            chatRowShadow = p.getBoolean(P_ROW_SHADOW, false);
            switchStyle = clamp(p.getInt(P_SWITCH_STYLE, SWITCH_MODERN_PILL), SWITCH_CLASSIC, SWITCH_GLOWING);
            inlineButtonStyle = clamp(p.getInt(P_INLINE_BTN_STYLE, INLINE_BTN_GLASS_RIM), INLINE_BTN_NATIVE, INLINE_BTN_SOFT_CAPSULE);
            int defaultSecFab = fabHideStoriesSub ? SEC_FAB_HIDDEN : SEC_FAB_STORIES;
            secondaryFabAction = clamp(p.getInt(P_SEC_FAB_ACTION, defaultSecFab), SEC_FAB_STORIES, SEC_FAB_HIDDEN);
            fabHideStoriesSub = (secondaryFabAction == SEC_FAB_HIDDEN);
            profileBtnStyle = clamp(p.getInt(P_PROFILE_BTN_STYLE, PROFILE_BTN_GLASS_RIM), PROFILE_BTN_NATIVE, PROFILE_BTN_SOFT_PILL);
            profileBtnRadiusDp = clamp(p.getInt(P_PROFILE_BTN_RADIUS, 18), 8, 28);
            reactionPillStyle = clamp(p.getInt(P_REACTION_PILL_STYLE, REACTION_GLASS_RIM), REACTION_NATIVE, REACTION_SQUIRCLE);
            servicePillStyle = clamp(p.getInt(P_SERVICE_PILL_STYLE, SERVICE_PILL_GLASS_RIM), SERVICE_PILL_NATIVE, SERVICE_PILL_SOFT_CAPSULE);
            alertBtnStyle = clamp(p.getInt(P_ALERT_BTN_STYLE, ALERT_BTN_SOFT_TINT), ALERT_BTN_NATIVE, ALERT_BTN_OUTLINED);
            popupGlassRim = p.getBoolean(P_POPUP_GLASS_RIM, false);
            sheetDragHandle = p.getBoolean(P_SHEET_DRAG_HANDLE, false);
            lumaMotion = p.getBoolean(P_LUMA_MOTION, true);
            uiAnimSpeedPct = clamp(p.getInt(P_UI_ANIM_SPEED, 100), 50, 150);
            wpAnimSpeedPct = clamp(p.getInt(P_WP_ANIM_SPEED, 100), 25, 200);
            wpThemeTintPct = clamp(p.getInt(P_WP_THEME_TINT, 0), 0, 80);
            int defaultTouchFx = wpTouchRipples ? WP_TOUCH_RIPPLES_SPARKS : WP_TOUCH_OFF;
            wpTouchEffectStyle = clamp(p.getInt(P_WP_TOUCH_EFFECT, defaultTouchFx), WP_TOUCH_OFF, WP_TOUCH_PRISM_RING);
            searchBarStyle = clamp(p.getInt(P_SEARCH_BAR_STYLE, SEARCH_BAR_GLASS_PILL), SEARCH_BAR_NATIVE, SEARCH_BAR_SOFT_CARD);
            waveformStyle = clamp(p.getInt(P_WAVEFORM_STYLE, WAVEFORM_PILL_BOLD), WAVEFORM_NATIVE, WAVEFORM_ACCENT_GLOW);
            pinnedBarStyle = clamp(p.getInt(P_PINNED_BAR_STYLE, PINNED_BAR_GLASS), PINNED_BAR_NATIVE, PINNED_BAR_SOFT_PILL);
            bulletinStyle = clamp(p.getInt(P_BULLETIN_STYLE, BULLETIN_GLASS), BULLETIN_NATIVE, BULLETIN_SOFT_TINT);
            replyBarStyle = clamp(p.getInt(P_REPLY_BAR_STYLE, REPLY_BAR_BOLD_CAPSULE), REPLY_BAR_NATIVE, REPLY_BAR_GLASS_FRAME);
            bubbleShadowGlow = p.getBoolean(P_BUBBLE_SHADOW_GLOW, false);
            wpParallaxInvert = p.getBoolean(P_WP_PARALLAX_INVERT, false);
            settingsIconStyle = clamp(p.getInt(P_SETTINGS_ICON_STYLE, SETTINGS_ICON_SQUIRCLE), SETTINGS_ICON_NATIVE, SETTINGS_ICON_SOFT_TINT);
            onlineDotStyle = clamp(p.getInt(P_ONLINE_DOT_STYLE, ONLINE_DOT_GLOW), ONLINE_DOT_NATIVE, ONLINE_DOT_ACCENT);
            glassPrismRim = p.getBoolean(P_GLASS_PRISM_RIM, false);

            initialized = true;
            // Opening Luma in native mode must not save or replay a stale copy of Telegram's radius.
            if (interfaceMode == MODE_CUSTOM) syncBubbleRadiusWithTelegram();
        }
    }

    private static void notifyChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    /** Capture Telegram's current value every time Luma takes over, regardless of entry point. */
    private static boolean transitionMode(int next) {
        if (interfaceMode == MODE_BASIC && next == MODE_CUSTOM) {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit().putInt(P_BASIC_BUBBLE_RAD, SharedConfig.bubbleRadius).apply();
            }
        }
        boolean restoreNative = interfaceMode == MODE_CUSTOM && next == MODE_BASIC;
        interfaceMode = next;
        return restoreNative;
    }

    private static void syncBubbleRadiusWithTelegram() {
        syncBubbleRadiusWithTelegram(false);
    }

    private static void syncBubbleRadiusWithTelegram(boolean restoreNative) {
        if (interfaceMode == MODE_BASIC && !restoreNative) return;
        SharedPreferences p = prefs();
        if (p == null) return;
        if (!p.contains(P_BASIC_BUBBLE_RAD)) {
            p.edit().putInt(P_BASIC_BUBBLE_RAD, SharedConfig.bubbleRadius).apply();
        }
        int target = interfaceMode == MODE_CUSTOM
                ? clamp(Math.round(bubbleRadiusDp * (cornerScalePct / 100f)), MIN_BUBBLE_RADIUS_DP, MAX_BUBBLE_RADIUS_DP)
                : clamp(new StyleInput(p).getInt(P_BASIC_BUBBLE_RAD, SharedConfig.bubbleRadius), 0, MAX_BUBBLE_RADIUS_DP);
        if (SharedConfig.bubbleRadius != target) {
            SharedConfig.bubbleRadius = target;
            p.edit().putInt("bubbleRadius", target).apply();
        }
    }

    // ---- Master Mode & Presets ----

    public static int getInterfaceMode() {
        ensureInit();
        return interfaceMode;
    }

    public static boolean isCustomMode() {
        ensureInit();
        return interfaceMode == MODE_CUSTOM;
    }

    public static boolean isBasicMode() {
        ensureInit();
        return interfaceMode == MODE_BASIC;
    }

    public static void setInterfaceMode(int mode) {
        int clamped = clamp(mode, MODE_BASIC, MODE_CUSTOM);
        synchronized (CustomUiConfig.class) {
            ensureInit();
            if (interfaceMode == clamped) {
                return;
            }
            boolean restoreNative = transitionMode(clamped);
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit().putInt(P_MODE, clamped).apply();
            }
            syncBubbleRadiusWithTelegram(restoreNative);
        }
        notifyChanged();
    }

    public static int getActivePreset() {
        ensureInit();
        return activePreset;
    }

    private static void markManualPreset(SharedPreferences.Editor ed) {
        if (activePreset != PRESET_MANUAL) {
            activePreset = PRESET_MANUAL;
            ed.putInt(P_PRESET, PRESET_MANUAL);
        }
    }

    public static void applyPreset(int preset) {
        if (preset == PRESET_AURA) {
            importProfileJson(AuraStyle.profile());
            return;
        }
        if (StyleCatalog.indexOf(preset) < 0) return;
        synchronized (CustomUiConfig.class) {
            ensureInit();
            int pId = preset;
            tonalCards = false;
            transitionMode(MODE_CUSTOM);
            activePreset = pId;

            PresetLayout layout = PresetLayout.forPreset(pId);
            cornerScalePct = layout.cornerScalePct();
            chatRowStyle = layout.chatRowStyle();
            chatRowRadiusDp = layout.chatRowRadiusDp();
            chatRowOpacityPct = layout.chatRowOpacityPct();
            chatAvatarShape = layout.chatAvatarShape();
            dockStyle = layout.dockStyle();
            dockCornerRadiusDp = layout.dockCornerRadiusDp();
            dockIndicatorStyle = layout.dockIndicatorStyle();

        if (pId == PRESET_LIQUID_GLASS) {
            pressBounceLevel = BOUNCE_SNAPPY;
            glassSpecularSheen = true;
            fabShape = SHAPE_SQUIRCLE;
            fabStyle = BTN_STYLE_GRADIENT;
            fabCornerRadiusDp = 18;
            fabSizeDp = 54;
            fabIconScalePct = 100;
            fabGlassAlphaPct = 90;
            fabBorderWidthTenths = 10;
            headerStyle = HEADER_STYLE_GLASS_CANOPY;
            headerButtonStyle = ICON_BTN_CIRCLE_GLASS;
            headerButtonRadiusDp = 18;
            headerTitleCenter = false;
            headerHairline = true;
            dockOpacityPct = 78;
            dockBottomMarginDp = 6;
            dockHeightDp = 56;
            dockBorderStrength = 3;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 100;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 3;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_GLASS_GLOW;
            unreadBadgeRadiusDp = 10;
            pinnedRowAccent = true;
            folderCardRadiusDp = 18;
            folderTiltPct = 110;
            folderOpacityPct = 78;
            bubbleRadiusDp = 20;
            bubbleIncomingAlphaPct = 86;
            bubbleOutgoingAlphaPct = 90;
            bubbleGlassRim = true;
            bubbleRimStrength = 3;
            composerStyle = COMPOSER_CRYSTAL_PILL;
            composerRadiusDp = 22;
            composerOpacityPct = 82;
            sendButtonShape = SHAPE_SQUIRCLE;
            sendButtonStyle = BTN_STYLE_GRADIENT;
            composerSideButtonStyle = ICON_BTN_CIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 125;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_MODERN_PILL;
            inlineButtonStyle = INLINE_BTN_GLASS_RIM;
            chatRowDensity = DENSITY_STANDARD;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_GLASS_RIM;
            profileBtnRadiusDp = 18;
            reactionPillStyle = REACTION_GLASS_RIM;
            servicePillStyle = SERVICE_PILL_GLASS_RIM;
            alertBtnStyle = ALERT_BTN_SOFT_TINT;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_RIPPLES_SPARKS;
            searchBarStyle = SEARCH_BAR_GLASS_PILL;
            waveformStyle = WAVEFORM_ACCENT_GLOW;
            pinnedBarStyle = PINNED_BAR_GLASS;
            bulletinStyle = BULLETIN_GLASS;
            replyBarStyle = REPLY_BAR_GLASS_FRAME;
            bubbleShadowGlow = true;
            settingsIconStyle = SETTINGS_ICON_SQUIRCLE;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        } else if (pId == PRESET_NEO_CARDS) {
            pressBounceLevel = BOUNCE_SNAPPY;
            glassSpecularSheen = true;
            fabShape = SHAPE_ROUNDED_SQUARE;
            fabStyle = BTN_STYLE_SOLID;
            fabCornerRadiusDp = 14;
            fabSizeDp = 56;
            fabIconScalePct = 104;
            fabGlassAlphaPct = 96;
            fabBorderWidthTenths = 8;
            headerStyle = HEADER_STYLE_FLOATING_ISLAND;
            headerButtonStyle = ICON_BTN_SQUIRCLE_GLASS;
            headerButtonRadiusDp = 12;
            headerTitleCenter = true;
            headerHairline = false;
            dockOpacityPct = 88;
            dockBottomMarginDp = 10;
            dockHeightDp = 56;
            dockBorderStrength = 3;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 100;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 4;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = false;
            unreadBadgeStyle = BADGE_SQUIRCLE;
            unreadBadgeRadiusDp = 7;
            pinnedRowAccent = true;
            folderCardRadiusDp = 15;
            folderTiltPct = 90;
            folderOpacityPct = 88;
            bubbleRadiusDp = 16;
            bubbleIncomingAlphaPct = 94;
            bubbleOutgoingAlphaPct = 96;
            bubbleGlassRim = true;
            bubbleRimStrength = 2;
            composerStyle = COMPOSER_SOFT_CARD;
            composerRadiusDp = 18;
            composerOpacityPct = 90;
            sendButtonShape = SHAPE_ROUNDED_SQUARE;
            sendButtonStyle = BTN_STYLE_SOLID;
            composerSideButtonStyle = ICON_BTN_SQUIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 105;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_MODERN_PILL;
            inlineButtonStyle = INLINE_BTN_GLASS_RIM;
            chatRowDensity = DENSITY_SPACIOUS;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_SOFT_PILL;
            profileBtnRadiusDp = 14;
            reactionPillStyle = REACTION_SQUIRCLE;
            servicePillStyle = SERVICE_PILL_SOFT_CAPSULE;
            alertBtnStyle = ALERT_BTN_FILLED_PILL;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_RIPPLES_SPARKS;
            searchBarStyle = SEARCH_BAR_SOFT_CARD;
            waveformStyle = WAVEFORM_PILL_BOLD;
            pinnedBarStyle = PINNED_BAR_SOFT_PILL;
            bulletinStyle = BULLETIN_SOFT_TINT;
            replyBarStyle = REPLY_BAR_BOLD_CAPSULE;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_SOFT_TINT;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = false;
        } else if (pId == PRESET_HYPER_MINIMAL) {
            pressBounceLevel = BOUNCE_SUBTLE;
            glassSpecularSheen = false;
            fabShape = SHAPE_CIRCLE;
            fabStyle = BTN_STYLE_GLASS;
            fabCornerRadiusDp = 26;
            fabSizeDp = 50;
            fabIconScalePct = 95;
            fabGlassAlphaPct = 76;
            fabBorderWidthTenths = 8;
            headerStyle = HEADER_STYLE_GLASS_CANOPY;
            headerButtonStyle = ICON_BTN_BARE;
            headerButtonRadiusDp = 16;
            headerTitleCenter = true;
            headerHairline = false;
            dockOpacityPct = 72;
            dockBottomMarginDp = 8;
            dockHeightDp = 50;
            dockBorderStrength = 1;
            dockLabelMode = DOCK_LABELS_ICONS_ONLY;
            dockIconScalePct = 108;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 4;
            chatRowGapVDp = 2;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = false;
            unreadBadgeStyle = BADGE_SOFT_TINT;
            unreadBadgeRadiusDp = 11;
            pinnedRowAccent = false;
            folderCardRadiusDp = 16;
            folderTiltPct = 60;
            folderOpacityPct = 68;
            bubbleRadiusDp = 18;
            bubbleIncomingAlphaPct = 82;
            bubbleOutgoingAlphaPct = 86;
            bubbleGlassRim = false;
            bubbleRimStrength = 1;
            composerStyle = COMPOSER_STANDARD;
            composerRadiusDp = 22;
            composerOpacityPct = 78;
            sendButtonShape = SHAPE_CIRCLE;
            sendButtonStyle = BTN_STYLE_GLASS;
            composerSideButtonStyle = ICON_BTN_BARE;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 90;
            wpTouchRipples = false;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_SLIM;
            inlineButtonStyle = INLINE_BTN_NATIVE;
            chatRowDensity = DENSITY_COMPACT;
            chatRowShadow = false;
            profileBtnStyle = PROFILE_BTN_NATIVE;
            profileBtnRadiusDp = 16;
            reactionPillStyle = REACTION_NATIVE;
            servicePillStyle = SERVICE_PILL_NATIVE;
            alertBtnStyle = ALERT_BTN_NATIVE;
            popupGlassRim = false;
            sheetDragHandle = false;
            wpTouchEffectStyle = WP_TOUCH_OFF;
            searchBarStyle = SEARCH_BAR_NATIVE;
            waveformStyle = WAVEFORM_SLIM_NEON;
            pinnedBarStyle = PINNED_BAR_NATIVE;
            bulletinStyle = BULLETIN_NATIVE;
            replyBarStyle = REPLY_BAR_NATIVE;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_NATIVE;
            onlineDotStyle = ONLINE_DOT_NATIVE;
            glassPrismRim = false;
        } else if (pId == PRESET_CONTOUR_GLASS) {
            pressBounceLevel = BOUNCE_ELASTIC;
            glassSpecularSheen = true;
            fabShape = SHAPE_CUT_CORNER;
            fabStyle = BTN_STYLE_OUTLINED_GLASS;
            fabCornerRadiusDp = 12;
            fabSizeDp = 54;
            fabIconScalePct = 102;
            fabGlassAlphaPct = 70;
            fabBorderWidthTenths = 16;
            headerStyle = HEADER_STYLE_FLOATING_ISLAND;
            headerButtonStyle = ICON_BTN_OUTLINED_PILL;
            headerButtonRadiusDp = 12;
            headerTitleCenter = false;
            headerHairline = true;
            dockOpacityPct = 66;
            dockBottomMarginDp = 8;
            dockHeightDp = 56;
            dockBorderStrength = 5;
            dockLabelMode = DOCK_LABELS_ACTIVE_ONLY;
            dockIconScalePct = 105;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 3;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_OUTLINED;
            unreadBadgeRadiusDp = 8;
            pinnedRowAccent = true;
            folderCardRadiusDp = 14;
            folderTiltPct = 135;
            folderOpacityPct = 64;
            bubbleRadiusDp = 14;
            bubbleIncomingAlphaPct = 74;
            bubbleOutgoingAlphaPct = 78;
            bubbleGlassRim = true;
            bubbleRimStrength = 5;
            composerStyle = COMPOSER_OUTLINED_GLASS;
            composerRadiusDp = 16;
            composerOpacityPct = 68;
            sendButtonShape = SHAPE_SQUIRCLE;
            sendButtonStyle = BTN_STYLE_OUTLINED_GLASS;
            composerSideButtonStyle = ICON_BTN_OUTLINED_PILL;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 155;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_GLOWING;
            inlineButtonStyle = INLINE_BTN_OUTLINED;
            chatRowDensity = DENSITY_STANDARD;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_OUTLINED;
            profileBtnRadiusDp = 12;
            reactionPillStyle = REACTION_OUTLINED;
            servicePillStyle = SERVICE_PILL_OUTLINED;
            alertBtnStyle = ALERT_BTN_OUTLINED;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_PRISM_RING;
            searchBarStyle = SEARCH_BAR_OUTLINED;
            waveformStyle = WAVEFORM_SLIM_NEON;
            pinnedBarStyle = PINNED_BAR_OUTLINED;
            bulletinStyle = BULLETIN_OUTLINED;
            replyBarStyle = REPLY_BAR_ACCENT_GLOW;
            bubbleShadowGlow = true;
            settingsIconStyle = SETTINGS_ICON_SQUIRCLE;
            onlineDotStyle = ONLINE_DOT_ACCENT;
            glassPrismRim = true;
        } else if (pId == PRESET_SOFT_CAPSULE) {
            pressBounceLevel = BOUNCE_ELASTIC;
            glassSpecularSheen = true;
            fabShape = SHAPE_SOFT_PILL;
            fabStyle = BTN_STYLE_GLOWING;
            fabCornerRadiusDp = 26;
            fabSizeDp = 56;
            fabIconScalePct = 102;
            fabGlassAlphaPct = 92;
            fabBorderWidthTenths = 10;
            headerStyle = HEADER_STYLE_FROSTED_BAR;
            headerButtonStyle = ICON_BTN_SOFT_TINT;
            headerButtonRadiusDp = 20;
            headerTitleCenter = true;
            headerHairline = true;
            dockOpacityPct = 82;
            dockBottomMarginDp = 10;
            dockHeightDp = 58;
            dockBorderStrength = 3;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 102;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 4;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_CLASSIC_PILL;
            unreadBadgeRadiusDp = 13;
            pinnedRowAccent = true;
            folderCardRadiusDp = 22;
            folderTiltPct = 100;
            folderOpacityPct = 68;
            bubbleRadiusDp = 24;
            bubbleIncomingAlphaPct = 88;
            bubbleOutgoingAlphaPct = 92;
            bubbleGlassRim = true;
            bubbleRimStrength = 3;
            composerStyle = COMPOSER_CRYSTAL_PILL;
            composerRadiusDp = 26;
            composerOpacityPct = 84;
            sendButtonShape = SHAPE_SOFT_PILL;
            sendButtonStyle = BTN_STYLE_GLOWING;
            composerSideButtonStyle = ICON_BTN_CIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 115;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_MODERN_PILL;
            inlineButtonStyle = INLINE_BTN_SOFT_CAPSULE;
            chatRowDensity = DENSITY_SPACIOUS;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_SOFT_PILL;
            profileBtnRadiusDp = 24;
            reactionPillStyle = REACTION_GLASS_RIM;
            servicePillStyle = SERVICE_PILL_SOFT_CAPSULE;
            alertBtnStyle = ALERT_BTN_SOFT_TINT;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_STARDUST_BURST;
            searchBarStyle = SEARCH_BAR_GLASS_PILL;
            waveformStyle = WAVEFORM_PILL_BOLD;
            pinnedBarStyle = PINNED_BAR_SOFT_PILL;
            bulletinStyle = BULLETIN_SOFT_TINT;
            replyBarStyle = REPLY_BAR_BOLD_CAPSULE;
            bubbleShadowGlow = true;
            settingsIconStyle = SETTINGS_ICON_CIRCLE;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        } else if (pId == PRESET_APPLE_FROST) {
            pressBounceLevel = BOUNCE_SUBTLE;
            glassSpecularSheen = true;
            fabShape = SHAPE_CIRCLE;
            fabStyle = BTN_STYLE_GLASS;
            fabCornerRadiusDp = 28;
            fabSizeDp = 52;
            fabIconScalePct = 98;
            fabGlassAlphaPct = 82;
            fabBorderWidthTenths = 9;
            headerStyle = HEADER_STYLE_FROSTED_BAR;
            headerButtonStyle = ICON_BTN_CIRCLE_GLASS;
            headerButtonRadiusDp = 20;
            headerTitleCenter = true;
            headerHairline = true;
            dockOpacityPct = 74;
            dockBottomMarginDp = 8;
            dockHeightDp = 54;
            dockBorderStrength = 2;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 98;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 3;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = false;
            unreadBadgeStyle = BADGE_CLASSIC_PILL;
            unreadBadgeRadiusDp = 12;
            pinnedRowAccent = true;
            folderCardRadiusDp = 20;
            folderTiltPct = 85;
            folderOpacityPct = 64;
            bubbleRadiusDp = 21;
            bubbleIncomingAlphaPct = 82;
            bubbleOutgoingAlphaPct = 86;
            bubbleGlassRim = true;
            bubbleRimStrength = 2;
            composerStyle = COMPOSER_CRYSTAL_PILL;
            composerRadiusDp = 24;
            composerOpacityPct = 78;
            sendButtonShape = SHAPE_CIRCLE;
            sendButtonStyle = BTN_STYLE_SOLID;
            composerSideButtonStyle = ICON_BTN_CIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 110;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_MODERN_PILL;
            inlineButtonStyle = INLINE_BTN_GLASS_RIM;
            chatRowDensity = DENSITY_STANDARD;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_GLASS_RIM;
            profileBtnRadiusDp = 20;
            reactionPillStyle = REACTION_GLASS_RIM;
            servicePillStyle = SERVICE_PILL_GLASS_RIM;
            alertBtnStyle = ALERT_BTN_SOFT_TINT;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_MAGNETIC_AURA;
            searchBarStyle = SEARCH_BAR_GLASS_PILL;
            waveformStyle = WAVEFORM_PILL_BOLD;
            pinnedBarStyle = PINNED_BAR_GLASS;
            bulletinStyle = BULLETIN_GLASS;
            replyBarStyle = REPLY_BAR_GLASS_FRAME;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_CIRCLE;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        } else if (pId == PRESET_AMOLED_STEALTH) {
            pressBounceLevel = BOUNCE_SNAPPY;
            glassSpecularSheen = false;
            fabShape = SHAPE_CUT_CORNER;
            fabStyle = BTN_STYLE_OUTLINED_GLASS;
            fabCornerRadiusDp = 10;
            fabSizeDp = 50;
            fabIconScalePct = 100;
            fabGlassAlphaPct = 62;
            fabBorderWidthTenths = 14;
            headerStyle = HEADER_STYLE_GLASS_CANOPY;
            headerButtonStyle = ICON_BTN_OUTLINED_PILL;
            headerButtonRadiusDp = 10;
            headerTitleCenter = false;
            headerHairline = true;
            dockOpacityPct = 86;
            dockBottomMarginDp = 0;
            dockHeightDp = 52;
            dockBorderStrength = 4;
            dockLabelMode = DOCK_LABELS_ACTIVE_ONLY;
            dockIconScalePct = 104;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 8;
            chatRowGapVDp = 3;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_OUTLINED;
            unreadBadgeRadiusDp = 6;
            pinnedRowAccent = true;
            folderCardRadiusDp = 14;
            folderTiltPct = 125;
            folderOpacityPct = 56;
            bubbleRadiusDp = 14;
            bubbleIncomingAlphaPct = 76;
            bubbleOutgoingAlphaPct = 80;
            bubbleGlassRim = true;
            bubbleRimStrength = 4;
            composerStyle = COMPOSER_OUTLINED_GLASS;
            composerRadiusDp = 14;
            composerOpacityPct = 70;
            sendButtonShape = SHAPE_ROUNDED_SQUARE;
            sendButtonStyle = BTN_STYLE_OUTLINED_GLASS;
            composerSideButtonStyle = ICON_BTN_OUTLINED_PILL;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 145;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_GLOWING;
            inlineButtonStyle = INLINE_BTN_OUTLINED;
            chatRowDensity = DENSITY_COMPACT;
            chatRowShadow = false;
            profileBtnStyle = PROFILE_BTN_OUTLINED;
            profileBtnRadiusDp = 10;
            reactionPillStyle = REACTION_OUTLINED;
            servicePillStyle = SERVICE_PILL_OUTLINED;
            alertBtnStyle = ALERT_BTN_OUTLINED;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_MAGNETIC_AURA;
            searchBarStyle = SEARCH_BAR_OUTLINED;
            waveformStyle = WAVEFORM_SLIM_NEON;
            pinnedBarStyle = PINNED_BAR_OUTLINED;
            bulletinStyle = BULLETIN_OUTLINED;
            replyBarStyle = REPLY_BAR_ACCENT_GLOW;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_SQUIRCLE;
            onlineDotStyle = ONLINE_DOT_ACCENT;
            glassPrismRim = true;
        } else if (pId == PRESET_DAYLIGHT_SILK) {
            pressBounceLevel = BOUNCE_SUBTLE;
            glassSpecularSheen = true;
            fabShape = SHAPE_SQUIRCLE;
            fabStyle = BTN_STYLE_GRADIENT;
            fabCornerRadiusDp = 22;
            fabSizeDp = 54;
            fabIconScalePct = 102;
            fabGlassAlphaPct = 94;
            fabBorderWidthTenths = 8;
            headerStyle = HEADER_STYLE_FLOATING_ISLAND;
            headerButtonStyle = ICON_BTN_SOFT_TINT;
            headerButtonRadiusDp = 18;
            headerTitleCenter = true;
            headerHairline = false;
            dockOpacityPct = 88;
            dockBottomMarginDp = 10;
            dockHeightDp = 56;
            dockBorderStrength = 2;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 100;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 4;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = false;
            unreadBadgeStyle = BADGE_SOFT_TINT;
            unreadBadgeRadiusDp = 12;
            pinnedRowAccent = true;
            folderCardRadiusDp = 20;
            folderTiltPct = 95;
            folderOpacityPct = 70;
            bubbleRadiusDp = 22;
            bubbleIncomingAlphaPct = 92;
            bubbleOutgoingAlphaPct = 94;
            bubbleGlassRim = true;
            bubbleRimStrength = 2;
            composerStyle = COMPOSER_SOFT_CARD;
            composerRadiusDp = 24;
            composerOpacityPct = 90;
            sendButtonShape = SHAPE_SQUIRCLE;
            sendButtonStyle = BTN_STYLE_GRADIENT;
            composerSideButtonStyle = ICON_BTN_SOFT_TINT;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 115;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_MODERN_PILL;
            inlineButtonStyle = INLINE_BTN_SOFT_CAPSULE;
            chatRowDensity = DENSITY_SPACIOUS;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_SOFT_PILL;
            profileBtnRadiusDp = 22;
            reactionPillStyle = REACTION_GLASS_RIM;
            servicePillStyle = SERVICE_PILL_SOFT_CAPSULE;
            alertBtnStyle = ALERT_BTN_FILLED_PILL;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_RIPPLES_SPARKS;
            searchBarStyle = SEARCH_BAR_SOFT_CARD;
            waveformStyle = WAVEFORM_ACCENT_GLOW;
            pinnedBarStyle = PINNED_BAR_SOFT_PILL;
            bulletinStyle = BULLETIN_SOFT_TINT;
            replyBarStyle = REPLY_BAR_BOLD_CAPSULE;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_SOFT_TINT;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        } else if (pId == PRESET_PRISM_NOIR) {
            motionStyle = MotionCurves.SPRING;
            uiAnimSpeedPct = 100;
            pressBounceLevel = BOUNCE_SNAPPY;
            glassSpecularSheen = true;
            fabShape = SHAPE_SQUIRCLE;
            fabStyle = BTN_STYLE_OUTLINED_GLASS;
            fabCornerRadiusDp = 16;
            fabSizeDp = 54;
            fabIconScalePct = 102;
            fabGlassAlphaPct = 80;
            fabBorderWidthTenths = 14;
            headerStyle = HEADER_STYLE_FLOATING_ISLAND;
            headerButtonStyle = ICON_BTN_SQUIRCLE_GLASS;
            headerButtonRadiusDp = 14;
            headerTitleCenter = false;
            headerHairline = true;
            dockOpacityPct = 84;
            dockBottomMarginDp = 10;
            dockHeightDp = 54;
            dockBorderStrength = 4;
            dockLabelMode = DOCK_LABELS_ACTIVE_ONLY;
            dockIconScalePct = 104;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 3;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_GLASS_GLOW;
            unreadBadgeRadiusDp = 9;
            pinnedRowAccent = true;
            folderCardRadiusDp = 16;
            folderTiltPct = 120;
            folderOpacityPct = 76;
            bubbleRadiusDp = 18;
            bubbleIncomingAlphaPct = 80;
            bubbleOutgoingAlphaPct = 88;
            bubbleGlassRim = true;
            bubbleRimStrength = 4;
            composerStyle = COMPOSER_OUTLINED_GLASS;
            composerRadiusDp = 20;
            composerOpacityPct = 76;
            sendButtonShape = SHAPE_SQUIRCLE;
            sendButtonStyle = BTN_STYLE_GRADIENT;
            composerSideButtonStyle = ICON_BTN_SQUIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 135;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_GLOWING;
            inlineButtonStyle = INLINE_BTN_OUTLINED;
            chatRowDensity = DENSITY_STANDARD;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_OUTLINED;
            profileBtnRadiusDp = 16;
            reactionPillStyle = REACTION_SQUIRCLE;
            servicePillStyle = SERVICE_PILL_GLASS_RIM;
            alertBtnStyle = ALERT_BTN_OUTLINED;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_PRISM_RING;
            searchBarStyle = SEARCH_BAR_OUTLINED;
            waveformStyle = WAVEFORM_SLIM_NEON;
            pinnedBarStyle = PINNED_BAR_GLASS;
            bulletinStyle = BULLETIN_GLASS;
            replyBarStyle = REPLY_BAR_ACCENT_GLOW;
            bubbleShadowGlow = true;
            settingsIconStyle = SETTINGS_ICON_SQUIRCLE;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        } else if (pId == PRESET_SILK_EDITORIAL) {
            motionStyle = MotionCurves.SMOOTH;
            uiAnimSpeedPct = 95;
            pressBounceLevel = BOUNCE_SUBTLE;
            glassSpecularSheen = false;
            fabShape = SHAPE_ROUNDED_SQUARE;
            fabStyle = BTN_STYLE_OUTLINED_GLASS;
            fabCornerRadiusDp = 18;
            fabSizeDp = 52;
            fabIconScalePct = 96;
            fabGlassAlphaPct = 88;
            fabBorderWidthTenths = 9;
            headerStyle = HEADER_STYLE_NATIVE;
            headerButtonStyle = ICON_BTN_OUTLINED_PILL;
            headerButtonRadiusDp = 18;
            headerTitleCenter = true;
            headerHairline = true;
            dockOpacityPct = 86;
            dockBottomMarginDp = 8;
            dockHeightDp = 50;
            dockBorderStrength = 2;
            dockLabelMode = DOCK_LABELS_ACTIVE_ONLY;
            dockIconScalePct = 98;
            dockTabScaleBounce = false;
            chatRowMarginHDp = 12;
            chatRowGapVDp = 4;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = false;
            unreadBadgeStyle = BADGE_OUTLINED;
            unreadBadgeRadiusDp = 10;
            pinnedRowAccent = false;
            folderCardRadiusDp = 18;
            folderTiltPct = 40;
            folderOpacityPct = 82;
            bubbleRadiusDp = 18;
            bubbleIncomingAlphaPct = 92;
            bubbleOutgoingAlphaPct = 94;
            bubbleGlassRim = true;
            bubbleRimStrength = 1;
            composerStyle = COMPOSER_OUTLINED_GLASS;
            composerRadiusDp = 22;
            composerOpacityPct = 90;
            sendButtonShape = SHAPE_CIRCLE;
            sendButtonStyle = BTN_STYLE_OUTLINED_GLASS;
            composerSideButtonStyle = ICON_BTN_BARE;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 70;
            wpTouchRipples = false;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_SLIM;
            inlineButtonStyle = INLINE_BTN_OUTLINED;
            chatRowDensity = DENSITY_SPACIOUS;
            chatRowShadow = false;
            profileBtnStyle = PROFILE_BTN_OUTLINED;
            profileBtnRadiusDp = 18;
            reactionPillStyle = REACTION_OUTLINED;
            servicePillStyle = SERVICE_PILL_OUTLINED;
            alertBtnStyle = ALERT_BTN_OUTLINED;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_OFF;
            searchBarStyle = SEARCH_BAR_OUTLINED;
            waveformStyle = WAVEFORM_NATIVE;
            pinnedBarStyle = PINNED_BAR_OUTLINED;
            bulletinStyle = BULLETIN_OUTLINED;
            replyBarStyle = REPLY_BAR_BOLD_CAPSULE;
            bubbleShadowGlow = false;
            settingsIconStyle = SETTINGS_ICON_CIRCLE;
            onlineDotStyle = ONLINE_DOT_NATIVE;
            glassPrismRim = false;
        } else if (pId == PRESET_CRYSTAL_HALO) {
            motionStyle = MotionCurves.SPRING;
            uiAnimSpeedPct = 108;
            pressBounceLevel = BOUNCE_ELASTIC;
            glassSpecularSheen = true;
            fabShape = SHAPE_SOFT_PILL;
            fabStyle = BTN_STYLE_GLOWING;
            fabCornerRadiusDp = 24;
            fabSizeDp = 56;
            fabIconScalePct = 104;
            fabGlassAlphaPct = 88;
            fabBorderWidthTenths = 12;
            headerStyle = HEADER_STYLE_FROSTED_BAR;
            headerButtonStyle = ICON_BTN_CIRCLE_GLASS;
            headerButtonRadiusDp = 22;
            headerTitleCenter = true;
            headerHairline = true;
            dockOpacityPct = 70;
            dockBottomMarginDp = 12;
            dockHeightDp = 58;
            dockBorderStrength = 4;
            dockLabelMode = DOCK_LABELS_ALWAYS;
            dockIconScalePct = 102;
            dockTabScaleBounce = true;
            chatRowMarginHDp = 10;
            chatRowGapVDp = 4;
            chatRowDividerMode = DIVIDER_HIDDEN;
            chatAvatarRing = true;
            unreadBadgeStyle = BADGE_GLASS_GLOW;
            unreadBadgeRadiusDp = 12;
            pinnedRowAccent = true;
            folderCardRadiusDp = 22;
            folderTiltPct = 115;
            folderOpacityPct = 62;
            bubbleRadiusDp = 23;
            bubbleIncomingAlphaPct = 78;
            bubbleOutgoingAlphaPct = 84;
            bubbleGlassRim = true;
            bubbleRimStrength = 4;
            composerStyle = COMPOSER_CRYSTAL_PILL;
            composerRadiusDp = 26;
            composerOpacityPct = 74;
            sendButtonShape = SHAPE_SOFT_PILL;
            sendButtonStyle = BTN_STYLE_GLOWING;
            composerSideButtonStyle = ICON_BTN_CIRCLE_GLASS;
            wpSwipeEnabled = true;
            wpSwipeIntensityPct = 130;
            wpTouchRipples = true;
            wpSpringInertia = true;
            wpSystemForward = true;
            wpChatParallax = true;
            switchStyle = SWITCH_GLOWING;
            inlineButtonStyle = INLINE_BTN_GLASS_RIM;
            chatRowDensity = DENSITY_SPACIOUS;
            chatRowShadow = true;
            profileBtnStyle = PROFILE_BTN_GLASS_RIM;
            profileBtnRadiusDp = 22;
            reactionPillStyle = REACTION_GLASS_RIM;
            servicePillStyle = SERVICE_PILL_GLASS_RIM;
            alertBtnStyle = ALERT_BTN_SOFT_TINT;
            popupGlassRim = true;
            sheetDragHandle = true;
            wpTouchEffectStyle = WP_TOUCH_STARDUST_BURST;
            searchBarStyle = SEARCH_BAR_GLASS_PILL;
            waveformStyle = WAVEFORM_ACCENT_GLOW;
            pinnedBarStyle = PINNED_BAR_GLASS;
            bulletinStyle = BULLETIN_GLASS;
            replyBarStyle = REPLY_BAR_ACCENT_GLOW;
            bubbleShadowGlow = true;
            settingsIconStyle = SETTINGS_ICON_CIRCLE;
            onlineDotStyle = ONLINE_DOT_GLOW;
            glassPrismRim = true;
        }

            persistAll();
            syncBubbleRadiusWithTelegram();
        }
        notifyChanged();
    }

    public static EnumSet<ModResetGroup> savedGroups() {
        SharedPreferences p = prefs();
        EnumSet<ModResetGroup> groups = EnumSet.noneOf(ModResetGroup.class);
        if (p == null) return groups;
        for (ModResetGroup group : ModResetGroup.values()) {
            if (group.hasSettings(p::contains)) groups.add(group);
        }
        return groups;
    }

    /** Apply one edit after confirmation. A partial style reset no longer matches a named preset. */
    public static void resetGroups(ModResetSelection selection, int account) {
        if (selection == null || selection.isEmpty()) return;
        SharedPreferences p = prefs();
        if (p == null) return;
        synchronized (CustomUiConfig.class) {
            EnumSet<ModResetGroup> saved = savedGroups();
            EnumSet<ModResetGroup> groups = saved.clone();
            groups.retainAll(selection.groups);

            SharedPreferences.Editor editor = p.edit();
            ModResetGroup.remove(groups, key -> {
                PersonalOption.invalidateResetReceipt(key);
                editor.remove(key);
            });
            selection.removeSlots(editor::remove);
            if (selection.masking) ModPrivacy.removeMaskingPreferences(editor);
            if (selection.dock) ModTabs.setHidden(account, false);
            if (groups.contains(ModResetGroup.MODE)) {
                // A retained manual preset must not reactivate custom mode after a selective reset.
                editor.putBoolean(P_MODE_RESET, true);
                if (isBasicMode()) {
                    editor.putInt(P_BASIC_BUBBLE_RAD, SharedConfig.bubbleRadius);
                }
            }
            EnumSet<ModResetGroup> styles = EnumSet.of(ModResetGroup.APPEARANCE, ModResetGroup.BUTTONS,
                    ModResetGroup.PANELS, ModResetGroup.ROWS, ModResetGroup.CHAT, ModResetGroup.MOTION);
            styles.retainAll(saved);
            boolean updateStyle = !Collections.disjoint(groups, styles);
            if (updateStyle) {
                if (groups.containsAll(styles)) {
                    editor.remove(P_PRESET);
                } else {
                    editor.putInt(P_PRESET, PRESET_MANUAL);
                }
            }
            boolean restoreNativeRadius = groups.contains(ModResetGroup.MODE) && isCustomMode();
            editor.apply();
            if (groups.contains(ModResetGroup.WALLPAPER)) MainScreenBackground.invalidateCache();
            if (groups.contains(ModResetGroup.GLASS)) ChatGlassStyle.invalidateCache();
            if (updateStyle || groups.contains(ModResetGroup.MODE)) {
                initialized = false;
                ensureInit();
                if (restoreNativeRadius) syncBubbleRadiusWithTelegram(true);
            }
        }
        notifyChanged();
    }

    public static void resetCustomDefaults() {
        synchronized (CustomUiConfig.class) {
            ensureInit();
            accentOverride = 0;
            systemAccent = false;
            tonalCards = false;
            motionStyle = MotionCurves.SMOOTH;
            hapticLevel = 1;
            ringUnreadOnly = false;
            ringWidthDp = 1;
            unreadBadgeColor = 0;
            compactUnreadBadges = false;
            fabHideStoriesSub = false;
            secondaryFabAction = SEC_FAB_CONTROL_CENTER;
            lumaMotion = true;
            uiAnimSpeedPct = 100;
            wpAnimSpeedPct = 100;
            wpThemeTintPct = 0;
            wpTouchEffectStyle = WP_TOUCH_RIPPLES_SPARKS;
            wpGyroTilt = false;
            wpSyncToChats = true;
            wpParallaxInvert = false;
            applyPreset(PRESET_LIQUID_GLASS);
        }
    }

    private static void persistAll() {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit()
                .putInt(P_MODE, interfaceMode)
                .putInt(P_PRESET, activePreset)
                .putInt(P_ACCENT_OVERRIDE, accentOverride)
                .putBoolean(P_SYSTEM_ACCENT, systemAccent)
                .putBoolean(P_TONAL_CARDS, tonalCards)
                .putInt(P_MOTION_STYLE, motionStyle)
                .putInt(P_CORNER_SCALE, cornerScalePct)
                .putInt(P_PRESS_BOUNCE, pressBounceLevel)
                .putBoolean(P_GLASS_SHEEN, glassSpecularSheen)
                .putInt(P_HAPTIC_LEVEL, hapticLevel)
                .putInt(P_FAB_SHAPE, fabShape)
                .putInt(P_FAB_STYLE, fabStyle)
                .putInt(P_FAB_RADIUS, fabCornerRadiusDp)
                .putInt(P_FAB_SIZE, fabSizeDp)
                .putInt(P_FAB_ICON_SCALE, fabIconScalePct)
                .putInt(P_FAB_ALPHA, fabGlassAlphaPct)
                .putInt(P_FAB_BORDER, fabBorderWidthTenths)
                .putBoolean(P_FAB_HIDE_STORIES, fabHideStoriesSub)
                .putInt(P_HEADER_STYLE, headerStyle)
                .putInt(P_HEADER_BTN_STYLE, headerButtonStyle)
                .putInt(P_HEADER_BTN_RADIUS, headerButtonRadiusDp)
                .putBoolean(P_HEADER_TITLE_CENTER, headerTitleCenter)
                .putBoolean(P_HEADER_HAIRLINE, headerHairline)
                .putInt(P_DOCK_STYLE, dockStyle)
                .putInt(P_DOCK_RADIUS, dockCornerRadiusDp)
                .putInt(P_DOCK_OPACITY, dockOpacityPct)
                .putInt(P_DOCK_BOTTOM_MARGIN, dockBottomMarginDp)
                .putInt(P_DOCK_HEIGHT, dockHeightDp)
                .putInt(P_DOCK_BORDER, dockBorderStrength)
                .putInt(P_DOCK_INDICATOR, dockIndicatorStyle)
                .putInt(P_DOCK_LABELS, dockLabelMode)
                .putInt(P_DOCK_ICON_SCALE, dockIconScalePct)
                .putBoolean(P_DOCK_TAB_BOUNCE, dockTabScaleBounce)
                .putInt(P_ROW_STYLE, chatRowStyle)
                .putInt(P_ROW_RADIUS, chatRowRadiusDp)
                .putInt(P_ROW_MARGIN_H, chatRowMarginHDp)
                .putInt(P_ROW_GAP_V, chatRowGapVDp)
                .putInt(P_ROW_OPACITY, chatRowOpacityPct)
                .putInt(P_ROW_DIVIDER, chatRowDividerMode)
                .putInt(P_AVATAR_SHAPE, chatAvatarShape)
                .putBoolean(P_AVATAR_RING, chatAvatarRing)
                .putBoolean(P_RING_UNREAD_ONLY, ringUnreadOnly)
                .putInt(P_RING_WIDTH, ringWidthDp)
                .putInt(P_BADGE_STYLE, unreadBadgeStyle)
                .putInt(P_BADGE_RADIUS, unreadBadgeRadiusDp)
                .putInt(P_BADGE_COLOR, unreadBadgeColor)
                .putBoolean(P_BADGE_COMPACT, compactUnreadBadges)
                .putBoolean(P_PINNED_ACCENT, pinnedRowAccent)
                .putInt(P_FOLDER_RADIUS, folderCardRadiusDp)
                .putInt(P_FOLDER_TILT, folderTiltPct)
                .putInt(P_FOLDER_OPACITY, folderOpacityPct)
                .putInt(P_BUBBLE_RADIUS, bubbleRadiusDp)
                .putInt(P_BUBBLE_IN_ALPHA, bubbleIncomingAlphaPct)
                .putInt(P_BUBBLE_OUT_ALPHA, bubbleOutgoingAlphaPct)
                .putBoolean(P_BUBBLE_GLASS_RIM, bubbleGlassRim)
                .putInt(P_BUBBLE_RIM_STRENGTH, bubbleRimStrength)
                .putInt(P_COMPOSER_STYLE, composerStyle)
                .putInt(P_COMPOSER_RADIUS, composerRadiusDp)
                .putInt(P_COMPOSER_OPACITY, composerOpacityPct)
                .putInt(P_SEND_BTN_SHAPE, sendButtonShape)
                .putInt(P_SEND_BTN_STYLE, sendButtonStyle)
                .putInt(P_COMPOSER_SIDE_BTN, composerSideButtonStyle)
                .putBoolean(P_WP_SWIPE_ENABLED, wpSwipeEnabled)
                .putInt(P_WP_SWIPE_INTENSITY, wpSwipeIntensityPct)
                .putBoolean(P_WP_TOUCH_RIPPLES, wpTouchRipples)
                .putBoolean(P_WP_SPRING_INERTIA, wpSpringInertia)
                .putBoolean(P_WP_SYSTEM_FORWARD, wpSystemForward)
                .putBoolean(P_WP_CHAT_PARALLAX, wpChatParallax)
                .putBoolean(P_WP_GYRO_TILT, wpGyroTilt)
                .putBoolean(P_WP_SYNC_TO_CHATS, wpSyncToChats)
                .putInt(P_ROW_DENSITY, chatRowDensity)
                .putBoolean(P_ROW_SHADOW, chatRowShadow)
                .putInt(P_SWITCH_STYLE, switchStyle)
                .putInt(P_INLINE_BTN_STYLE, inlineButtonStyle)
                .putInt(P_SEC_FAB_ACTION, secondaryFabAction)
                .putInt(P_PROFILE_BTN_STYLE, profileBtnStyle)
                .putInt(P_PROFILE_BTN_RADIUS, profileBtnRadiusDp)
                .putInt(P_REACTION_PILL_STYLE, reactionPillStyle)
                .putInt(P_SERVICE_PILL_STYLE, servicePillStyle)
                .putInt(P_ALERT_BTN_STYLE, alertBtnStyle)
                .putBoolean(P_POPUP_GLASS_RIM, popupGlassRim)
                .putBoolean(P_SHEET_DRAG_HANDLE, sheetDragHandle)
                .putBoolean(P_LUMA_MOTION, lumaMotion)
                .putInt(P_UI_ANIM_SPEED, uiAnimSpeedPct)
                .putInt(P_WP_ANIM_SPEED, wpAnimSpeedPct)
                .putInt(P_WP_THEME_TINT, wpThemeTintPct)
                .putInt(P_WP_TOUCH_EFFECT, wpTouchEffectStyle)
                .putInt(P_SEARCH_BAR_STYLE, searchBarStyle)
                .putInt(P_WAVEFORM_STYLE, waveformStyle)
                .putInt(P_PINNED_BAR_STYLE, pinnedBarStyle)
                .putInt(P_BULLETIN_STYLE, bulletinStyle)
                .putInt(P_REPLY_BAR_STYLE, replyBarStyle)
                .putBoolean(P_BUBBLE_SHADOW_GLOW, bubbleShadowGlow)
                .putBoolean(P_WP_PARALLAX_INVERT, wpParallaxInvert)
                .putInt(P_SETTINGS_ICON_STYLE, settingsIconStyle)
                .putInt(P_ONLINE_DOT_STYLE, onlineDotStyle)
                .putBoolean(P_GLASS_PRISM_RIM, glassPrismRim)
                .apply();
    }

    // ---- Effective Accent & Geometry Helpers ----

    public static int getAccentOverride() {
        ensureInit();
        return systemAccent ? AuraPalette.accent() : accentOverride;
    }

    public static int getEffectiveAccent(int themeFallback) {
        if (!isCustomMode()) return themeFallback;
        int accent = getAccentOverride();
        return accent != 0 ? accent : themeFallback;
    }

    public static boolean isSystemAccent() { ensureInit(); return systemAccent; }

    public static void setSystemAccent(boolean enabled) {
        ensureInit();
        systemAccent = enabled;
        prefs().edit().putBoolean(P_SYSTEM_ACCENT, enabled).apply();
        notifyChanged();
    }

    public static boolean isTonalCards() { ensureInit(); return tonalCards; }

    public static void setTonalCards(boolean enabled) {
        ensureInit();
        tonalCards = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_TONAL_CARDS, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setAccentOverride(int argb) {
        ensureInit();
        accentOverride = opaqueOrDefault(argb);
        systemAccent = false;
        prefs().edit().putInt(P_ACCENT_OVERRIDE, accentOverride).putBoolean(P_SYSTEM_ACCENT, false).apply();
        notifyChanged();
    }

    public static int getCornerScalePct() {
        ensureInit();
        return cornerScalePct;
    }

    public static float scaleRadiusDp(float baseDp) {
        ensureInit();
        if (interfaceMode != MODE_CUSTOM) {
            return baseDp;
        }
        return baseDp * (cornerScalePct / 100f);
    }

    public static float scaleRadiusPx(float baseDp) {
        return AndroidUtilities.dpf2(scaleRadiusDp(baseDp));
    }

    public static void setCornerScalePct(int pct) {
        ensureInit();
        cornerScalePct = clamp(pct, 60, 140);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_CORNER_SCALE, cornerScalePct);
        markManualPreset(ed);
        ed.apply();
        syncBubbleRadiusWithTelegram();
        notifyChanged();
    }

    public static int getPressBounceLevel() {
        ensureInit();
        return pressBounceLevel;
    }

    public static float getEffectivePressScale() {
        ensureInit();
        if (interfaceMode != MODE_CUSTOM) {
            return 1f;
        }
        switch (pressBounceLevel) {
            case BOUNCE_SUBTLE: return 0.96f;
            case BOUNCE_SNAPPY: return 0.92f;
            case BOUNCE_ELASTIC: return 0.87f;
            default: return 1f;
        }
    }

    public static void setPressBounceLevel(int level) {
        ensureInit();
        pressBounceLevel = clamp(level, BOUNCE_OFF, BOUNCE_ELASTIC);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_PRESS_BOUNCE, pressBounceLevel);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static boolean isGlassSpecularSheen() {
        ensureInit();
        return glassSpecularSheen;
    }

    public static boolean isEffectiveGlassSheen() {
        ensureInit();
        return interfaceMode == MODE_CUSTOM && glassSpecularSheen;
    }

    public static void setGlassSpecularSheen(boolean enabled) {
        ensureInit();
        glassSpecularSheen = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_GLASS_SHEEN, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static int getHapticLevel() {
        ensureInit();
        return hapticLevel;
    }

    public static void setHapticLevel(int level) {
        ensureInit();
        hapticLevel = clamp(level, 0, 2);
        prefs().edit().putInt(P_HAPTIC_LEVEL, hapticLevel).apply();
        notifyChanged();
    }

    // ---- FAB Getters & Setters ----

    public static int getFabShape() { ensureInit(); return fabShape; }
    public static int getFabStyle() { ensureInit(); return fabStyle; }
    public static int getFabCornerRadiusDp() { ensureInit(); return fabCornerRadiusDp; }
    public static int getFabSizeDp() { ensureInit(); return fabSizeDp; }
    public static int getFabIconScalePct() { ensureInit(); return fabIconScalePct; }
    public static int getFabGlassAlphaPct() { ensureInit(); return fabGlassAlphaPct; }
    public static int getFabBorderWidthTenths() { ensureInit(); return fabBorderWidthTenths; }
    public static float getFabBorderWidthDp() { ensureInit(); return fabBorderWidthTenths / 10f; }
    public static boolean isFabHideStoriesSub() { ensureInit(); return secondaryFabAction == SEC_FAB_HIDDEN; }
    public static int getSecondaryFabAction() { ensureInit(); return secondaryFabAction; }

    public static void setFabShape(int v) {
        ensureInit();
        fabShape = clamp(v, SHAPE_CIRCLE, SHAPE_CUT_CORNER);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_SHAPE, fabShape);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabStyle(int v) {
        ensureInit();
        fabStyle = clamp(v, BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_STYLE, fabStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabCornerRadiusDp(int dpVal) {
        ensureInit();
        fabCornerRadiusDp = clamp(dpVal, 6, 28);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_RADIUS, fabCornerRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabSizeDp(int dpVal) {
        ensureInit();
        fabSizeDp = clamp(dpVal, 44, 64);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_SIZE, fabSizeDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabIconScalePct(int pct) {
        ensureInit();
        fabIconScalePct = clamp(pct, 75, 125);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_ICON_SCALE, fabIconScalePct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabGlassAlphaPct(int pct) {
        ensureInit();
        fabGlassAlphaPct = clamp(pct, 35, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_ALPHA, fabGlassAlphaPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabBorderWidthTenths(int tenths) {
        ensureInit();
        fabBorderWidthTenths = clamp(tenths, 0, 25);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FAB_BORDER, fabBorderWidthTenths);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFabHideStoriesSub(boolean hide) {
        setSecondaryFabAction(hide ? SEC_FAB_HIDDEN : SEC_FAB_STORIES);
    }

    public static void setSecondaryFabAction(int action) {
        ensureInit();
        secondaryFabAction = clamp(action, SEC_FAB_STORIES, SEC_FAB_HIDDEN);
        fabHideStoriesSub = (secondaryFabAction == SEC_FAB_HIDDEN);
        prefs().edit()
                .putInt(P_SEC_FAB_ACTION, secondaryFabAction)
                .putBoolean(P_FAB_HIDE_STORIES, fabHideStoriesSub)
                .apply();
        notifyChanged();
    }

    // ---- Header Getters & Setters ----

    public static int getHeaderStyle() { ensureInit(); return headerStyle; }
    public static int getHeaderButtonStyle() { ensureInit(); return headerButtonStyle; }
    public static int getHeaderButtonRadiusDp() { ensureInit(); return headerButtonRadiusDp; }
    public static boolean isHeaderTitleCenter() { ensureInit(); return headerTitleCenter; }
    public static boolean isHeaderHairline() { ensureInit(); return headerHairline; }

    public static void setHeaderStyle(int v) {
        ensureInit();
        headerStyle = clamp(v, HEADER_STYLE_NATIVE, HEADER_STYLE_FROSTED_BAR);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_HEADER_STYLE, headerStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setHeaderButtonStyle(int v) {
        ensureInit();
        headerButtonStyle = clamp(v, ICON_BTN_BARE, ICON_BTN_SOFT_TINT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_HEADER_BTN_STYLE, headerButtonStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setHeaderButtonRadiusDp(int dpVal) {
        ensureInit();
        headerButtonRadiusDp = clamp(dpVal, 6, 22);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_HEADER_BTN_RADIUS, headerButtonRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setHeaderTitleCenter(boolean center) {
        ensureInit();
        headerTitleCenter = center;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_HEADER_TITLE_CENTER, center);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setHeaderHairline(boolean show) {
        ensureInit();
        headerHairline = show;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_HEADER_HAIRLINE, show);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    // ---- Bottom Dock Getters & Setters ----

    public static int getDockStyle() { ensureInit(); return dockStyle; }
    public static int getDockCornerRadiusDp() { ensureInit(); return dockCornerRadiusDp; }
    public static int getDockOpacityPct() { ensureInit(); return dockOpacityPct; }
    public static int getDockBottomMarginDp() { ensureInit(); return dockBottomMarginDp; }
    public static int getDockHeightDp() { ensureInit(); return dockHeightDp; }
    public static int getDockBorderStrength() { ensureInit(); return dockBorderStrength; }
    public static int getDockIndicatorStyle() { ensureInit(); return dockIndicatorStyle; }
    public static int getDockLabelMode() { ensureInit(); return dockLabelMode; }
    public static int getDockIconScalePct() { ensureInit(); return dockIconScalePct; }
    public static boolean isDockTabScaleBounce() { ensureInit(); return dockTabScaleBounce; }

    public static void setDockStyle(int v) {
        ensureInit();
        dockStyle = clamp(v, DOCK_STYLE_GLASS_PILL, DOCK_STYLE_CONTOUR_GLASS);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_STYLE, dockStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockCornerRadiusDp(int dpVal) {
        ensureInit();
        dockCornerRadiusDp = clamp(dpVal, 0, 34);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_RADIUS, dockCornerRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockOpacityPct(int pct) {
        ensureInit();
        dockOpacityPct = clamp(pct, 30, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_OPACITY, dockOpacityPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockBottomMarginDp(int dpVal) {
        ensureInit();
        dockBottomMarginDp = clamp(dpVal, 0, 20);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_BOTTOM_MARGIN, dockBottomMarginDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockHeightDp(int dpVal) {
        ensureInit();
        dockHeightDp = clamp(dpVal, 46, 64);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_HEIGHT, dockHeightDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockBorderStrength(int s) {
        ensureInit();
        dockBorderStrength = clamp(s, 0, 5);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_BORDER, dockBorderStrength);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockIndicatorStyle(int v) {
        ensureInit();
        dockIndicatorStyle = clamp(v, TAB_IND_SOFT_PILL, TAB_IND_NONE);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_INDICATOR, dockIndicatorStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockLabelMode(int v) {
        ensureInit();
        dockLabelMode = clamp(v, DOCK_LABELS_ALWAYS, DOCK_LABELS_ICONS_ONLY);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_LABELS, dockLabelMode);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockIconScalePct(int pct) {
        ensureInit();
        dockIconScalePct = clamp(pct, 80, 125);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_DOCK_ICON_SCALE, dockIconScalePct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setDockTabScaleBounce(boolean bounce) {
        ensureInit();
        dockTabScaleBounce = bounce;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_DOCK_TAB_BOUNCE, bounce);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    // ---- Chat List Rows & Folders ----

    public static int getChatRowStyle() { ensureInit(); return chatRowStyle; }
    public static int getChatRowRadiusDp() { ensureInit(); return chatRowRadiusDp; }
    public static int getChatRowMarginHDp() { ensureInit(); return chatRowMarginHDp; }
    public static int getChatRowGapVDp() { ensureInit(); return chatRowGapVDp; }
    public static int getChatRowOpacityPct() { ensureInit(); return chatRowOpacityPct; }
    public static int getChatRowDividerMode() { ensureInit(); return chatRowDividerMode; }

    public static int getEffectiveChatRowDividerMode() {
        ensureInit();
        if (interfaceMode != MODE_CUSTOM) return DIVIDER_DEFAULT;
        if (chatRowDividerMode != DIVIDER_DEFAULT) return chatRowDividerMode;
        return chatRowStyle == ROW_STYLE_CLASSIC ? DIVIDER_DEFAULT : DIVIDER_HIDDEN;
    }
    public static int getChatAvatarShape() { ensureInit(); return chatAvatarShape; }
    public static boolean isChatAvatarRing() { ensureInit(); return chatAvatarRing; }
    public static boolean isRingUnreadOnly() { ensureInit(); return ringUnreadOnly; }
    public static int getRingWidthDp() { ensureInit(); return ringWidthDp; }
    public static int getUnreadBadgeStyle() { ensureInit(); return unreadBadgeStyle; }
    public static int getUnreadBadgeRadiusDp() { ensureInit(); return unreadBadgeRadiusDp; }
    public static int getUnreadBadgeColor() { ensureInit(); return unreadBadgeColor; }
    public static boolean isCompactUnreadBadges() { ensureInit(); return compactUnreadBadges; }

    public static int effectiveBadgeColor(int fallback) {
        if (!isCustomMode()) return fallback;
        return unreadBadgeColor != 0 ? unreadBadgeColor : getEffectiveAccent(fallback);
    }

    public static boolean isPinnedRowAccent() { ensureInit(); return pinnedRowAccent; }
    public static int getFolderCardRadiusDp() { ensureInit(); return folderCardRadiusDp; }
    public static int getFolderTiltPct() { ensureInit(); return folderTiltPct; }
    public static int getFolderOpacityPct() { ensureInit(); return folderOpacityPct; }

    public static void setChatRowStyle(int v) {
        ensureInit();
        chatRowStyle = clamp(v, ROW_STYLE_CLASSIC, ROW_STYLE_AIRY_MINIMAL);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_STYLE, chatRowStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowRadiusDp(int dpVal) {
        ensureInit();
        chatRowRadiusDp = clamp(dpVal, 6, 26);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_RADIUS, chatRowRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowMarginHDp(int dpVal) {
        ensureInit();
        chatRowMarginHDp = clamp(dpVal, 0, 16);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_MARGIN_H, chatRowMarginHDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowGapVDp(int dpVal) {
        ensureInit();
        chatRowGapVDp = clamp(dpVal, 0, 8);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_GAP_V, chatRowGapVDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowOpacityPct(int pct) {
        ensureInit();
        chatRowOpacityPct = clamp(pct, 20, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_OPACITY, chatRowOpacityPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowDividerMode(int v) {
        ensureInit();
        chatRowDividerMode = clamp(v, DIVIDER_DEFAULT, DIVIDER_HIDDEN);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_DIVIDER, chatRowDividerMode);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatAvatarShape(int v) {
        ensureInit();
        chatAvatarShape = clamp(v, AVATAR_FOLLOW_SYSTEM, AVATAR_SOFT_SQUARE);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_AVATAR_SHAPE, chatAvatarShape);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatAvatarRing(boolean ring) {
        ensureInit();
        chatAvatarRing = ring;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_AVATAR_RING, ring);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setRingUnreadOnly(boolean unreadOnly) {
        ensureInit();
        ringUnreadOnly = unreadOnly;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_RING_UNREAD_ONLY, unreadOnly);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setRingWidthDp(int width) {
        ensureInit();
        ringWidthDp = clamp(width, 1, 3);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_RING_WIDTH, ringWidthDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setUnreadBadgeStyle(int v) {
        ensureInit();
        unreadBadgeStyle = clamp(v, BADGE_CLASSIC_PILL, BADGE_SOFT_TINT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BADGE_STYLE, unreadBadgeStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setUnreadBadgeRadiusDp(int dpVal) {
        ensureInit();
        unreadBadgeRadiusDp = clamp(dpVal, 4, 14);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BADGE_RADIUS, unreadBadgeRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    private static int opaqueOrDefault(int color) {
        return color == 0 ? 0 : color | 0xff000000;
    }

    public static void setUnreadBadgeColor(int color) {
        ensureInit();
        unreadBadgeColor = opaqueOrDefault(color);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BADGE_COLOR, unreadBadgeColor);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setCompactUnreadBadges(boolean compact) {
        ensureInit();
        compactUnreadBadges = compact;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_BADGE_COMPACT, compact);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setPinnedRowAccent(boolean accent) {
        ensureInit();
        pinnedRowAccent = accent;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_PINNED_ACCENT, accent);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFolderCardRadiusDp(int dpVal) {
        ensureInit();
        folderCardRadiusDp = clamp(dpVal, 8, 24);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FOLDER_RADIUS, folderCardRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFolderTiltPct(int pct) {
        ensureInit();
        folderTiltPct = clamp(pct, 0, 150);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FOLDER_TILT, folderTiltPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setFolderOpacityPct(int pct) {
        ensureInit();
        folderOpacityPct = clamp(pct, 30, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_FOLDER_OPACITY, folderOpacityPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    // ---- Chat Bubbles & Composer ----

    public static int getBubbleRadiusDp() { ensureInit(); return bubbleRadiusDp; }
    public static int getBubbleIncomingAlphaPct() { ensureInit(); return bubbleIncomingAlphaPct; }
    public static int getBubbleOutgoingAlphaPct() { ensureInit(); return bubbleOutgoingAlphaPct; }
    public static boolean isBubbleGlassRim() { ensureInit(); return bubbleGlassRim; }
    public static int getBubbleRimStrength() { ensureInit(); return bubbleRimStrength; }
    public static int getComposerStyle() { ensureInit(); return composerStyle; }
    public static int getComposerRadiusDp() { ensureInit(); return composerRadiusDp; }
    public static int getComposerOpacityPct() { ensureInit(); return composerOpacityPct; }
    public static int getSendButtonShape() { ensureInit(); return sendButtonShape; }
    public static int getSendButtonStyle() { ensureInit(); return sendButtonStyle; }
    public static int getComposerSideButtonStyle() { ensureInit(); return composerSideButtonStyle; }

    public static float getEffectiveBubbleAlphaFactor(boolean isOut) {
        ensureInit();
        float base = ChatGlassStyle.getBubbleAlphaFactor();
        if (interfaceMode != MODE_CUSTOM) {
            return base;
        }
        float custom = (isOut ? bubbleOutgoingAlphaPct : bubbleIncomingAlphaPct) / 100f;
        return Math.max(0.32f, Math.min(1f, base * custom));
    }

    public static void setBubbleRadiusDp(int dpVal) {
        ensureInit();
        bubbleRadiusDp = clamp(dpVal, MIN_BUBBLE_RADIUS_DP, MAX_BUBBLE_RADIUS_DP);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BUBBLE_RADIUS, bubbleRadiusDp);
        markManualPreset(ed);
        ed.apply();
        syncBubbleRadiusWithTelegram();
        notifyChanged();
    }

    public static void setBubbleIncomingAlphaPct(int pct) {
        ensureInit();
        bubbleIncomingAlphaPct = clamp(pct, 40, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BUBBLE_IN_ALPHA, bubbleIncomingAlphaPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setBubbleOutgoingAlphaPct(int pct) {
        ensureInit();
        bubbleOutgoingAlphaPct = clamp(pct, 40, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BUBBLE_OUT_ALPHA, bubbleOutgoingAlphaPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setBubbleGlassRim(boolean enabled) {
        ensureInit();
        bubbleGlassRim = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_BUBBLE_GLASS_RIM, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setBubbleRimStrength(int s) {
        ensureInit();
        bubbleRimStrength = clamp(s, 1, 5);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BUBBLE_RIM_STRENGTH, bubbleRimStrength);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setComposerStyle(int v) {
        ensureInit();
        composerStyle = clamp(v, COMPOSER_STANDARD, COMPOSER_SOFT_CARD);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_COMPOSER_STYLE, composerStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setComposerRadiusDp(int dpVal) {
        ensureInit();
        composerRadiusDp = clamp(dpVal, 10, 28);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_COMPOSER_RADIUS, composerRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setComposerOpacityPct(int pct) {
        ensureInit();
        composerOpacityPct = clamp(pct, 35, 100);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_COMPOSER_OPACITY, composerOpacityPct);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setSendButtonShape(int v) {
        ensureInit();
        sendButtonShape = clamp(v, SHAPE_CIRCLE, SHAPE_SOFT_PILL);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SEND_BTN_SHAPE, sendButtonShape);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setSendButtonStyle(int v) {
        ensureInit();
        sendButtonStyle = clamp(v, BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SEND_BTN_STYLE, sendButtonStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setComposerSideButtonStyle(int v) {
        ensureInit();
        composerSideButtonStyle = clamp(v, ICON_BTN_BARE, ICON_BTN_SOFT_TINT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_COMPOSER_SIDE_BTN, composerSideButtonStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    // ---- Live Wallpaper Swipe Physics (works in BOTH modes whenever a wallpaper is active!) ----

    public static boolean isWallpaperSwipeEnabled() { ensureInit(); return wpSwipeEnabled; }
    public static int getWallpaperSwipeIntensityPct() { ensureInit(); return wpSwipeIntensityPct; }
    public static float getWallpaperSwipeScale() { ensureInit(); return wpSwipeEnabled ? (wpSwipeIntensityPct / 100f) : 0f; }
    public static boolean isWallpaperTouchRipplesEnabled() { ensureInit(); return wpTouchRipples && wpTouchEffectStyle != WP_TOUCH_OFF; }
    public static boolean isWallpaperTouchRipplesRaw() { ensureInit(); return wpTouchRipples && wpTouchEffectStyle != WP_TOUCH_OFF; }
    public static int getWallpaperTouchEffectStyle() { ensureInit(); return wpTouchRipples ? wpTouchEffectStyle : WP_TOUCH_OFF; }
    public static int getWallpaperAnimSpeedPct() { ensureInit(); return wpAnimSpeedPct; }
    public static float getWallpaperAnimSpeedScale() { ensureInit(); return wpAnimSpeedPct / 100f; }
    public static int getWallpaperThemeTintPct() { ensureInit(); return wpThemeTintPct; }
    public static int getUiAnimSpeedPct() { ensureInit(); return uiAnimSpeedPct; }
    public static float getUiAnimDurationScale() { ensureInit(); return 100f / Math.max(50, uiAnimSpeedPct); }
    public static int getProfileBtnStyle() { ensureInit(); return profileBtnStyle; }
    public static int getProfileBtnRadiusDp() { ensureInit(); return profileBtnRadiusDp; }
    public static int getReactionPillStyle() { ensureInit(); return reactionPillStyle; }
    public static int getServicePillStyle() { ensureInit(); return servicePillStyle; }
    public static int getAlertBtnStyle() { ensureInit(); return alertBtnStyle; }
    public static boolean isPopupGlassRim() { ensureInit(); return popupGlassRim; }
    public static boolean isSheetDragHandle() { ensureInit(); return sheetDragHandle; }
    public static int getSearchBarStyle() { ensureInit(); return searchBarStyle; }
    public static int getWaveformStyle() { ensureInit(); return waveformStyle; }
    public static int getPinnedBarStyle() { ensureInit(); return pinnedBarStyle; }
    public static int getBulletinStyle() { ensureInit(); return bulletinStyle; }
    public static int getReplyBarStyle() { ensureInit(); return replyBarStyle; }
    public static boolean isBubbleShadowGlow() { ensureInit(); return bubbleShadowGlow; }
    public static boolean isWallpaperParallaxInvert() { ensureInit(); return wpParallaxInvert; }
    public static int getSettingsIconStyle() { ensureInit(); return settingsIconStyle; }
    public static int getOnlineDotStyle() { ensureInit(); return onlineDotStyle; }
    public static boolean isGlassPrismRim() { ensureInit(); return glassPrismRim; }
    public static boolean isEffectiveGlassPrismRim() { ensureInit(); return interfaceMode == MODE_CUSTOM && glassPrismRim; }

    public static void setGlassPrismRim(boolean enabled) {
        ensureInit();
        glassPrismRim = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_GLASS_PRISM_RIM, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setSettingsIconStyle(int style) {
        ensureInit();
        settingsIconStyle = clamp(style, SETTINGS_ICON_NATIVE, SETTINGS_ICON_SOFT_TINT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SETTINGS_ICON_STYLE, settingsIconStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setOnlineDotStyle(int style) {
        ensureInit();
        onlineDotStyle = clamp(style, ONLINE_DOT_NATIVE, ONLINE_DOT_ACCENT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ONLINE_DOT_STYLE, onlineDotStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setPinnedBarStyle(int style) {
        ensureInit();
        pinnedBarStyle = clamp(style, PINNED_BAR_NATIVE, PINNED_BAR_SOFT_PILL);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_PINNED_BAR_STYLE, pinnedBarStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setBulletinStyle(int style) {
        ensureInit();
        bulletinStyle = clamp(style, BULLETIN_NATIVE, BULLETIN_SOFT_TINT);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_BULLETIN_STYLE, bulletinStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setReplyBarStyle(int style) {
        ensureInit();
        replyBarStyle = clamp(style, REPLY_BAR_NATIVE, REPLY_BAR_GLASS_FRAME);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_REPLY_BAR_STYLE, replyBarStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setBubbleShadowGlow(boolean enabled) {
        ensureInit();
        bubbleShadowGlow = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_BUBBLE_SHADOW_GLOW, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setWallpaperParallaxInvert(boolean invert) {
        ensureInit();
        wpParallaxInvert = invert;
        prefs().edit().putBoolean(P_WP_PARALLAX_INVERT, invert).apply();
        notifyChanged();
    }

    public static void applyRandomHarmonicStyle() {
        synchronized (CustomUiConfig.class) {
            ensureInit();
            java.util.Random r = new java.util.Random();
            transitionMode(MODE_CUSTOM);
            activePreset = PRESET_MANUAL;

        // Index zero follows the current theme.
        systemAccent = false;
        tonalCards = false;
        accentOverride = ACCENT_SWATCHES[1 + r.nextInt(ACCENT_SWATCHES.length - 1)];
        cornerScalePct = 85 + r.nextInt(7) * 5; // 85..115%
        pressBounceLevel = 1 + r.nextInt(3);
        glassSpecularSheen = r.nextInt(4) != 0;

        fabShape = r.nextInt(SHAPE_CUT_CORNER + 1);
        fabStyle = r.nextInt(BTN_STYLE_GLOWING + 1);
        fabCornerRadiusDp = 10 + r.nextInt(9) * 2;
        fabSizeDp = 50 + r.nextInt(5) * 2;
        fabGlassAlphaPct = 70 + r.nextInt(7) * 5;
        fabBorderWidthTenths = 6 + r.nextInt(13);

        headerStyle = 1 + r.nextInt(HEADER_STYLE_FROSTED_BAR);
        headerButtonStyle = r.nextInt(ICON_BTN_SOFT_TINT + 1);
        headerTitleCenter = r.nextBoolean();
        headerHairline = r.nextBoolean();
        searchBarStyle = 1 + r.nextInt(SEARCH_BAR_SOFT_CARD);

        dockStyle = r.nextInt(DOCK_STYLE_CONTOUR_GLASS + 1);
        dockCornerRadiusDp = dockStyle == DOCK_STYLE_EDGE_TO_EDGE ? 14 : (20 + r.nextInt(7) * 2);
        dockOpacityPct = 65 + r.nextInt(7) * 5;
        dockBottomMarginDp = dockStyle == DOCK_STYLE_EDGE_TO_EDGE ? 0 : (4 + r.nextInt(6) * 2);
        dockHeightDp = 52 + r.nextInt(5) * 2;
        dockBorderStrength = 1 + r.nextInt(5);
        dockIndicatorStyle = r.nextInt(TAB_IND_OUTLINED_RING + 1);
        dockLabelMode = r.nextInt(DOCK_LABELS_ICONS_ONLY + 1);

        chatRowStyle = 1 + r.nextInt(ROW_STYLE_AIRY_MINIMAL);
        chatRowRadiusDp = 12 + r.nextInt(7) * 2;
        folderCardRadiusDp = clamp(chatRowRadiusDp, 8, 24);
        chatRowMarginHDp = 6 + r.nextInt(6);
        chatRowGapVDp = 2 + r.nextInt(4);
        chatRowOpacityPct = 60 + r.nextInt(7) * 5;
        chatRowDividerMode = DIVIDER_HIDDEN;
        chatRowDensity = r.nextInt(DENSITY_SPACIOUS + 1);
        chatRowShadow = r.nextBoolean();
        chatAvatarShape = 1 + r.nextInt(AVATAR_SOFT_SQUARE);
        chatAvatarRing = r.nextBoolean();
        unreadBadgeStyle = r.nextInt(BADGE_SOFT_TINT + 1);
        unreadBadgeRadiusDp = 6 + r.nextInt(8);
        pinnedRowAccent = r.nextBoolean();

        bubbleRadiusDp = 14 + r.nextInt(11);
        bubbleIncomingAlphaPct = 75 + r.nextInt(5) * 5;
        bubbleOutgoingAlphaPct = 80 + r.nextInt(5) * 5;
        bubbleGlassRim = true;
        bubbleRimStrength = 2 + r.nextInt(4);
        bubbleShadowGlow = r.nextBoolean();
        composerStyle = 1 + r.nextInt(COMPOSER_SOFT_CARD);
        composerRadiusDp = 16 + r.nextInt(6) * 2;
        sendButtonShape = r.nextInt(SHAPE_SOFT_PILL + 1);
        sendButtonStyle = r.nextInt(BTN_STYLE_GLOWING + 1);
        composerSideButtonStyle = r.nextInt(ICON_BTN_SOFT_TINT + 1);

        switchStyle = r.nextInt(SWITCH_GLOWING + 1);
        inlineButtonStyle = 1 + r.nextInt(INLINE_BTN_SOFT_CAPSULE);
        profileBtnStyle = 1 + r.nextInt(PROFILE_BTN_SOFT_PILL);
        profileBtnRadiusDp = 12 + r.nextInt(8) * 2;
        reactionPillStyle = 1 + r.nextInt(REACTION_SQUIRCLE);
        servicePillStyle = 1 + r.nextInt(SERVICE_PILL_SOFT_CAPSULE);
        alertBtnStyle = 1 + r.nextInt(ALERT_BTN_OUTLINED);
        waveformStyle = 1 + r.nextInt(WAVEFORM_ACCENT_GLOW);
        pinnedBarStyle = 1 + r.nextInt(PINNED_BAR_SOFT_PILL);
        bulletinStyle = 1 + r.nextInt(BULLETIN_SOFT_TINT);
        replyBarStyle = 1 + r.nextInt(REPLY_BAR_GLASS_FRAME);
        settingsIconStyle = 1 + r.nextInt(SETTINGS_ICON_SOFT_TINT);
        onlineDotStyle = r.nextInt(ONLINE_DOT_ACCENT + 1);
        glassPrismRim = r.nextInt(4) != 0;
        popupGlassRim = true;
        sheetDragHandle = true;

        wpSwipeEnabled = true;
        wpTouchEffectStyle = 1 + r.nextInt(WP_TOUCH_PRISM_RING);
        wpTouchRipples = true;

            persistAll();
            syncBubbleRadiusWithTelegram();
        }
        notifyChanged();
    }

    public static void setSearchBarStyle(int style) {
        ensureInit();
        searchBarStyle = clamp(style, SEARCH_BAR_NATIVE, SEARCH_BAR_SOFT_CARD);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SEARCH_BAR_STYLE, searchBarStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setWaveformStyle(int style) {
        ensureInit();
        waveformStyle = clamp(style, WAVEFORM_NATIVE, WAVEFORM_ACCENT_GLOW);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_WAVEFORM_STYLE, waveformStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static String formatAccentHex(int argb) {
        if (argb == 0) {
            return "";
        }
        return String.format(Locale.ROOT, "#%06X", (0xFFFFFF & argb));
    }

    public static int parseHexColor(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() != 6 && s.length() != 8) {
            return 0;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) return 0;
        }
        try {
            long val = Long.parseLong(s, 16);
            if (s.length() == 6) {
                return (int) (0xFF000000L | val);
            }
            return (int) (0xFF000000L | (val & 0x00FFFFFFL));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static boolean isWallpaperSpringInertiaEnabled() { ensureInit(); return wpSpringInertia; }
    public static boolean isWallpaperSystemForwardEnabled() { ensureInit(); return wpSwipeEnabled && wpSystemForward; }
    public static boolean isWallpaperSystemForwardRaw() { ensureInit(); return wpSystemForward; }
    public static boolean isWallpaperChatParallaxEnabled() { ensureInit(); return wpSwipeEnabled && wpChatParallax; }
    public static boolean isWallpaperChatParallaxRaw() { ensureInit(); return wpChatParallax; }
    public static boolean isWallpaperGyroEnabled() { ensureInit(); return wpSwipeEnabled && wpGyroTilt; }
    public static boolean isWallpaperGyroRaw() { ensureInit(); return wpGyroTilt; }
    public static boolean isWallpaperSyncToChats() { ensureInit(); return wpSyncToChats; }
    public static int getChatRowDensity() { ensureInit(); return chatRowDensity; }
    public static boolean isChatRowShadow() { ensureInit(); return chatRowShadow; }
    public static int getSwitchStyle() { ensureInit(); return switchStyle; }

    public static void setWallpaperSyncToChats(boolean enabled) {
        ensureInit();
        wpSyncToChats = enabled;
        prefs().edit().putBoolean(P_WP_SYNC_TO_CHATS, enabled).apply();
        notifyChanged();
    }

    public static void setChatRowDensity(int density) {
        ensureInit();
        chatRowDensity = clamp(density, DENSITY_COMPACT, DENSITY_SPACIOUS);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ROW_DENSITY, chatRowDensity);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setChatRowShadow(boolean enabled) {
        ensureInit();
        chatRowShadow = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_ROW_SHADOW, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }
    public static int getInlineButtonStyle() { ensureInit(); return inlineButtonStyle; }

    public static void setWallpaperGyroTilt(boolean enabled) {
        ensureInit();
        wpGyroTilt = enabled;
        prefs().edit().putBoolean(P_WP_GYRO_TILT, enabled).apply();
        notifyChanged();
    }

    public static void setSwitchStyle(int style) {
        ensureInit();
        switchStyle = clamp(style, SWITCH_CLASSIC, SWITCH_GLOWING);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SWITCH_STYLE, switchStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setInlineButtonStyle(int style) {
        ensureInit();
        inlineButtonStyle = clamp(style, INLINE_BTN_NATIVE, INLINE_BTN_SOFT_CAPSULE);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_INLINE_BTN_STYLE, inlineButtonStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setWallpaperSwipeEnabled(boolean enabled) {
        ensureInit();
        wpSwipeEnabled = enabled;
        prefs().edit().putBoolean(P_WP_SWIPE_ENABLED, enabled).apply();
        notifyChanged();
    }

    public static void setWallpaperSwipeIntensityPct(int pct) {
        ensureInit();
        wpSwipeIntensityPct = clamp(pct, 0, 200);
        prefs().edit().putInt(P_WP_SWIPE_INTENSITY, wpSwipeIntensityPct).apply();
        notifyChanged();
    }

    public static void setWallpaperTouchRipples(boolean enabled) {
        ensureInit();
        wpTouchRipples = enabled;
        if (enabled && wpTouchEffectStyle == WP_TOUCH_OFF) {
            wpTouchEffectStyle = WP_TOUCH_RIPPLES_SPARKS;
        }
        prefs().edit()
                .putBoolean(P_WP_TOUCH_RIPPLES, enabled)
                .putInt(P_WP_TOUCH_EFFECT, wpTouchEffectStyle)
                .apply();
        notifyChanged();
    }

    public static void setWallpaperTouchEffectStyle(int style) {
        ensureInit();
        wpTouchEffectStyle = clamp(style, WP_TOUCH_OFF, WP_TOUCH_PRISM_RING);
        wpTouchRipples = (wpTouchEffectStyle != WP_TOUCH_OFF);
        prefs().edit()
                .putInt(P_WP_TOUCH_EFFECT, wpTouchEffectStyle)
                .putBoolean(P_WP_TOUCH_RIPPLES, wpTouchRipples)
                .apply();
        notifyChanged();
    }

    public static void setWallpaperAnimSpeedPct(int pct) {
        ensureInit();
        wpAnimSpeedPct = clamp(pct, 25, 200);
        prefs().edit().putInt(P_WP_ANIM_SPEED, wpAnimSpeedPct).apply();
        notifyChanged();
    }

    public static void setWallpaperThemeTintPct(int pct) {
        ensureInit();
        wpThemeTintPct = clamp(pct, 0, 80);
        prefs().edit().putInt(P_WP_THEME_TINT, wpThemeTintPct).apply();
        notifyChanged();
    }

    // Interpolators can run before MessagesController is ready. Never initialize preferences from a frame.
    public static boolean useLumaMotion() { return initialized && lumaMotion; }

    public static boolean isLumaMotionEnabled() { ensureInit(); return lumaMotion; }

    public static void setLumaMotionEnabled(boolean enabled) {
        ensureInit();
        lumaMotion = enabled;
        prefs().edit().putBoolean(P_LUMA_MOTION, enabled).apply();
        notifyChanged();
    }

    public static int getMotionStyle() { ensureInit(); return motionStyle; }

    public static void setMotionStyle(int style) {
        ensureInit();
        motionStyle = MotionCurves.style(style);
        prefs().edit().putInt(P_MOTION_STYLE, motionStyle).apply();
        notifyChanged();
    }

    public static void setUiAnimSpeedPct(int pct) {
        ensureInit();
        uiAnimSpeedPct = clamp(pct, 50, 150);
        prefs().edit().putInt(P_UI_ANIM_SPEED, uiAnimSpeedPct).apply();
        notifyChanged();
    }

    public static void setProfileBtnStyle(int style) {
        ensureInit();
        profileBtnStyle = clamp(style, PROFILE_BTN_NATIVE, PROFILE_BTN_SOFT_PILL);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_PROFILE_BTN_STYLE, profileBtnStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setProfileBtnRadiusDp(int dpVal) {
        ensureInit();
        profileBtnRadiusDp = clamp(dpVal, 8, 28);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_PROFILE_BTN_RADIUS, profileBtnRadiusDp);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setReactionPillStyle(int style) {
        ensureInit();
        reactionPillStyle = clamp(style, REACTION_NATIVE, REACTION_SQUIRCLE);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_REACTION_PILL_STYLE, reactionPillStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setServicePillStyle(int style) {
        ensureInit();
        servicePillStyle = clamp(style, SERVICE_PILL_NATIVE, SERVICE_PILL_SOFT_CAPSULE);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_SERVICE_PILL_STYLE, servicePillStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setAlertBtnStyle(int style) {
        ensureInit();
        alertBtnStyle = clamp(style, ALERT_BTN_NATIVE, ALERT_BTN_OUTLINED);
        SharedPreferences.Editor ed = prefs().edit().putInt(P_ALERT_BTN_STYLE, alertBtnStyle);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setPopupGlassRim(boolean enabled) {
        ensureInit();
        popupGlassRim = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_POPUP_GLASS_RIM, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    public static void setSheetDragHandle(boolean enabled) {
        ensureInit();
        sheetDragHandle = enabled;
        SharedPreferences.Editor ed = prefs().edit().putBoolean(P_SHEET_DRAG_HANDLE, enabled);
        markManualPreset(ed);
        ed.apply();
        notifyChanged();
    }

    // ---- 3 User Quick Save/Load Profile Slots ----

    /** Local labels are kept out of the shareable appearance JSON. */
    public static final class SavedStyle {
        public final String name;
        public final int preset;
        public final int accent;

        // Conflict checks must still compare the original stored name of an older profile.
        private final String storedName, raw;

        private SavedStyle(String name, String raw) throws org.json.JSONException {
            this.name = LocalStyleLabel.clean(name);
            this.storedName = name;
            this.raw = raw;
            JSONObject profile = new JSONObject(raw);
            preset = profile.optInt("preset", PRESET_MANUAL);
            accent = profile.optBoolean("systemAccent", false) ? AuraPalette.accent() : opaqueOrDefault(profile.optInt("accent", 0));
        }
    }

    public static SavedStyle getSavedStyle(int slot) {
        if (slot < 0 || slot >= USER_SLOT_COUNT) return null;
        SharedPreferences storage = prefs();
        String raw = safeString(storage, P_USER_SLOT_PREFIX + slot, null);
        if (raw == null) return null;
        try {
            return new SavedStyle(safeString(storage, P_SLOT_NAME_PREFIX + slot, ""), raw);
        } catch (org.json.JSONException ignored) {
            return null;
        }
    }

    /** A label, accent and preset alone cannot distinguish two custom styles. */
    public static boolean isCurrentSavedStyle(int slot, SavedStyle expected) {
        if (slot < 0 || slot >= USER_SLOT_COUNT) return false;
        if (expected == null) return getSavedStyle(slot) == null;
        SharedPreferences storage = prefs();
        if (storage == null) return false;
        return Objects.equals(expected.raw, safeString(storage, P_USER_SLOT_PREFIX + slot, null))
                && Objects.equals(expected.storedName, safeString(storage, P_SLOT_NAME_PREFIX + slot, ""));
    }

    public static boolean hasSlotSettings(int slot) {
        SharedPreferences storage = prefs();
        return storage != null && ModResetSelection.hasSlot(slot, storage::contains);
    }

    public static boolean hasUserSlot(int slot) {
        return getSavedStyle(slot) != null;
    }

    public static boolean saveUserSlot(int slot) {
        if (slot < 0 || slot >= USER_SLOT_COUNT) return false;
        return saveUserSlot(slot, safeString(prefs(), P_SLOT_NAME_PREFIX + slot, ""));
    }

    public static boolean saveUserSlot(int slot, String name) {
        SharedPreferences storage = prefs();
        if (slot < 0 || slot >= USER_SLOT_COUNT || storage == null) return false;
        String json = exportProfileJson();
        if (json == null || json.length() <= 4) return false;
        storage.edit().putString(P_USER_SLOT_PREFIX + slot, json)
                .putString(P_SLOT_NAME_PREFIX + slot, LocalStyleLabel.clean(name)).apply();
        return true;
    }

    public static void renameUserSlot(int slot, String name) {
        SharedPreferences storage = prefs();
        if (slot < 0 || slot >= USER_SLOT_COUNT || storage == null) return;
        storage.edit().putString(P_SLOT_NAME_PREFIX + slot, LocalStyleLabel.clean(name)).apply();
    }

    public static boolean loadUserSlot(int slot) {
        if (slot < 0 || slot >= USER_SLOT_COUNT) {
            return false;
        }
        String raw = safeString(prefs(), P_USER_SLOT_PREFIX + slot, null);
        if (raw == null || raw.length() <= 4) {
            return false;
        }
        return importProfileJson(raw);
    }

    public static void clearUserSlot(int slot) {
        SharedPreferences storage = prefs();
        if (slot < 0 || slot >= USER_SLOT_COUNT || storage == null) {
            return;
        }
        storage.edit().remove(P_USER_SLOT_PREFIX + slot).remove(P_SLOT_NAME_PREFIX + slot).apply();
    }

    public static void setWallpaperSpringInertia(boolean enabled) {
        ensureInit();
        wpSpringInertia = enabled;
        prefs().edit().putBoolean(P_WP_SPRING_INERTIA, enabled).apply();
        notifyChanged();
    }

    public static void setWallpaperSystemForward(boolean enabled) {
        ensureInit();
        wpSystemForward = enabled;
        prefs().edit().putBoolean(P_WP_SYSTEM_FORWARD, enabled).apply();
        notifyChanged();
    }

    public static void setWallpaperChatParallax(boolean enabled) {
        ensureInit();
        wpChatParallax = enabled;
        prefs().edit().putBoolean(P_WP_CHAT_PARALLAX, enabled).apply();
        notifyChanged();
    }

    // ---- JSON Profile Backup & Restore ----

    public static String exportProfileJson() {
        ensureInit();
        return snapshotProfile().serialize();
    }

    /** Returns a compact, single-line, checksummed LUMA1 style code for sharing. */
    public static String exportStyleCode() {
        return LumaStyleCode.encode(exportProfileJson());
    }

    private static ProfileJsonEnvelope snapshotProfile() {
        ProfileJsonEnvelope j = new ProfileJsonEnvelope();
        j.put("v", ProfileJsonEnvelope.VERSION);
        j.put("mode", interfaceMode);
        j.put("preset", activePreset);
        j.put("accent", accentOverride);
        j.put("systemAccent", systemAccent);
        j.put("tonalCards", tonalCards);
        j.put("motionStyle", motionStyle);
        j.put("cornerScale", cornerScalePct);
        j.put("bounce", pressBounceLevel);
        j.put("sheen", glassSpecularSheen);
        j.put("haptic", hapticLevel);

        j.put("fabShape", fabShape);
        j.put("fabStyle", fabStyle);
        j.put("fabRadius", fabCornerRadiusDp);
        j.put("fabSize", fabSizeDp);
        j.put("fabIconScale", fabIconScalePct);
        j.put("fabAlpha", fabGlassAlphaPct);
        j.put("fabBorder", fabBorderWidthTenths);
        j.put("fabHideStories", fabHideStoriesSub);

        j.put("hdrStyle", headerStyle);
        j.put("hdrBtnStyle", headerButtonStyle);
        j.put("hdrBtnRadius", headerButtonRadiusDp);
        j.put("hdrCenter", headerTitleCenter);
        j.put("hdrHairline", headerHairline);

        j.put("dockStyle", dockStyle);
        j.put("dockRadius", dockCornerRadiusDp);
        j.put("dockOpacity", dockOpacityPct);
        j.put("dockBottom", dockBottomMarginDp);
        j.put("dockHeight", dockHeightDp);
        j.put("dockBorder", dockBorderStrength);
        j.put("dockInd", dockIndicatorStyle);
        j.put("dockLabels", dockLabelMode);
        j.put("dockIconScale", dockIconScalePct);
        j.put("dockBounce", dockTabScaleBounce);

        j.put("rowStyle", chatRowStyle);
        j.put("rowRadius", chatRowRadiusDp);
        j.put("rowMarginH", chatRowMarginHDp);
        j.put("rowGapV", chatRowGapVDp);
        j.put("rowOpacity", chatRowOpacityPct);
        j.put("rowDivider", chatRowDividerMode);
        j.put("avatarShape", chatAvatarShape);
        j.put("avatarRing", chatAvatarRing);
        j.put("ringUnreadOnly", ringUnreadOnly);
        j.put("ringWidth", ringWidthDp);
        j.put("badgeStyle", unreadBadgeStyle);
        j.put("badgeRadius", unreadBadgeRadiusDp);
        j.put("badgeColor", unreadBadgeColor);
        j.put("badgeCompact", compactUnreadBadges);
        j.put("pinnedAccent", pinnedRowAccent);
        j.put("folderRadius", folderCardRadiusDp);
        j.put("folderTilt", folderTiltPct);
        j.put("folderOpacity", folderOpacityPct);

        j.put("bubbleRad", bubbleRadiusDp);
        j.put("bubbleInAlpha", bubbleIncomingAlphaPct);
        j.put("bubbleOutAlpha", bubbleOutgoingAlphaPct);
        j.put("bubbleRim", bubbleGlassRim);
        j.put("bubbleRimStr", bubbleRimStrength);
        j.put("compStyle", composerStyle);
        j.put("compRadius", composerRadiusDp);
        j.put("compOpacity", composerOpacityPct);
        j.put("sendShape", sendButtonShape);
        j.put("sendStyle", sendButtonStyle);
        j.put("compSideBtn", composerSideButtonStyle);

        j.put("wpSwipe", wpSwipeEnabled);
        j.put("wpIntensity", wpSwipeIntensityPct);
        j.put("wpRipples", wpTouchRipples);
        j.put("wpSpring", wpSpringInertia);
        j.put("wpSysFwd", wpSystemForward);
        j.put("wpChatPar", wpChatParallax);
        j.put("wpGyro", wpGyroTilt);
        j.put("wpSyncChats", wpSyncToChats);
        j.put("rowDensity", chatRowDensity);
        j.put("rowShadow", chatRowShadow);
        j.put("swStyle", switchStyle);
        j.put("inlineBtn", inlineButtonStyle);
        j.put("secFab", secondaryFabAction);
        j.put("profStyle", profileBtnStyle);
        j.put("profRad", profileBtnRadiusDp);
        j.put("reactStyle", reactionPillStyle);
        j.put("svcStyle", servicePillStyle);
        j.put("alertStyle", alertBtnStyle);
        j.put("popupRim", popupGlassRim);
        j.put("sheetHandle", sheetDragHandle);
        j.put("lumaMotion", lumaMotion);
        j.put("uiSpeed", uiAnimSpeedPct);
        j.put("wpSpeed", wpAnimSpeedPct);
        j.put("wpTint", wpThemeTintPct);
        j.put("wpTouchFx", wpTouchEffectStyle);
        j.put("searchStyle", searchBarStyle);
        j.put("waveStyle", waveformStyle);
        j.put("pinBarStyle", pinnedBarStyle);
        j.put("bulStyle", bulletinStyle);
        j.put("repBarStyle", replyBarStyle);
        j.put("bubGlow", bubbleShadowGlow);
        j.put("wpInvert", wpParallaxInvert);
        j.put("setIconStyle", settingsIconStyle);
        j.put("onlineDot", onlineDotStyle);
        j.put("prismRim", glassPrismRim);
        return j;
    }

    /** Same UTF-16 length as the Android editor and profile reader. */
    public static final int PROFILE_TEXT_LIMIT = ProfileJsonEnvelope.MAX_CHARS;

    public enum ProfileImportResult {
        APPLIED, INVALID, TOO_LONG, EMPTY, INCOMPLETE, UNSUPPORTED_VERSION, UNSUPPORTED_STYLE, READY
    }

    /** Only validated style identifiers and a count are exposed to the UI, never the pasted text. */
    public static final class ProfilePreview {
        public final ProfileImportResult result;
        public final int mode;
        public final int preset;
        public final int skippedFields;
        private final ProfileJsonEnvelope settings;

        private ProfilePreview(ProfileImportResult result, ProfileJsonEnvelope settings) {
            this.result = result;
            this.settings = settings;
            mode = settings == null ? -1 : settings.optInt("mode", -1);
            preset = settings == null ? -1 : settings.optInt("preset", -1);
            skippedFields = settings == null ? 0 : settings.skippedFields();
        }
    }

    public static boolean importProfileJson(String raw) {
        return importProfileFromText(raw) == ProfileImportResult.APPLIED;
    }

    /** Pure inspection: no preference initialization, notifications, or edits. */
    public static ProfilePreview previewProfileFromText(CharSequence raw) {
        if (ProfileJsonEnvelope.isTooLong(raw)) return new ProfilePreview(ProfileImportResult.TOO_LONG, null);
        if (ProfileJsonEnvelope.isBlank(raw)) return new ProfilePreview(ProfileImportResult.EMPTY, null);

        CharSequence source = raw;
        if (LumaStyleCode.isStyleCode(raw)) {
            String decoded = LumaStyleCode.decode(raw);
            if (decoded == null) return new ProfilePreview(ProfileImportResult.INVALID, null);
            source = decoded;
        }
        // Only the field types in this snapshot are used as the schema.
        ProfileJsonEnvelope j = ProfileJsonEnvelope.read(source, snapshotProfile());
        if (j == null) return new ProfilePreview(ProfileImportResult.INVALID, null);
        if (j.optInt("v", ProfileJsonEnvelope.VERSION) != ProfileJsonEnvelope.VERSION) {
            return new ProfilePreview(ProfileImportResult.UNSUPPORTED_VERSION, null);
        }
        if (!j.has("mode") || !j.has("preset")) {
            return new ProfilePreview(ProfileImportResult.INCOMPLETE, null);
        }
        if (!j.intInRange("mode", MODE_BASIC, MODE_CUSTOM)
                || !j.intInRange("preset", PRESET_LIQUID_GLASS, PRESET_CRYSTAL_HALO)) {
            return new ProfilePreview(ProfileImportResult.UNSUPPORTED_STYLE, null);
        }
        return new ProfilePreview(ProfileImportResult.READY, j);
    }

    public static ProfileImportResult importProfileFromText(CharSequence raw) {
        // Always validate the current text; a previous preview may already be out of date.
        ProfilePreview preview = previewProfileFromText(raw);
        if (preview.result != ProfileImportResult.READY) return preview.result;
        return applyProfile(preview.settings);
    }

    /** One update and one undo step, even if several fields in this section differ. */
    public static boolean applySavedSection(SavedStyle saved, StyleSection section) {
        if (saved == null || section == null || !isCustomMode()) return false;
        ProfilePreview preview = previewProfileFromText(saved.raw);
        if (preview.result != ProfileImportResult.READY) return false;
        ProfileJsonEnvelope current = snapshotProfile();
        if (!section.copyInto(current, preview.settings)) return true;
        current.put("preset", PRESET_MANUAL);
        return applyProfile(current) == ProfileImportResult.APPLIED;
    }

    private static ProfileImportResult applyProfile(ProfileJsonEnvelope j) {
        synchronized (CustomUiConfig.class) {
            ensureInit();
            boolean restoreNative = transitionMode(j.optInt("mode", MODE_BASIC));
        activePreset = j.optInt("preset", PRESET_MANUAL);
        accentOverride = opaqueOrDefault(j.optInt("accent", accentOverride));
        // Full legacy profiles predate these options. Partial assistant edits preserve unrelated values.
        systemAccent = j.optBoolean("systemAccent", !j.has("accent") && !j.has("v") && systemAccent);
        tonalCards = j.optBoolean("tonalCards", !j.has("v") && tonalCards);
        motionStyle = MotionCurves.style(j.optInt("motionStyle", j.has("v") ? MotionCurves.SMOOTH : motionStyle));
        cornerScalePct = clamp(j.optInt("cornerScale", cornerScalePct), 60, 140);
        pressBounceLevel = clamp(j.optInt("bounce", pressBounceLevel), BOUNCE_OFF, BOUNCE_ELASTIC);
        glassSpecularSheen = j.optBoolean("sheen", glassSpecularSheen);
        hapticLevel = clamp(j.optInt("haptic", hapticLevel), 0, 2);

        fabShape = clamp(j.optInt("fabShape", fabShape), SHAPE_CIRCLE, SHAPE_CUT_CORNER);
        fabStyle = clamp(j.optInt("fabStyle", fabStyle), BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
        fabCornerRadiusDp = clamp(j.optInt("fabRadius", fabCornerRadiusDp), 6, 28);
        fabSizeDp = clamp(j.optInt("fabSize", fabSizeDp), 44, 64);
        fabIconScalePct = clamp(j.optInt("fabIconScale", fabIconScalePct), 75, 125);
        fabGlassAlphaPct = clamp(j.optInt("fabAlpha", fabGlassAlphaPct), 35, 100);
        fabBorderWidthTenths = clamp(j.optInt("fabBorder", fabBorderWidthTenths), 0, 25);

        headerStyle = clamp(j.optInt("hdrStyle", headerStyle), HEADER_STYLE_NATIVE, HEADER_STYLE_FROSTED_BAR);
        headerButtonStyle = clamp(j.optInt("hdrBtnStyle", headerButtonStyle), ICON_BTN_BARE, ICON_BTN_SOFT_TINT);
        headerButtonRadiusDp = clamp(j.optInt("hdrBtnRadius", headerButtonRadiusDp), 6, 22);
        headerTitleCenter = j.optBoolean("hdrCenter", headerTitleCenter);
        headerHairline = j.optBoolean("hdrHairline", headerHairline);

        dockStyle = clamp(j.optInt("dockStyle", dockStyle), DOCK_STYLE_GLASS_PILL, DOCK_STYLE_CONTOUR_GLASS);
        dockCornerRadiusDp = clamp(j.optInt("dockRadius", dockCornerRadiusDp), 0, 34);
        dockOpacityPct = clamp(j.optInt("dockOpacity", dockOpacityPct), 30, 100);
        dockBottomMarginDp = clamp(j.optInt("dockBottom", dockBottomMarginDp), 0, 20);
        dockHeightDp = clamp(j.optInt("dockHeight", dockHeightDp), 46, 64);
        dockBorderStrength = clamp(j.optInt("dockBorder", dockBorderStrength), 0, 5);
        dockIndicatorStyle = clamp(j.optInt("dockInd", dockIndicatorStyle), TAB_IND_SOFT_PILL, TAB_IND_NONE);
        dockLabelMode = clamp(j.optInt("dockLabels", dockLabelMode), DOCK_LABELS_ALWAYS, DOCK_LABELS_ICONS_ONLY);
        dockIconScalePct = clamp(j.optInt("dockIconScale", dockIconScalePct), 80, 125);
        dockTabScaleBounce = j.optBoolean("dockBounce", dockTabScaleBounce);

        chatRowStyle = clamp(j.optInt("rowStyle", chatRowStyle), ROW_STYLE_CLASSIC, ROW_STYLE_AIRY_MINIMAL);
        chatRowRadiusDp = clamp(j.optInt("rowRadius", chatRowRadiusDp), 6, 26);
        chatRowMarginHDp = clamp(j.optInt("rowMarginH", chatRowMarginHDp), 0, 16);
        chatRowGapVDp = clamp(j.optInt("rowGapV", chatRowGapVDp), 0, 8);
        chatRowOpacityPct = clamp(j.optInt("rowOpacity", chatRowOpacityPct), 20, 100);
        chatRowDividerMode = clamp(j.optInt("rowDivider", chatRowDividerMode), DIVIDER_DEFAULT, DIVIDER_HIDDEN);
        chatAvatarShape = clamp(j.optInt("avatarShape", chatAvatarShape), AVATAR_FOLLOW_SYSTEM, AVATAR_SOFT_SQUARE);
        chatAvatarRing = j.optBoolean("avatarRing", chatAvatarRing);
        ringUnreadOnly = j.optBoolean("ringUnreadOnly", !j.has("v") && ringUnreadOnly);
        ringWidthDp = clamp(j.optInt("ringWidth", j.has("v") ? 1 : ringWidthDp), 1, 3);
        unreadBadgeStyle = clamp(j.optInt("badgeStyle", unreadBadgeStyle), BADGE_CLASSIC_PILL, BADGE_SOFT_TINT);
        unreadBadgeRadiusDp = clamp(j.optInt("badgeRadius", unreadBadgeRadiusDp), 4, 14);
        unreadBadgeColor = opaqueOrDefault(j.optInt("badgeColor", j.has("v") ? 0 : unreadBadgeColor));
        compactUnreadBadges = j.optBoolean("badgeCompact", !j.has("v") && compactUnreadBadges);
        pinnedRowAccent = j.optBoolean("pinnedAccent", pinnedRowAccent);
        folderCardRadiusDp = clamp(j.optInt("folderRadius", folderCardRadiusDp), 8, 24);
        folderTiltPct = clamp(j.optInt("folderTilt", folderTiltPct), 0, 150);
        folderOpacityPct = clamp(j.optInt("folderOpacity", folderOpacityPct), 30, 100);

        bubbleRadiusDp = clamp(j.optInt("bubbleRad", bubbleRadiusDp), MIN_BUBBLE_RADIUS_DP, MAX_BUBBLE_RADIUS_DP);
        bubbleIncomingAlphaPct = clamp(j.optInt("bubbleInAlpha", bubbleIncomingAlphaPct), 40, 100);
        bubbleOutgoingAlphaPct = clamp(j.optInt("bubbleOutAlpha", bubbleOutgoingAlphaPct), 40, 100);
        bubbleGlassRim = j.optBoolean("bubbleRim", bubbleGlassRim);
        bubbleRimStrength = clamp(j.optInt("bubbleRimStr", bubbleRimStrength), 1, 5);
        composerStyle = clamp(j.optInt("compStyle", composerStyle), COMPOSER_STANDARD, COMPOSER_SOFT_CARD);
        composerRadiusDp = clamp(j.optInt("compRadius", composerRadiusDp), 10, 28);
        composerOpacityPct = clamp(j.optInt("compOpacity", composerOpacityPct), 35, 100);
        sendButtonShape = clamp(j.optInt("sendShape", sendButtonShape), SHAPE_CIRCLE, SHAPE_SOFT_PILL);
        sendButtonStyle = clamp(j.optInt("sendStyle", sendButtonStyle), BTN_STYLE_SOLID, BTN_STYLE_GLOWING);
        composerSideButtonStyle = clamp(j.optInt("compSideBtn", composerSideButtonStyle), ICON_BTN_BARE, ICON_BTN_SOFT_TINT);

        wpSwipeEnabled = j.optBoolean("wpSwipe", wpSwipeEnabled);
        wpSwipeIntensityPct = clamp(j.optInt("wpIntensity", wpSwipeIntensityPct), 0, 200);
        wpSpringInertia = j.optBoolean("wpSpring", wpSpringInertia);
        wpSystemForward = j.optBoolean("wpSysFwd", wpSystemForward);
        wpChatParallax = j.optBoolean("wpChatPar", wpChatParallax);
        wpGyroTilt = j.optBoolean("wpGyro", wpGyroTilt);
        wpSyncToChats = j.optBoolean("wpSyncChats", wpSyncToChats);
        chatRowDensity = clamp(j.optInt("rowDensity", chatRowDensity), DENSITY_COMPACT, DENSITY_SPACIOUS);
        chatRowShadow = j.optBoolean("rowShadow", chatRowShadow);
        switchStyle = clamp(j.optInt("swStyle", switchStyle), SWITCH_CLASSIC, SWITCH_GLOWING);
        inlineButtonStyle = clamp(j.optInt("inlineBtn", inlineButtonStyle), INLINE_BTN_NATIVE, INLINE_BTN_SOFT_CAPSULE);
        secondaryFabAction = clamp(ProfileStyleCompatibility.secondaryAction(
                j, secondaryFabAction, SEC_FAB_HIDDEN, SEC_FAB_STORIES), SEC_FAB_STORIES, SEC_FAB_HIDDEN);
        fabHideStoriesSub = (secondaryFabAction == SEC_FAB_HIDDEN);
        profileBtnStyle = clamp(j.optInt("profStyle", profileBtnStyle), PROFILE_BTN_NATIVE, PROFILE_BTN_SOFT_PILL);
        profileBtnRadiusDp = clamp(j.optInt("profRad", profileBtnRadiusDp), 8, 28);
        reactionPillStyle = clamp(j.optInt("reactStyle", reactionPillStyle), REACTION_NATIVE, REACTION_SQUIRCLE);
        servicePillStyle = clamp(j.optInt("svcStyle", servicePillStyle), SERVICE_PILL_NATIVE, SERVICE_PILL_SOFT_CAPSULE);
        alertBtnStyle = clamp(j.optInt("alertStyle", alertBtnStyle), ALERT_BTN_NATIVE, ALERT_BTN_OUTLINED);
        popupGlassRim = j.optBoolean("popupRim", popupGlassRim);
        sheetDragHandle = j.optBoolean("sheetHandle", sheetDragHandle);
        lumaMotion = j.optBoolean("lumaMotion", lumaMotion);
        uiAnimSpeedPct = clamp(j.optInt("uiSpeed", uiAnimSpeedPct), 50, 150);
        wpAnimSpeedPct = clamp(j.optInt("wpSpeed", wpAnimSpeedPct), 25, 200);
        wpThemeTintPct = clamp(j.optInt("wpTint", wpThemeTintPct), 0, 80);
        ProfileStyleCompatibility.TouchEffect touch = ProfileStyleCompatibility.wallpaperTouch(
                j, wpTouchEffectStyle, wpTouchRipples, WP_TOUCH_OFF, WP_TOUCH_RIPPLES_SPARKS, WP_TOUCH_PRISM_RING);
        wpTouchEffectStyle = touch.style;
        wpTouchRipples = touch.enabled;
        searchBarStyle = clamp(j.optInt("searchStyle", searchBarStyle), SEARCH_BAR_NATIVE, SEARCH_BAR_SOFT_CARD);
        waveformStyle = clamp(j.optInt("waveStyle", waveformStyle), WAVEFORM_NATIVE, WAVEFORM_ACCENT_GLOW);
        pinnedBarStyle = clamp(j.optInt("pinBarStyle", pinnedBarStyle), PINNED_BAR_NATIVE, PINNED_BAR_SOFT_PILL);
        bulletinStyle = clamp(j.optInt("bulStyle", bulletinStyle), BULLETIN_NATIVE, BULLETIN_SOFT_TINT);
        replyBarStyle = clamp(j.optInt("repBarStyle", replyBarStyle), REPLY_BAR_NATIVE, REPLY_BAR_GLASS_FRAME);
        bubbleShadowGlow = j.optBoolean("bubGlow", bubbleShadowGlow);
        wpParallaxInvert = j.optBoolean("wpInvert", wpParallaxInvert);
        settingsIconStyle = clamp(j.optInt("setIconStyle", settingsIconStyle), SETTINGS_ICON_NATIVE, SETTINGS_ICON_SOFT_TINT);
        onlineDotStyle = clamp(j.optInt("onlineDot", onlineDotStyle), ONLINE_DOT_NATIVE, ONLINE_DOT_ACCENT);
        glassPrismRim = j.optBoolean("prismRim", glassPrismRim);

            persistAll();
            syncBubbleRadiusWithTelegram(restoreNative);
        }
        notifyChanged();
        return ProfileImportResult.APPLIED;
    }
}
