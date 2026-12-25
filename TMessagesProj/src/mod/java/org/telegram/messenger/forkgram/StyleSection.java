package org.telegram.messenger.forkgram;

/** Parts that can be borrowed from a saved style. Never transfer actions, media or account settings. */
public enum StyleSection {
    COLORS("accent", "systemAccent", "tonalCards"),
    MOTION("lumaMotion", "motionStyle", "uiSpeed", "bounce"),
    BUTTONS("fabShape", "fabStyle", "fabRadius", "fabSize", "fabIconScale", "fabAlpha", "fabBorder",
            "hdrBtnStyle", "hdrBtnRadius", "swStyle", "inlineBtn", "profStyle", "profRad", "alertStyle"),
    HEADER("hdrStyle", "hdrCenter", "hdrHairline", "searchStyle"),
    DOCK("dockStyle", "dockRadius", "dockOpacity", "dockBottom", "dockHeight", "dockBorder",
            "dockInd", "dockLabels", "dockIconScale", "dockBounce"),
    ROWS("rowStyle", "rowRadius", "rowMarginH", "rowGapV", "rowOpacity", "rowDivider", "rowDensity",
            "rowShadow", "pinnedAccent", "folderRadius", "folderTilt", "folderOpacity"),
    AVATARS("avatarShape", "avatarRing", "ringUnreadOnly", "ringWidth", "onlineDot", "badgeStyle",
            "badgeRadius", "badgeColor", "badgeCompact"),
    MESSAGES("bubbleRad", "bubbleInAlpha", "bubbleOutAlpha", "bubbleRim", "bubbleRimStr", "bubGlow",
            "reactStyle", "svcStyle", "waveStyle", "repBarStyle", "pinBarStyle"),
    COMPOSER("compStyle", "compRadius", "compOpacity", "sendShape", "sendStyle", "compSideBtn");

    private final String[] keys;

    StyleSection(String... keys) {
        this.keys = keys;
    }

    boolean copyInto(ProfileJsonEnvelope target, ProfileJsonEnvelope source) {
        boolean changed = false;
        for (String key : keys) {
            changed |= target.copySetting(source, key);
        }
        // Older profiles store only the fixed accent.
        if (this == COLORS && source.has("accent") && !source.has("systemAccent")
                && target.optBoolean("systemAccent", false)) {
            target.put("systemAccent", false);
            changed = true;
        }
        return changed;
    }
}
