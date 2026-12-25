package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import org.telegram.lumamotion.PressMotion;

/** Logical leading/trailing order for metadata rows, even with Telegram's supportsRtl=false. */
class MusicMetaRow extends LinearLayout {
    private final boolean rtl;

    MusicMetaRow(Context context, boolean rtl) {
        super(context);
        this.rtl = rtl;
        // Child positions and margins below already implement the logical order.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBaselineAligned(false);
    }

    @Override public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        if (isClickable() && isEnabled()) {
            PressMotion.update(this, pressed);
        }
    }

    void setLogicalPadding(int start, int top, int end, int bottom) {
        setPadding(rtl ? end : start, top, rtl ? start : end, bottom);
    }

    void addPart(View child, LayoutParams params) {
        if (rtl) {
            int start = params.leftMargin;
            params.leftMargin = params.rightMargin;
            params.rightMargin = start;
            addView(child, 0, params);
        } else {
            addView(child, params);
        }
    }
}
