package org.telegram.ui;

import android.view.View;
import android.widget.FrameLayout;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.LayoutHelper;

/** A static shared backdrop under opaque cards, for standalone Luma settings tools. */
public final class LumaSettingsSurface {
    private LumaSettingsSurface() {}

    public static FrameLayout wrap(BaseFragment owner, View content) {
        final FrameLayout root = new FrameLayout(content.getContext());
        SettingsBackdrop.add(owner, root, false);
        root.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return root;
    }
}
