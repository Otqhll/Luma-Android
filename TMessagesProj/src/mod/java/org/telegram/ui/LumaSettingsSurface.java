package org.telegram.ui;

import android.view.View;
import android.widget.FrameLayout;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.LayoutHelper;

/** A static shared backdrop under opaque cards, for standalone Luma settings tools. */
public final class LumaSettingsSurface {
    private LumaSettingsSurface() {}

    public static FrameLayout wrap(BaseFragment owner, View content) {
        return wrap(owner, content, null);
    }

    /** Only report an active Luma wallpaper; the shared layer always paints an opaque fallback.
     * Live sources use their passive still; this screen never takes over OS wallpaper flags. */
    public static FrameLayout wrap(BaseFragment owner, View content, Utilities.Callback<Boolean> lumaWallpaperListener) {
        final FrameLayout root = new FrameLayout(content.getContext());
        attach(owner, root, lumaWallpaperListener);
        root.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return root;
    }

    /** Insert behind an existing content hierarchy without moving its children or binding to scrolling. */
    public static View attach(BaseFragment owner, FrameLayout host, Utilities.Callback<Boolean> lumaWallpaperListener) {
        final SettingsBackdrop layer = SettingsBackdrop.add(owner, host, false);
        if (lumaWallpaperListener != null) layer.setLumaWallpaperListener(lumaWallpaperListener);
        return layer;
    }

    /** Reveal the passive backdrop between section cards only while the backdrop view itself is visible. */
    public static void bindPassiveList(View backdrop, org.telegram.ui.Components.RecyclerListView list) {
        if (backdrop instanceof SettingsBackdrop layer) layer.bindPassiveSections(list);
    }
}
