package org.telegram.ui.Components;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import org.telegram.ui.ActionBar.BottomSheet;

/** Exposes a native dismiss action without replacing the scroll view's accessibility delegate. */
final class ModSheetAccessibility {
    private ModSheetAccessibility() {}

    static void bindTitle(TextView title, BottomSheet sheet) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        title.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (!host.isShown() || !sheet.isShowing() || sheet.isDismissed()) return;
                info.setDismissable(true);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS);
            }

            @Override
            public boolean performAccessibilityAction(View host, int action, Bundle args) {
                if (action != AccessibilityNodeInfo.ACTION_DISMISS) {
                    return super.performAccessibilityAction(host, action, args);
                }
                if (!host.isShown() || !sheet.isShowing() || sheet.isDismissed()) return false;
                sheet.dismiss();
                return true;
            }
        });
    }
}
