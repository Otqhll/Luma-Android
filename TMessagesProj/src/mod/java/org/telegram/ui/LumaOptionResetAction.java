package org.telegram.ui;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.Components.AppearanceRow;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** A secondary action for one actual saved Luma switch. Normal taps, Enter, and Space remain native. */
final class LumaOptionResetAction {
    private final CustomFeaturesActivity host;
    private final AppearanceRow row;
    private final PersonalOption option;
    private long touchDown = -1L, keyDown = -1L;
    private int keyDevice;

    LumaOptionResetAction(CustomFeaturesActivity host, AppearanceRow row, PersonalOption option) {
        this.host = host;
        this.row = row;
        this.option = option;
        row.setOnLongClickListener(v -> {
            boolean opened = open();
            if (!opened) row.setPressed(false);
            return opened;
        });
        row.setOnTouchListener(this::touch);
        row.setOnKeyListener(this::key);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View source, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(source, info); // Keep the native Switch role and checked value.
                boolean available = active() && saved();
                info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
                info.setLongClickable(available);
                if (available) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfo.ACTION_LONG_CLICK, LocaleController.getString(R.string.LumaResetOneShortcut)));
            }

            @Override public boolean performAccessibilityAction(View source, int action, Bundle args) {
                if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK) return open();
                return super.performAccessibilityAction(source, action, args);
            }
        });
        refresh();
    }

    private boolean saved() { return option.savedOverride() != null; }

    void refresh() { row.setLongClickable(saved()); }

    private boolean active() {
        return row.isShown() && row.isAttachedToWindow() && host.isLastFragment()
                && ModDialogChoices.isCurrentOwner(host, host.getParentActivity(), host.getCurrentAccount()) && (host.getVisibleDialog() == null || !host.getVisibleDialog().isShowing());
    }

    private boolean open() {
        boolean opened = active() && saved() && ModPersonalOptionReset.showFor(host, option);
        if (opened) CustomUiDrawHelper.performHaptic(row, true);
        return opened;
    }

    private boolean touch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Another window may have changed this option since this menu was prepared.
                refresh();
                touchDown = event.getDownTime();
                break;
            case MotionEvent.ACTION_CANCEL:
                touchDown = -1L;
                break;
            case MotionEvent.ACTION_UP:
                // Long holds never fall through to a regular toggle, including when a saved choice
                // disappears during the gesture or another window prevents the dialog from opening.
                boolean held = touchDown == event.getDownTime()
                        && event.getEventTime() - touchDown >= ViewConfiguration.getLongPressTimeout();
                touchDown = -1L;
                if (held) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    try { row.onTouchEvent(cancel); } finally { cancel.recycle(); }
                    return true;
                }
                break;
        }
        return false;
    }

    private boolean key(View view, int code, KeyEvent event) {
        if (code != KeyEvent.KEYCODE_F10 || (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) != 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                keyDown = -1L;
                if (!event.hasModifiers(KeyEvent.META_SHIFT_ON) || !active() || !saved()) return false;
                keyDown = event.getDownTime();
                keyDevice = event.getDeviceId();
            }
            return keyDown == event.getDownTime() && keyDevice == event.getDeviceId();
        }
        if (event.getAction() != KeyEvent.ACTION_UP || event.getDownTime() != keyDown || keyDevice != event.getDeviceId()) return false;
        keyDown = -1L;
        if (!event.isCanceled() && event.hasModifiers(KeyEvent.META_SHIFT_ON) && row.hasFocus()) open();
        return true;
    }
}
