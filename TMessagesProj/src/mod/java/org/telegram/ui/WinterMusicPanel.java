package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.LinearLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.Components.LumaWinterLights;

/** Uses only the player header's existing top padding; no added child, touch target or layout. */
final class WinterMusicPanel extends LinearLayout {
    private Runnable removeWinterObserver;

    WinterMusicPanel(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (removeWinterObserver == null) {
            removeWinterObserver = LumaWinterLights.observe(this::invalidate);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (removeWinterObserver != null) {
            removeWinterObserver.run();
            removeWinterObserver = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (LumaWinterLights.isEnabled()) {
            float innerWidth = getWidth() - getPaddingLeft() - getPaddingRight();
            float width = Math.min(dpf2(92), innerWidth);
            float height = Math.min(dpf2(6), getPaddingTop() - dpf2(2));
            if (width >= dpf2(32) && height > 0) {
                float left = getPaddingLeft() + (innerWidth - width) / 2f;
                canvas.save();
                try {
                    canvas.translate(left, dpf2(1));
                    LumaWinterLights.draw(canvas, width, height);
                } finally {
                    canvas.restore();
                }
            }
        }
        super.dispatchDraw(canvas);
    }
}
