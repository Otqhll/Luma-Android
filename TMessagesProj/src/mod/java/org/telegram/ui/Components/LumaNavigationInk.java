package org.telegram.ui.Components;

import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.NotificationCenter;

/** Selected navigation labels only. Never used for badges, branded icons, messages or status. */
final class LumaNavigationInk {
    final int text, highlight;

    private LumaNavigationInk(int text, int highlight) {
        this.text = text;
        this.highlight = highlight;
    }

    /** Register only while this opted-in strip is attached, including when first enabled mid-screen. */
    static void listen(View owner, Runnable onStyleChange, Runnable onAttach) {
        if (owner == null) return;
        final NotificationCenter nc = NotificationCenter.getGlobalInstance();
        final NotificationCenter.NotificationCenterDelegate observer = (id, account, args) -> {
            if (onStyleChange != null) onStyleChange.run();
        };
        owner.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                nc.addObserver(observer, NotificationCenter.customUiStyleChangedFork);
                if (onAttach != null) onAttach.run();
            }

            @Override public void onViewDetachedFromWindow(View v) {
                nc.removeObserver(observer, NotificationCenter.customUiStyleChangedFork);
            }
        });
        if (owner.isAttachedToWindow()) nc.addObserver(observer, NotificationCenter.customUiStyleChangedFork);
    }

    private static final int[] DARK_CHIP_ALPHAS = {38, 28, 18, 10};
    private static final int[] LIGHT_CHIP_ALPHAS = {28, 20, 12, 8};

    /** Null leaves every native color, indicator and paint order exactly as the host requested. */
    static LumaNavigationInk resolve(int accent, int surface) {
        if (accent == 0) return null;
        final int solid = ColorUtils.setAlphaComponent(surface, 255);
        final double solidLum = ColorUtils.calculateLuminance(solid);
        final int base = CustomUiDrawHelper.readableText(accent, solid);
        final int[] alphas = solidLum < 0.4 ? DARK_CHIP_ALPHAS : LIGHT_CHIP_ALPHAS;
        // Keep the label crisp on both the plain surface and the moving selection chip.
        // Dial back chip alpha before resorting to a neutral scrim so accent harmony survives mid-tones.
        for (int opacity : alphas) {
            final int overlay = ColorUtils.setAlphaComponent(base, opacity);
            final int plate = ColorUtils.compositeColors(overlay, solid);
            final int ink = CustomUiDrawHelper.readableText(base, plate);
            if (ColorUtils.calculateContrast(ink, solid) >= 4.5 && ColorUtils.calculateContrast(ink, plate) >= 4.5) {
                return new LumaNavigationInk(ink, overlay);
            }
        }
        final boolean lightInk = ColorUtils.calculateLuminance(base) > solidLum;
        final int fallbackOverlay = lightInk ? 0x20000000 : 0x20ffffff;
        final int fallbackPlate = ColorUtils.compositeColors(fallbackOverlay, solid);
        return new LumaNavigationInk(CustomUiDrawHelper.readableText(base, fallbackPlate), fallbackOverlay);
    }
}
