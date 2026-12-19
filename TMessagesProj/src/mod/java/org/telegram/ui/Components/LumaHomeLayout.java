package org.telegram.ui.Components;

/** Shared coordinates of the folder rail and transition between passive search and its header icon. */
public final class LumaHomeLayout {
    private LumaHomeLayout() {}

    public static float cardWidth(float width, float density) {
        return Math.min(196f * density, Math.max(0f, width) * 0.58f);
    }

    public static float pitch(float width, float density, float morph) {
        final float progress = Math.max(0f, Math.min(1f, morph));
        return Math.max(1f, (cardWidth(width, density) + 10f * density) * (1f - 0.5f * progress));
    }

    public static int direction(boolean rtl) {
        return rtl ? -1 : 1;
    }

    public static float center(float width, float density, float position, int index, float morph, boolean rtl) {
        return width * 0.5f + (index - position) * direction(rtl) * pitch(width, density, morph);
    }

    public static int visibleNeighbours(float width, float density, float morph, int count) {
        if (width <= 0f || density <= 0f || count <= 1) return 0;
        // Allow for fractional scroll and a little projection bleed.
        final float reach = (Math.max(0, width) + cardWidth(width, density)) * 0.5f + 8f * density;
        return Math.min(count - 1, (int) Math.ceil(reach / pitch(width, density, morph) + 0.5f));
    }

    public static float indicatorPosition(float scroll, int count) {
        return Math.max(0f, Math.min(scroll, Math.max(0, count - 1)));
    }

    public static int indicatorCount(int count, float width, float density) {
        if (count < 2 || width < 40f * density || density <= 0f) return 0;
        final int fit = 1 + (int) ((width / density - 36f) / 9.5f);
        return Math.max(0, Math.min(Math.min(count, 9), fit));
    }

    public static float passiveSearchAlpha(float fractionVisible) {
        // The text runs inside the middle of a 48dp row. Remove it before that band
        // enters the translucent toolbar; the search icon then takes over.
        return Math.min(1f, Math.max(0f, (fractionVisible - 0.70f) / 0.30f));
    }
}
