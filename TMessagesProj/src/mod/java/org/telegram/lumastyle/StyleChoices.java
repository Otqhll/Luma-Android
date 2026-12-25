package org.telegram.lumastyle;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

/** The editor and the local change review use the same localized labels in stored-value order. */
public enum StyleChoices {
    MOTION(R.string.LumaMotionSmooth, R.string.LumaMotionQuick,
            R.string.LumaMotionSpring),
    BOUNCE(R.string.ControlCenterOff, R.string.CustomStudioBounceSubtle,
            R.string.CustomStudioBounceSnappy, R.string.CustomStudioBounceElastic),
    HAPTICS(R.string.ControlCenterOff, R.string.CustomStudioHapticSoft,
            R.string.CustomStudioHapticCrisp),
    TOUCH_EFFECT(R.string.ControlCenterOff, R.string.CustomStudioWpFxRipples,
            R.string.CustomStudioWpFxMagnetic, R.string.CustomStudioWpFxStardust,
            R.string.CustomStudioWpFxPrism),
    BUTTON_SHAPE(R.string.CustomStudioShapeCircle, R.string.CustomStudioShapeSquircle,
            R.string.CustomStudioShapeRounded, R.string.CustomStudioShapePill,
            R.string.CustomStudioShapeCut),
    BUTTON_STYLE(R.string.CustomStudioBtnSolid, R.string.CustomStudioBtnGlass,
            R.string.CustomStudioBtnGradient, R.string.CustomStudioBtnOutlined,
            R.string.CustomStudioBtnGlowing),
    SECOND_BUTTON(R.string.CustomStudioSecFabStories, R.string.CustomStudioSecFabControl,
            R.string.CustomStudioSecFabStudio, R.string.CustomStudioSecFabSaved,
            R.string.CustomStudioSecFabHidden),
    ICON_BUTTON(R.string.CustomStudioIconBare, R.string.CustomStudioIconCircleGlass,
            R.string.CustomStudioIconSquircleGlass, R.string.CustomStudioIconOutlined,
            R.string.CustomStudioIconSoftTint),
    SEND_SHAPE(R.string.CustomStudioShapeCircle, R.string.CustomStudioShapeSquircle,
            R.string.CustomStudioShapeRounded, R.string.CustomStudioShapePill),
    SWITCH(R.string.CustomStudioRowClassic, R.string.CustomStudioSwitchModern,
            R.string.CustomStudioSwitchSlim, R.string.CustomStudioBtnGlowing),
    ACTION(R.string.CustomStudioHeaderNative, R.string.CustomStudioInlineGlass,
            R.string.CustomStudioBtnOutlined, R.string.CustomStudioShapePill),
    DIALOG_BUTTON(R.string.CustomStudioHeaderNative, R.string.CustomStudioAlertFilled,
            R.string.CustomStudioIconSoftTint, R.string.CustomStudioBtnOutlined),
    SETTINGS_ICON(R.string.CustomStudioHeaderNative, R.string.CustomStudioShapeSquircle,
            R.string.CustomStudioShapeCircle, R.string.CustomStudioIconSoftTint),
    HEADER(R.string.CustomStudioHeaderNative, R.string.CustomStudioHeaderCanopy,
            R.string.CustomStudioHeaderIsland, R.string.CustomStudioHeaderFrosted),
    SEARCH(R.string.CustomStudioHeaderNative, R.string.CustomStudioSearchGlass,
            R.string.CustomStudioBtnOutlined, R.string.CustomStudioCompSoftCard),
    DOCK(R.string.CustomStudioDockGlassPill, R.string.CustomStudioDockCrystal,
            R.string.CustomStudioDockEdgeToEdge, R.string.CustomStudioDockMinimal,
            R.string.CustomStudioDockContour),
    INDICATOR(R.string.CustomStudioIndSoftPill, R.string.CustomStudioIndAccentGlow,
            R.string.CustomStudioIndUnderline, R.string.CustomStudioIndGlowDot,
            R.string.CustomStudioIndOutlined, R.string.ControlCenterOff),
    TAB_LABEL(R.string.CustomStudioLabelsAlways, R.string.CustomStudioLabelsActive,
            R.string.CustomStudioLabelsIconsOnly),
    ROW(R.string.CustomStudioRowClassic, R.string.CustomStudioRowFloatingGlass,
            R.string.CustomStudioRowOutlined, R.string.CustomStudioRowSoftCards,
            R.string.CustomStudioRowAiry),
    DIVIDER(R.string.MainBgDefault, R.string.CustomStudioDivInset,
            R.string.CustomStudioDivHidden),
    DENSITY(R.string.CustomStudioDensityCompact, R.string.CustomStudioDensityStandard,
            R.string.CustomStudioDensitySpacious),
    AVATAR(R.string.MainBgDefault, R.string.CustomStudioShapeCircle,
            R.string.CustomStudioShapeSquircle, R.string.CustomStudioShapeRounded,
            R.string.CustomStudioShapeSoftSquare),
    BADGE(R.string.CustomStudioBadgePill, R.string.CustomStudioShapeSquircle,
            R.string.CustomStudioBtnOutlined, R.string.CustomStudioBadgeGlassGlow,
            R.string.CustomStudioIconSoftTint),
    ONLINE(R.string.MainBgDefault, R.string.CustomStudioOnlineGlow,
            R.string.CustomStudioOnlineAccent),
    COMPOSER(R.string.CustomStudioCompStandard, R.string.CustomStudioCompCrystal,
            R.string.CustomStudioCompOutlined, R.string.CustomStudioCompSoftCard),
    REACTION(R.string.CustomStudioHeaderNative, R.string.CustomStudioInlineGlass,
            R.string.CustomStudioBtnOutlined, R.string.CustomStudioShapeSquircle),
    WAVEFORM(R.string.CustomStudioHeaderNative, R.string.CustomStudioWaveBold,
            R.string.CustomStudioWaveSlim, R.string.CustomStudioWaveAccent),
    REPLY(R.string.CustomStudioHeaderNative, R.string.CustomStudioReplyBold,
            R.string.CustomStudioReplyGlow, R.string.CustomStudioReplyGlass);

    private final int[] resources;

    StyleChoices(int... resources) {
        this.resources = resources;
    }

    public String label(int index) {
        return index >= 0 && index < resources.length
                ? LocaleController.getString(resources[index]) : Integer.toString(index);
    }

    public String[] labels() {
        String[] labels = new String[resources.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(i);
        return labels;
    }
}
