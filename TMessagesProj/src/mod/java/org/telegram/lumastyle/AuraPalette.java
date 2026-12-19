package org.telegram.lumastyle;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;

/** Read the Android palette without wallpaper access. Only refresh on configuration changes. */
public final class AuraPalette implements ComponentCallbacks {
    private static final int LILAC = 0xff6750a4;
    private static final int LIGHT_LILAC = 0xffd0bcff;
    private static final AuraPalette INSTANCE = new AuraPalette();

    private volatile int light = LILAC;
    private volatile int dark = LIGHT_LILAC;
    private volatile boolean listening;

    private AuraPalette() {}

    public static int surface(int base, int accent, boolean dark, boolean selected) {
        float tint = selected ? (dark ? .22f : .16f) : (dark ? .10f : .065f);
        return ColorUtils.blendARGB(base, accent, tint);
    }

    public static int accent() {
        if (Build.VERSION.SDK_INT >= 31 && !INSTANCE.listening) INSTANCE.attach();
        return Theme.isCurrentThemeDark() ? INSTANCE.dark : INSTANCE.light;
    }

    private synchronized void attach() {
        Context context = ApplicationLoader.applicationContext;
        if (listening || context == null) return;
        context.registerComponentCallbacks(this);
        refresh(context.getResources());
        listening = true;
    }

    private void refresh(Resources resources) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            light = resources.getColor(android.R.color.system_accent1_600, null);
            dark = resources.getColor(android.R.color.system_accent1_200, null);
        } catch (Resources.NotFoundException ignored) {
            light = LILAC;
            dark = LIGHT_LILAC;
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        refresh(ApplicationLoader.applicationContext.getResources());
    }

    @Override public void onLowMemory() {}
}
