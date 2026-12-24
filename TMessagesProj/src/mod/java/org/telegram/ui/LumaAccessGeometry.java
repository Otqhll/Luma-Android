package org.telegram.ui;

/** Units are supplied by the view, so measurements work with non-linear Android SP scaling. */
final class LumaAccessGeometry {
    private LumaAccessGeometry() {}

    static boolean stackPreview(int available, int artwork, int gap, int readableWidth) {
        return artwork > 0 && (long) available - artwork - gap < readableWidth;
    }

    static int physicalStart(int width, int childWidth, int logicalStart, boolean rtl) {
        return rtl ? width - childWidth - logicalStart : logicalStart;
    }

    /** The sticky alphabet gutter has a fixed native cell; never let a glyph reach the avatar. */
    static float sectionLetterDp(float scaledPixels, float density) {
        if (Float.isNaN(density) || Float.isInfinite(density) || density <= 0f
                || Float.isNaN(scaledPixels) || Float.isInfinite(scaledPixels)) return 17f;
        return Math.max(12f, Math.min(28f, scaledPixels / density));
    }
}
