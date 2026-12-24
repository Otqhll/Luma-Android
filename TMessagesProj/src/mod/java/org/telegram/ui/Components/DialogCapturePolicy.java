package org.telegram.ui.Components;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FlagSecureReason;
import org.telegram.messenger.SharedConfig;

/** Android dialogs have their own windows. Propagate protection without changing the host. */
public final class DialogCapturePolicy {
    private DialogCapturePolicy() {}

    public static boolean protectedSource(View view) {
        if (view == null) return false;
        View root = view.getRootView();
        // A gift can be inside another dialog, and that dialog may close before the reveal starts.
        return root != null && root.getLayoutParams() instanceof WindowManager.LayoutParams params
                && (params.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
    }

    public static void inherit(Dialog dialog, Context context) {
        inherit(dialog, context, false);
    }

    public static void inherit(Dialog dialog, Context context, boolean protectedSource) {
        if (dialog == null) return;
        Activity activity = AndroidUtilities.findActivity(context);
        Window host = activity == null ? null : activity.getWindow();
        Window target = dialog.getWindow();
        if (target == null) return;
        if (protectedSource || host == null || FlagSecureReason.isSecuredNow(host)
                || (host.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0
                || (SharedConfig.passcodeHash != null && !SharedConfig.passcodeHash.isEmpty() && !SharedConfig.allowScreenCapture)) {
            target.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }
}
