package org.telegram.ui;

import android.os.Build;
import android.view.KeyEvent;
import android.view.View;

import org.telegram.ui.ActionBar.AlertDialog;

/** Pair hardware confirmation keys on action controls. Never requests initial focus. */
final class ModActionKeys {
    private ModActionKeys() {}

    static void enableButtons(AlertDialog dialog) {
        bind(dialog.getButton(AlertDialog.BUTTON_POSITIVE), dialog);
        bind(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), dialog);
        bind(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), dialog);
    }

    // Only use after wiring the click, not on editors or controls with their own key listener.
    static void bind(View button) {
        bind(button, null);
    }

    static void bindLongPress(View button) {
        bind(button, null, true);
    }

    private static void bind(View button, AlertDialog dialog) {
        if (button != null && !button.isLongClickable()) bind(button, dialog, false);
    }

    private static void bind(View button, AlertDialog dialog, boolean hold) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) button.setFocusable(true);
        button.setOnKeyListener(new View.OnKeyListener() {
            int pressed, device;
            long downTime;

            @Override
            public boolean onKey(View v, int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER
                        && key != KeyEvent.KEYCODE_DPAD_CENTER && key != KeyEvent.KEYCODE_SPACE) return false;
                // Keep Android's long-press timing and click suppression. On older
                // releases, send unsupported confirmation keys down the Enter path.
                boolean remap = hold && Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                        && (key == KeyEvent.KEYCODE_SPACE || key == KeyEvent.KEYCODE_NUMPAD_ENTER);
                boolean ready = !event.isCanceled() && event.hasNoModifiers() && v.isEnabled() && v.isFocused()
                        && v.isAttachedToWindow() && v.isShown()
                        && (dialog == null || dialog.isShowing() && !dialog.isDismissed());
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && !event.isCanceled()) {
                    if (hold && pressed != KeyEvent.KEYCODE_UNKNOWN) {
                        // A second device or key must not inherit the earlier hold timer.
                        v.cancelLongPress();
                        v.setPressed(false);
                    }
                    pressed = ready ? key : KeyEvent.KEYCODE_UNKNOWN;
                    device = event.getDeviceId();
                    downTime = event.getDownTime();
                    if (hold && ready) {
                        if (!remap) return false;
                        v.onKeyDown(KeyEvent.KEYCODE_ENTER, event);
                    } else {
                        v.setPressed(ready);
                    }
                } else if (event.getAction() == KeyEvent.ACTION_UP || event.isCanceled()) {
                    // Retire even a mismatched release. A form edit can also clear the pressed state.
                    boolean click = ready && v.isPressed() && event.getRepeatCount() == 0
                            && key == pressed && device == event.getDeviceId() && downTime == event.getDownTime();
                    pressed = KeyEvent.KEYCODE_UNKNOWN;
                    if (hold && click) {
                        if (!remap) return false;
                        v.onKeyUp(KeyEvent.KEYCODE_ENTER, event);
                    } else {
                        if (hold) v.cancelLongPress();
                        v.setPressed(false);
                        if (click) v.performClick();
                    }
                }
                return true;
            }
        });
    }
}
