package org.telegram.lumastyle;

import static org.telegram.messenger.forkgram.CustomUiConfig.*;

import com.google.gson.JsonObject;

/** Material-inspired tonal surfaces. Preserve wallpaper, shortcuts, haptics and motion preferences. */
public final class AuraStyle {
    private AuraStyle() {}

    public static String profile() {
        JsonObject j = new JsonObject();
        j.addProperty("mode", MODE_CUSTOM);
        j.addProperty("preset", PRESET_AURA);
        j.addProperty("systemAccent", true);
        j.addProperty("tonalCards", true);
        j.addProperty("cornerScale", 100);
        j.addProperty("bounce", BOUNCE_SUBTLE);
        j.addProperty("sheen", false);
        j.addProperty("prismRim", false);

        j.addProperty("fabShape", SHAPE_ROUNDED_SQUARE);
        j.addProperty("fabStyle", BTN_STYLE_SOLID);
        j.addProperty("fabRadius", 16);
        j.addProperty("fabSize", 56);
        j.addProperty("fabIconScale", 100);
        j.addProperty("fabAlpha", 100);
        j.addProperty("fabBorder", 0);
        j.addProperty("hdrStyle", HEADER_STYLE_NATIVE);
        j.addProperty("hdrBtnStyle", ICON_BTN_SOFT_TINT);
        j.addProperty("hdrBtnRadius", 20);
        j.addProperty("hdrCenter", false);
        j.addProperty("hdrHairline", false);

        j.addProperty("dockStyle", DOCK_STYLE_EDGE_TO_EDGE);
        j.addProperty("dockRadius", 0);
        j.addProperty("dockOpacity", 100);
        j.addProperty("dockBottom", 0);
        j.addProperty("dockHeight", 64);
        j.addProperty("dockBorder", 0);
        j.addProperty("dockInd", TAB_IND_SOFT_PILL);
        j.addProperty("dockLabels", DOCK_LABELS_ALWAYS);
        j.addProperty("dockIconScale", 100);
        j.addProperty("dockBounce", true);

        j.addProperty("rowStyle", ROW_STYLE_SOFT_CARDS);
        j.addProperty("rowDensity", DENSITY_SPACIOUS);
        j.addProperty("rowRadius", 22);
        j.addProperty("rowMarginH", 12);
        j.addProperty("rowGapV", 3);
        j.addProperty("rowOpacity", 100);
        j.addProperty("rowDivider", DIVIDER_HIDDEN);
        j.addProperty("rowShadow", false);
        j.addProperty("avatarShape", AVATAR_CIRCLE);
        j.addProperty("avatarRing", false);
        j.addProperty("badgeStyle", BADGE_SOFT_TINT);
        j.addProperty("badgeRadius", 12);
        j.addProperty("pinnedAccent", true);
        j.addProperty("folderRadius", 22);
        j.addProperty("folderTilt", 0);
        j.addProperty("folderOpacity", 100);

        j.addProperty("bubbleRad", 22);
        j.addProperty("bubbleInAlpha", 100);
        j.addProperty("bubbleOutAlpha", 100);
        j.addProperty("bubbleRim", false);
        j.addProperty("bubbleRimStr", 2);
        j.addProperty("bubGlow", false);
        j.addProperty("compStyle", COMPOSER_SOFT_CARD);
        j.addProperty("compRadius", 26);
        j.addProperty("compOpacity", 100);
        j.addProperty("sendShape", SHAPE_CIRCLE);
        j.addProperty("sendStyle", BTN_STYLE_SOLID);
        j.addProperty("compSideBtn", ICON_BTN_BARE);
        j.addProperty("inlineBtn", INLINE_BTN_SOFT_CAPSULE);
        j.addProperty("reactStyle", REACTION_NATIVE);
        j.addProperty("svcStyle", SERVICE_PILL_SOFT_CAPSULE);
        j.addProperty("repBarStyle", REPLY_BAR_BOLD_CAPSULE);
        j.addProperty("pinBarStyle", PINNED_BAR_SOFT_PILL);
        j.addProperty("waveStyle", WAVEFORM_PILL_BOLD);

        j.addProperty("swStyle", SWITCH_MODERN_PILL);
        j.addProperty("profStyle", PROFILE_BTN_SOFT_PILL);
        j.addProperty("profRad", 24);
        j.addProperty("alertStyle", ALERT_BTN_FILLED_PILL);
        j.addProperty("popupRim", false);
        j.addProperty("sheetHandle", true);
        j.addProperty("searchStyle", SEARCH_BAR_SOFT_CARD);
        j.addProperty("bulStyle", BULLETIN_SOFT_TINT);
        j.addProperty("setIconStyle", SETTINGS_ICON_SOFT_TINT);
        j.addProperty("onlineDot", ONLINE_DOT_ACCENT);
        return j.toString();
    }
}
