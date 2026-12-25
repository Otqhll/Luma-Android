package org.telegram.lumastyle;

import android.graphics.Color;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.chat.ChatInputViewsContainer;

/** Skin just the live conversation input island, not its keyboard, voice controls or hit targets. */
public final class ConversationIsland implements BlurredBackgroundColorProvider {
    private final BlurredBackgroundColorProvider stock;
    private final Theme.ResourcesProvider theme;

    public ConversationIsland(BlurredBackgroundColorProvider stock, Theme.ResourcesProvider theme) {
        this.stock = stock;
        this.theme = theme;
    }

    private static int style() {
        return CustomUiConfig.isCustomMode() ? CustomUiConfig.getComposerStyle()
                : CustomUiConfig.COMPOSER_STANDARD;
    }

    public static float radiusPx() {
        return style() == CustomUiConfig.COMPOSER_STANDARD
                ? AndroidUtilities.dp(ChatInputViewsContainer.INPUT_BUBBLE_RADIUS)
                : CustomUiConfig.scaleRadiusPx(CustomUiConfig.getComposerRadiusDp());
    }

    public static void refresh(ChatInputViewsContainer container) {
        if (container == null || container.blurredBackgroundDrawable == null) return;
        container.blurredBackgroundDrawable.setRadius(radiusPx());
        container.blurredBackgroundDrawable.updateColors();
        container.invalidate();
    }

    public static int draftTextSizeDp() {
        // Preserve the familiar stock size until the user actually chooses a Telegram text size.
        return style() != CustomUiConfig.COMPOSER_STANDARD && !SharedConfig.fontSizeIsDefault
                ? Math.max(12, Math.min(30, SharedConfig.fontSize)) : 18;
    }

    public static void applyTypography(EditTextBoldCursor field, boolean inConversation) {
        if (field == null) return;
        boolean custom = inConversation && style() != CustomUiConfig.COMPOSER_STANDARD;
        // Don't change gravity/layout direction or recreate the Editable: bidirectional input,
        // selection, composing spans, dictation and action-button placement remain Telegram's.
        field.setSupportRtlHint(custom);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && field.isFallbackLineSpacing() != custom) {
            field.setFallbackLineSpacing(custom);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                && field.isLocalePreferredLineHeightForMinimumUsed() != custom) {
            field.setLocalePreferredLineHeightForMinimumUsed(custom);
        }
        int nominal = inConversation ? draftTextSizeDp() : 18;
        DisplayMetrics metrics = field.getResources().getDisplayMetrics();
        // An explicit Telegram size wins; otherwise honor Android's (possibly nonlinear) font scale.
        int unit = custom && SharedConfig.fontSizeIsDefault
                ? TypedValue.COMPLEX_UNIT_SP : TypedValue.COMPLEX_UNIT_DIP;
        float px = TypedValue.applyDimension(unit, nominal, metrics);
        if (Math.abs(field.getTextSize() - px) <= .01f || metrics.density <= 0f) return;
        // EditTextBoldCursor sizes animated hints with dp(size), regardless of the passed unit.
        // Pass a dp value so a high-density screen doesn't scale the hint a second time.
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, px / metrics.density);
        field.refreshHintMetrics();
    }

    private boolean isDark() {
        return theme != null ? theme.isDark() : Theme.isCurrentThemeDark();
    }

    private int accent() {
        return CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_chat_messagePanelSend, theme)) | 0xff000000;
    }

    @Override public int getBackgroundColor() {
        int nativeColor = stock.getBackgroundColor();
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return nativeColor;
        int solid = nativeColor | 0xff000000;
        boolean dark = isDark();
        // Keep Telegram's light/dark palette and per-chat accent with subtle tonal card depth.
        if (style == CustomUiConfig.COMPOSER_SOFT_CARD) {
            solid = ColorUtils.blendARGB(solid, accent(), dark ? .085f : .048f);
        } else if (style == CustomUiConfig.COMPOSER_OUTLINED_GLASS) {
            solid = ColorUtils.blendARGB(solid, accent(), dark ? .045f : .022f);
        } else if (style == CustomUiConfig.COMPOSER_CRYSTAL_PILL && dark) {
            solid = ColorUtils.blendARGB(solid, Color.WHITE, .03f);
        }
        if (Color.alpha(nativeColor) == 255) return solid; // blur disabled / opaque theme
        int requested = Math.round(CustomUiConfig.getComposerOpacityPct() * 255f / 100f);
        int alpha = ConversationContrast.readableAlpha(solid,
                Theme.getColor(Theme.key_chat_messagePanelText, theme), requested, 4.5);
        // Raise to 3.0 first so hints that cannot reach 4.5 on this theme still keep 3.0 contrast.
        int hint = Theme.getColor(Theme.key_chat_messagePanelHint, theme);
        alpha = ConversationContrast.readableAlpha(solid, hint, alpha, 3.0);
        alpha = ConversationContrast.readableAlpha(solid, hint, alpha, 4.5);
        return ColorUtils.setAlphaComponent(solid, alpha);
    }

    @Override public int getOutlineColor() {
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return stock.getOutlineColor();
        boolean dark = isDark();
        if (style == CustomUiConfig.COMPOSER_OUTLINED_GLASS) {
            return ColorUtils.setAlphaComponent(accent(), dark ? 116 : 92);
        }
        int original = stock.getOutlineColor();
        if (original != 0) return original;
        if (style == CustomUiConfig.COMPOSER_CRYSTAL_PILL) {
            return dark ? 0x26ffffff : 0x1a000000;
        }
        return dark ? 0x1effffff : 0x14000000;
    }

    @Override public float getOutlineWidth() {
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return stock.getOutlineWidth();
        if (style == CustomUiConfig.COMPOSER_OUTLINED_GLASS) {
            return AndroidUtilities.dpf2(isDark() ? 0.9f : 1.0f);
        }
        return stock.getOutlineColor() != 0 ? stock.getOutlineWidth() : AndroidUtilities.dpf2(0.55f);
    }

    @Override public int getStrokeColorTop() {
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return stock.getStrokeColorTop();
        boolean dark = isDark();
        if (style == CustomUiConfig.COMPOSER_CRYSTAL_PILL) {
            return dark ? 0x44ffffff : 0xc8ffffff;
        }
        if (style == CustomUiConfig.COMPOSER_OUTLINED_GLASS) {
            int bevel = ColorUtils.blendARGB(Color.WHITE, accent(), dark ? 0.22f : 0.14f);
            return ColorUtils.setAlphaComponent(bevel, dark ? 68 : 172);
        }
        return dark ? 0x2effffff : 0x99ffffff;
    }

    @Override public int getStrokeColorBottom() {
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return stock.getStrokeColorBottom();
        boolean dark = isDark();
        if (style == CustomUiConfig.COMPOSER_CRYSTAL_PILL) {
            return dark ? 0x1affffff : 0x1c000000;
        }
        if (style == CustomUiConfig.COMPOSER_OUTLINED_GLASS) {
            return ColorUtils.setAlphaComponent(accent(), dark ? 44 : 28);
        }
        return dark ? 0x24000000 : 0x12000000;
    }

    @Override public int getOutlineShadowColor() { return stock.getOutlineShadowColor(); }
    @Override public int getShadowColor() {
        int original = stock.getShadowColor();
        if (original != 0 || style() == CustomUiConfig.COMPOSER_STANDARD) return original;
        return isDark() ? 0x24000000 : 0;
    }
    @Override public float getShadowRadiusOverride() { return stock.getShadowRadiusOverride(); }
    @Override public float getShadowDyOverride() { return stock.getShadowDyOverride(); }
}
