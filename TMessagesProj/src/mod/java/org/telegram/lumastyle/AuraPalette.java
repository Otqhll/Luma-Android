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
    private static final ThreadLocal<float[]> HSL = new ThreadLocal<float[]>() {
        @Override protected float[] initialValue() {
            return new float[3];
        }
    };

    private volatile int light = LILAC;
    private volatile int dark = LIGHT_LILAC;
    private volatile boolean listening;

    private AuraPalette() {}

    public static int surface(int base, int accent, boolean dark, boolean selected) {
        float[] hsl = HSL.get();
        ColorUtils.colorToHSL(accent | 0xff000000, hsl);
        hsl[1] = Math.min(hsl[1], dark ? 0.58f : 0.62f);
        hsl[2] = dark
                ? Math.max(0.56f, Math.min(0.78f, hsl[2]))
                : Math.max(0.38f, Math.min(0.62f, hsl[2]));
        int harmonized = ColorUtils.HSLToColor(hsl);
        float tint = selected ? (dark ? .21f : .155f) : (dark ? .105f : .068f);
        int matchedAlphaAccent = (harmonized & 0x00ffffff) | (base & 0xff000000);
        return ColorUtils.blendARGB(base, matchedAlphaAccent, tint);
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
        if (resources == null || Build.VERSION.SDK_INT < 31) return;
        try {
            light = resources.getColor(android.R.color.system_accent1_600, null);
            dark = resources.getColor(android.R.color.system_accent1_200, null);
        } catch (Resources.NotFoundException ignored) {
            light = LILAC;
            dark = LIGHT_LILAC;
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        Context context = ApplicationLoader.applicationContext;
        if (context != null) refresh(context.getResources());
    }

    @Override public void onLowMemory() {}
}
