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

    /** Null leaves every native color, indicator and paint order exactly as the host requested. */
    static LumaNavigationInk resolve(int accent, int surface) {
        if (accent == 0) return null;
        final int solid = ColorUtils.setAlphaComponent(surface, 255);
        final int base = CustomUiDrawHelper.readableText(accent, solid);
        // Keep the label legible on both the plain surface and the moving selection chip.
        // On a mid-tone theme reduce the chip tint first, rather than flattening every tab.
        for (int opacity = 32; opacity >= 4; opacity /= 2) {
            final int overlay = ColorUtils.setAlphaComponent(base, opacity);
            final int plate = ColorUtils.compositeColors(overlay, solid);
            final int ink = CustomUiDrawHelper.readableText(base, plate);
            if (ColorUtils.calculateContrast(ink, solid) >= 4.5) {
                return new LumaNavigationInk(ink, overlay);
            }
        }
        final boolean lightInk = ColorUtils.calculateLuminance(base) > ColorUtils.calculateLuminance(solid);
        return new LumaNavigationInk(base, lightInk ? 0x20000000 : 0x20ffffff);
    }
}
