package org.telegram.ui;

/**
 * Protect ordinary home-list ink against the least favourable artwork colour
 * underneath two theme-surface tints. Does not read or retain wallpaper pixels.
 */
final class LumaHomeContrast {
    private static final double TARGET = 4.5;
    private static final int CACHE_SIZE = 8;
    private final int[] keys = new int[CACHE_SIZE];
    private final int[] values = new int[CACHE_SIZE];
    private boolean valid;
    private int surface, scrim, lane, size, next, worstBackground;
    private boolean dark;

    static int laneAlpha(float fraction) {
        return Math.round(32f + 84f * Math.min(1f, Math.max(0f, fraction)));
    }

    int ink(int color, int surface, int scrim, int lane, boolean dark) {
        if (!valid || this.surface != surface || this.scrim != scrim || this.lane != lane || this.dark != dark) {
            this.surface = surface;
            this.scrim = scrim;
            this.lane = lane;
            this.dark = dark;
            worstBackground = mix(mix(dark ? 0xFFFFFFFF : 0xFF000000, surface, scrim), surface, lane);
            valid = true;
            size = next = 0;
        }
        for (int i = 0; i < size; i++) {
            if (keys[i] == color) return values[i];
        }
        int ink = tune(color, worstBackground, dark);
        keys[next] = color;
        values[next] = ink;
        next = (next + 1) % CACHE_SIZE;
        size = Math.min(size + 1, CACHE_SIZE);
        return ink;
    }

    private static int tune(int rawInk, int back, boolean dark) {
        // Preserve the actual appearance of a translucent theme role before tuning it.
        final int nativeInk = mix(back, rawInk, rawInk >>> 24);
        final int extreme = dark ? 0xFFFFFFFF : 0xFF000000;
        final double lBack = luminance(back);
        if (usable(nativeInk, lBack, dark)) return nativeInk;
        if (!usable(extreme, lBack, dark)) return extreme;
        int low = 0, high = 255;
        while (low < high) {
            int amount = (low + high) >>> 1;
            if (usable(mix(nativeInk, extreme, amount), lBack, dark)) high = amount;
            else low = amount + 1;
        }
        return mix(nativeInk, extreme, high);
    }

    private static boolean usable(int color, double lBack, boolean dark) {
        final double lInk = luminance(color);
        return dark ? (lInk + 0.05) / (lBack + 0.05) >= TARGET : (lBack + 0.05) / (lInk + 0.05) >= TARGET;
    }

    static int mix(int from, int to, int alpha) {
        int a = Math.min(255, Math.max(0, alpha));
        int b = 255 - a;
        int r = (((from >> 16) & 255) * b + ((to >> 16) & 255) * a + 127) / 255;
        int g = (((from >> 8) & 255) * b + ((to >> 8) & 255) * a + 127) / 255;
        int bl = ((from & 255) * b + (to & 255) * a + 127) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static double luminance(int color) {
        return .2126 * linear((color >> 16) & 255) + .7152 * linear((color >> 8) & 255) + .0722 * linear(color & 255);
    }

    private static double linear(int channel) {
        final double v = channel / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
}
