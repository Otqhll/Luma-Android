package org.telegram.ui.Components;

/**
 * Ink for the small Settings header surfaces that sit directly on a photo. Limit the
 * scrim to the action tiles and identity capsule, not the page or the wallpaper.
 * The two extreme backdrops bound the luminance of every composited background.
 * No bitmap readback, observers or allocations per frame.
 */
public final class SettingsActionInk {
    private static final int BLACK = 0xff000000, WHITE = 0xffffffff;
    private static final double TARGET = 4.5;
    // The full table is tiny and avoids repeated pow() calls when resolving a theme.
    private static final double[] LINEAR = new double[256];
    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double c = i / 255.0;
            LINEAR[i] = c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
        }
    }

    private SettingsActionInk() {}

    public record Colors(int fill, int ink, int accent) {}

    /** The section decorator and its recycled menu rows must agree on one actual paint. */
    public record Section(int fill, int title, int detail, int value) {}

    /** Use the chosen transparency unless neither light nor dark ink stays legible. */
    public static Colors resolve(int base, int text, int accent, int transparency) {
        final int solid = base | 0xff000000;
        final int alpha = readableAlpha(solid, requestedAlpha(transparency));
        final int target = pole(solid, alpha);
        final int worst = over(solid, target, alpha, target == BLACK ? 0 : 254);
        final double worstLum = luminance(worst);
        return new Colors((alpha << 24) | (solid & 0x00ffffff),
                ink(text, solid, worst, worstLum, target),
                ink(accent, solid, worst, worstLum, target));
    }

    /** Keep native account-name ink legible as well as adjustable menu labels on the same section. */
    public static Section section(int surface, int title, int detail, int value, int transparency) {
        final int solid = surface | 0xff000000;
        final int requested = requestedAlpha(transparency);
        final int alpha = Math.max(readableAlpha(solid, requested), minInkAlpha(solid, title, requested));
        final int target = pole(solid, alpha);
        final int worst = over(solid, target, alpha, target == BLACK ? 0 : 254);
        final double worstLum = luminance(worst);
        return new Section((alpha << 24) | (solid & 0x00ffffff),
                ink(title, solid, worst, worstLum, target),
                ink(detail, solid, worst, worstLum, target),
                ink(value, solid, worst, worstLum, target));
    }

    private static int requestedAlpha(int transparency) {
        return 255 - Math.round(2.55f * Math.max(0, Math.min(100, transparency)));
    }

    private static int pole(int solid, int alpha) {
        int darkest = over(solid, BLACK, alpha, 0);
        int lightest = over(solid, WHITE, alpha, 254);
        return contrast(BLACK, darkest) >= contrast(WHITE, lightest) ? BLACK : WHITE;
    }

    private static int readableAlpha(int solid, int requested) {
        if (canRead(solid, requested)) return requested;
        int low = requested + 1, high = 255;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (canRead(solid, mid)) high = mid;
            else low = mid + 1;
        }
        // Keep a small margin for rounding differences in compositors.
        return Math.min(255, low + 2);
    }

    /** Preserve existing theme text; the safest opacity at which it stays readable on any image. */
    public static float cardOpacity(int surface, int themeInk, int transparency) {
        final int solid = surface | 0xff000000;
        return minInkAlpha(solid, themeInk, requestedAlpha(transparency)) / 255f;
    }

    private static int minInkAlpha(int solid, int themeInk, int requested) {
        final int ink = over(themeInk, solid, themeInk >>> 24);
        final boolean darkInk = luminance(ink) <= luminance(solid);
        final double target = Math.min(TARGET, contrast(ink, solid));
        if (requested > 0 && inkSafeAt(solid, themeInk, requested - 1, darkInk, target)) return requested;
        int low = requested, high = 255;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (inkSafeAt(solid, themeInk, mid, darkInk, target)) high = mid;
            else low = mid + 1;
        }
        // Keep one extra alpha step when RGB rounding and the draw's own transition alpha cross.
        return Math.min(255, low + 1);
    }

    private static boolean inkSafeAt(int solid, int themeInk, int alpha, boolean darkInk, double target) {
        int worst = darkInk ? over(solid, BLACK, alpha, 0) : over(solid, WHITE, alpha, 254);
        int compositedInk = over(themeInk, worst, themeInk >>> 24, darkInk ? 254 : 0);
        return (luminance(compositedInk) <= luminance(worst)) == darkInk
                && contrast(compositedInk, worst) >= target;
    }

    private static boolean canRead(int surface, int alpha) {
        return (luminance(over(surface, BLACK, alpha, 0)) + .05) / .05 >= TARGET
                || 1.05 / (luminance(over(surface, WHITE, alpha, 254)) + .05) >= TARGET;
    }

    private static int ink(int preferred, int surface, int worst, double worstLum, int target) {
        int base = over(preferred, surface, preferred >>> 24);
        if (fits(base, worstLum, target)) return base;
        int lo = 0, hi = 255;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (fits(over(target, base, mid), worstLum, target)) hi = mid;
            else lo = mid + 1;
        }
        return over(target, base, lo);
    }

    private static boolean fits(int color, double worstLum, int target) {
        double colorLum = luminance(color);
        return (target == BLACK ? colorLum <= worstLum : colorLum >= worstLum)
                && (Math.max(colorLum, worstLum) + .05) / (Math.min(colorLum, worstLum) + .05) >= TARGET;
    }

    private static double luminance(int color) {
        return .2126 * LINEAR[(color >>> 16) & 255] + .7152 * LINEAR[(color >>> 8) & 255] + .0722 * LINEAR[color & 255];
    }

    private static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    private static int over(int front, int back, int alpha) {
        return over(front, back, alpha, 127);
    }

    private static int over(int front, int back, int alpha, int rounding) {
        int other = 255 - alpha;
        int r = (((front >>> 16) & 255) * alpha + ((back >>> 16) & 255) * other + rounding) / 255;
        int g = (((front >>> 8) & 255) * alpha + ((back >>> 8) & 255) * other + rounding) / 255;
        int b = ((front & 255) * alpha + (back & 255) * other + rounding) / 255;
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }
}
