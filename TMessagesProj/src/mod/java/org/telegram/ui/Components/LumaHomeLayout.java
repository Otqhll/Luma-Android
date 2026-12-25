package org.telegram.ui.Components;

/** Shared coordinates of the folder rail and transition between passive search and its header icon. */
public final class LumaHomeLayout {
    private LumaHomeLayout() {}

    public static float cardWidth(float width, float density) {
        if ((Float.isNaN(width) || Float.isInfinite(width)) || (Float.isNaN(density) || Float.isInfinite(density)) || width <= 0f || density <= 0f) return 0f;
        return Math.min(196f * density, width * 0.58f);
    }

    public static float pitch(float width, float density, float morph) {
        final float safeDensity = (!Float.isNaN(density) && !Float.isInfinite(density)) && density > 0f ? density : 0f;
        final float progress = (!Float.isNaN(morph) && !Float.isInfinite(morph)) ? Math.max(0f, Math.min(1f, morph)) : 0f;
        return Math.max(1f, (cardWidth(width, safeDensity) + 10f * safeDensity) * (1f - 0.5f * progress));
    }

    public static int direction(boolean rtl) {
        return rtl ? -1 : 1;
    }

    public static float center(float width, float density, float position, int index, float morph, boolean rtl) {
        float w = (!Float.isNaN(width) && !Float.isInfinite(width)) ? width : 0f;
        float pos = (!Float.isNaN(position) && !Float.isInfinite(position)) ? position : 0f;
        return w * 0.5f + (index - pos) * direction(rtl) * pitch(w, density, morph);
    }

    public static int visibleNeighbours(float width, float density, float morph, int count) {
        if ((Float.isNaN(width) || Float.isInfinite(width)) || (Float.isNaN(density) || Float.isInfinite(density)) || width <= 0f || density <= 0f || count <= 1) return 0;
        // Allow for fractional scroll and a little projection bleed.
        final float reach = (width + cardWidth(width, density)) * 0.5f + 8f * density;
        return Math.min(count - 1, (int) Math.ceil(reach / pitch(width, density, morph) + 0.5f));
    }

    public static float indicatorPosition(float scroll, int count) {
        if (Float.isNaN(scroll) || count <= 1) return 0f;
        return Math.max(0f, Math.min(scroll, count - 1));
    }

    public static int indicatorCount(int count, float width, float density) {
        if (count < 2 || (Float.isNaN(width) || Float.isInfinite(width)) || (Float.isNaN(density) || Float.isInfinite(density)) || density <= 0f || width < 40f * density) return 0;
        final int fit = 1 + (int) ((width / density - 36f) / 9.5f);
        return Math.max(0, Math.min(Math.min(count, 9), fit));
    }

    public static float passiveSearchAlpha(float fractionVisible) {
        if (Float.isNaN(fractionVisible)) return 0f;
        // The text runs inside the middle of a 48dp row. Remove it before that band
        // enters the translucent toolbar; the search icon then takes over.
        return Math.min(1f, Math.max(0f, (fractionVisible - 0.70f) / 0.30f));
    }
}
