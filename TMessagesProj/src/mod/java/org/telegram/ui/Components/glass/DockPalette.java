package org.telegram.ui.Components.glass;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** Color roles for the root navigation only. Photo and glass opacity remain independent. */
public final class DockPalette {
    private boolean ready, dark;
    private int sourcePage, sourceGlass, sourceAccent, sourceSecondary, sourcePrimary, style;
    int fill, icon, text, mutedIcon, mutedText, restoreInk, badgeInk;

    /** Same accent source as the Luma profile and music panels, resolved for this host. */
    public static int accent(Theme.ResourcesProvider provider) {
        return CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, provider));
    }

    /** The reference surface over the neutral page, before any user-selected wallpaper. */
    public static int surface(int page, int glass, boolean dark) {
        int opaquePage = ColorUtils.setAlphaComponent(page, 255);
        int compositedGlass = ColorUtils.compositeColors(glass, opaquePage);
        return ColorUtils.blendARGB(compositedGlass, opaquePage, dark ? .44f : .32f);
    }

    boolean update(Theme.ResourcesProvider provider) {
        boolean dark = provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
        int page = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        int glass = Theme.getColor(Theme.key_glass_targetMainTabs, provider);
        int tint = accent(provider);
        int secondary = Theme.getColor(Theme.key_glass_tabUnselected, provider);
        int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
        int style = CustomUiConfig.getDockIndicatorStyle();
        if (ready && dark == this.dark && page == sourcePage && glass == sourceGlass
                && tint == sourceAccent && secondary == sourceSecondary && primary == sourcePrimary
                && style == this.style) {
            return false;
        }
        ready = true;
        this.dark = dark;
        sourcePage = page;
        sourceGlass = glass;
        sourceAccent = tint;
        sourceSecondary = secondary;
        sourcePrimary = primary;
        this.style = style;

        int base = surface(page, glass, dark);
        fill = CustomUiDrawHelper.ensureContrast(CustomUiDrawHelper.badgeFill(tint), base, 3.0);
        // Match DockSelectionPainter's true composite peak (ACCENT_GLOW stacks fill + radial halo).
        float overlay = switch (style) {
            case CustomUiConfig.TAB_IND_ACCENT_GLOW -> dark ? .39f : .28f;
            case CustomUiConfig.TAB_IND_SOFT_PILL, CustomUiConfig.TAB_IND_OUTLINED_RING -> dark ? .16f : .11f;
            default -> 0f;
        };
        int tinted = ColorUtils.blendARGB(base, fill, overlay);
        icon = CustomUiDrawHelper.ensureContrast(tint, tinted, 3.0);
        text = CustomUiDrawHelper.readableText(tint, tinted);
        // Default theme fallbacks leave unselected tabs pure black/white; soften overly stark inks
        // so inactive items recede behind the active accent while preserving curated muted themes.
        int secSolid = ColorUtils.compositeColors(secondary, base);
        boolean starkSecondary = ColorUtils.calculateContrast(secSolid, base) > 7.5;
        int mutedBaseIcon = starkSecondary ? ColorUtils.blendARGB(base, secSolid, dark ? .56f : .60f) : secSolid;
        int mutedBaseText = starkSecondary ? ColorUtils.blendARGB(base, secSolid, dark ? .64f : .66f) : secSolid;
        mutedIcon = CustomUiDrawHelper.ensureContrast(mutedBaseIcon, base, 3.0);
        mutedText = CustomUiDrawHelper.readableText(mutedBaseText, base);
        restoreInk = CustomUiDrawHelper.ensureContrast(primary, base, 4.5);
        badgeInk = CustomUiDrawHelper.contrastText(fill);
        return true;
    }
}
