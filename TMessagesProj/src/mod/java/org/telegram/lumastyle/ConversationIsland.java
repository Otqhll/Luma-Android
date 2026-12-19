package org.telegram.lumastyle;

import android.graphics.Color;
import android.os.Build;
import android.text.Layout;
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
        Layout hint = field.getHintLayoutEx();
        if (hint != null) field.setHintText(hint.getText(), false);
    }

    private int accent() {
        return CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_chat_messagePanelSend, theme));
    }

    @Override public int getBackgroundColor() {
        int nativeColor = stock.getBackgroundColor();
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return nativeColor;
        int solid = nativeColor | 0xff000000;
        boolean dark = theme != null ? theme.isDark() : Theme.isCurrentThemeDark();
        // One quiet tonal surface. Keep Telegram's light/dark palette and per-chat accent.
        if (style == CustomUiConfig.COMPOSER_SOFT_CARD) {
            solid = ColorUtils.blendARGB(solid, accent() | 0xff000000, dark ? .075f : .04f);
        }
        if (Color.alpha(nativeColor) == 255) return solid; // blur disabled / opaque theme
        int requested = Math.round(CustomUiConfig.getComposerOpacityPct() * 255f / 100f);
        int alpha = ConversationContrast.readableAlpha(solid,
                Theme.getColor(Theme.key_chat_messagePanelText, theme), requested, 4.5);
        // The small hint should also meet normal-text contrast when the selected theme allows it.
        int hint = Theme.getColor(Theme.key_chat_messagePanelHint, theme);
        alpha = ConversationContrast.readableAlpha(solid, hint, alpha, 3.0);
        alpha = ConversationContrast.readableAlpha(solid, hint, alpha, 4.5);
        return ColorUtils.setAlphaComponent(solid, alpha);
    }

    @Override public int getOutlineColor() {
        return style() == CustomUiConfig.COMPOSER_OUTLINED_GLASS
                ? ColorUtils.setAlphaComponent(accent(), 128) : stock.getOutlineColor();
    }

    @Override public float getOutlineWidth() {
        return style() == CustomUiConfig.COMPOSER_OUTLINED_GLASS
                ? AndroidUtilities.dpf2(1f) : stock.getOutlineWidth();
    }

    @Override public int getStrokeColorTop() {
        int style = style();
        if (style == CustomUiConfig.COMPOSER_STANDARD) return stock.getStrokeColorTop();
        if (style == CustomUiConfig.COMPOSER_CRYSTAL_PILL) {
            int original = stock.getStrokeColorTop();
            return ColorUtils.setAlphaComponent(original, Math.min(42, Color.alpha(original)));
        }
        return 0;
    }

    @Override public int getStrokeColorBottom() {
        return style() == CustomUiConfig.COMPOSER_STANDARD ? stock.getStrokeColorBottom() : 0;
    }

    @Override public int getOutlineShadowColor() { return stock.getOutlineShadowColor(); }
    @Override public int getShadowColor() { return stock.getShadowColor(); }
    @Override public float getShadowRadiusOverride() { return stock.getShadowRadiusOverride(); }
    @Override public float getShadowDyOverride() { return stock.getShadowDyOverride(); }
}
