package org.telegram.lumastyle;

/** Fixed-point sRGB compositing for text over an unknown photo. No bitmap reads or allocations. */
public final class ConversationContrast {
    private static final double[] LINEAR = new double[256];

    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double c = i / 255.0;
            LINEAR[i] = c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
        }
    }

    private ConversationContrast() {}

    /** One entry per visible/recycled cell, keyed by colors (not theme identity) and opacity. */
    public static final class BubbleCache {
        private int lastFill, lastText, lastTime, lastRequested = -1;
        private float lastAlpha;
        public float alpha(int fill, int text, int timestamp, float opacity) {
            float safeOpacity = Float.isNaN(opacity) ? 1f : Math.max(0f, Math.min(1f, opacity));
            if ((fill >>> 24) != 255) return safeOpacity;
            int requested = Math.round(safeOpacity * 255f);
            if (requested != lastRequested || fill != lastFill || text != lastText || timestamp != lastTime) {
                lastRequested = requested;
                lastFill = fill;
                lastText = text;
                lastTime = timestamp;
                int safeBody = readableAlpha(fill, text, requested, 4.5);
                // Don't trade message legibility for small, low-emphasis timestamp labels.
                lastAlpha = readableAlpha(fill, timestamp, safeBody, 3.0) / 255f;
            }
            return lastAlpha;
        }
    }

    public static int readableAlpha(int fill, int text, int requested, double ratio) {
        requested = Math.max(0, Math.min(255, requested));
        if (requested == 255 || (Double.isNaN(ratio) || Double.isInfinite(ratio)) || ratio <= 1.0) return requested;
        int solid = fill | 0xff000000;
        // Don't increase opacity to chase a ratio that even the user's opaque theme cannot reach.
        if (contrast(over(text, solid), solid) < ratio) return requested;
        if (hasContrast(solid, text, requested, ratio)) return requested;
        int low = requested, high = 255;
        while (high - low > 1) {
            int mid = (low + high) >>> 1;
            if (hasContrast(solid, text, mid, ratio)) high = mid;
            else low = mid;
        }
        return high;
    }

    private static boolean hasContrast(int fill, int text, int alpha, double target) {
        int translucent = (fill & 0x00ffffff) | (alpha << 24);
        int dark = over(translucent, 0xff000000);
        int light = over(translucent, 0xffffffff);
        // Intermediate wallpaper tones must not cross the luminance of the ink.
        double inkOnLight = luminance(over(text, light));
        double inkOnDark = luminance(over(text, dark));
        double darkL = luminance(dark), lightL = luminance(light);
        // Use the weaker ink extreme (important for translucent hints).
        return (inkOnDark + .05) / (lightL + .05) >= target
                || (darkL + .05) / (inkOnLight + .05) >= target;
    }

    private static int over(int front, int back) {
        int a = front >>> 24, b = 255 - a;
        int r = (((front >>> 16) & 255) * a + ((back >>> 16) & 255) * b + 127) / 255;
        int g = (((front >>> 8) & 255) * a + ((back >>> 8) & 255) * b + 127) / 255;
        int v = ((front & 255) * a + (back & 255) * b + 127) / 255;
        return 0xff000000 | (r << 16) | (g << 8) | v;
    }

    private static double luminance(int c) {
        return .2126 * LINEAR[(c >>> 16) & 255] + .7152 * LINEAR[(c >>> 8) & 255]
                + .0722 * LINEAR[c & 255];
    }

    private static double contrast(int a, int b) {
        double x = luminance(a) + .05, y = luminance(b) + .05;
        return Math.max(x, y) / Math.min(x, y);
    }
}
