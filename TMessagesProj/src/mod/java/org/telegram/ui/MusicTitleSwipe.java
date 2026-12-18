package org.telegram.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;

import org.telegram.messenger.LocaleController;

import java.util.function.Function;
import java.util.function.IntConsumer;

/** Optional one-finger track switch on the title. Ordinary taps belong to the native TextView. */
final class MusicTitleSwipe implements View.OnTouchListener {
    private final Function<View, Object> owner;
    private final IntConsumer skip;
    private Object track;
    private float startX, startY;
    private final MusicDragIntent intent = new MusicDragIntent();
    private int width;
    private boolean rtl;
    private long downTime;

    MusicTitleSwipe(Function<View, Object> owner, IntConsumer skip) {
        this.owner = owner;
        this.skip = skip;
    }

    void interrupt() {
        // An immediately resumed music screen must not accept the end of the old gesture.
        if (track != null) intent.reject();
    }

    private static boolean exploring(View v) {
        AccessibilityManager a = (AccessibilityManager) v.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return a != null && a.isTouchExplorationEnabled();
    }

    @SuppressLint("ClickableViewAccessibility") // Only a drag is consumed. TextView handles taps/performClick.
    @Override public boolean onTouch(View v, MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            track = null;
            if (!v.isClickable() || !e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                    || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER || exploring(v)) return false;
            track = owner.apply(v);
            if (track == null) return false;
            startX = e.getX();
            startY = e.getY();
            downTime = e.getDownTime();
            width = v.getWidth();
            // Telegram opts out of Android RTL mirroring and resolves direction per app language.
            rtl = LocaleController.isRTL;
            int slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
            intent.begin(slop, Math.max(3 * slop, Math.round(36f * v.getResources().getDisplayMetrics().density)));
            return false;
        }
        if (track == null) return false;
        if (action == MotionEvent.ACTION_CANCEL) {
            track = null;
            return false; // Let the title reset its own native press state.
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP
                || e.getPointerCount() != 1 || e.getDownTime() != downTime) {
            intent.reject();
        }
        final float dx = e.getX() - startX, dy = e.getY() - startY;
        if (intent.observe(dx, dy)) {
            MotionEvent cancel = MotionEvent.obtain(e);
            try {
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                v.onTouchEvent(cancel); // Cancel the normal click without re-entering this listener.
            } finally {
                cancel.recycle();
            }
        }
        if (action == MotionEvent.ACTION_UP) {
            Object pressed = track;
            track = null;
            int direction = intent.direction(dx, dy, rtl);
            if (direction != 0
                    && v.isClickable() && v.getWidth() == width && LocaleController.isRTL == rtl
                    && !exploring(v) && pressed == owner.apply(v)) {
                skip.accept(direction);
            }
        }
        return intent.moved();
    }
}
