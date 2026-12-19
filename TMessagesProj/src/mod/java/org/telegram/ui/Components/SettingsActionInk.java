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
        int alpha = readableAlpha(solid, transparency);
        int darkest = over(solid, BLACK, alpha, 0), lightest = over(solid, WHITE, alpha, 254);
        boolean darkInk = contrast(BLACK, darkest) >= contrast(WHITE, lightest);
        int target = darkInk ? BLACK : WHITE, worst = darkInk ? darkest : lightest;
        return new Colors((alpha << 24) | (solid & 0x00ffffff), ink(text, solid, worst, target),
                ink(accent, solid, worst, target));
    }

    /** Keep native account-name ink legible as well as adjustable menu labels on the same section. */
    public static Section section(int surface, int title, int detail, int value, int transparency) {
        final int solid = surface | 0xff000000;
        final int alpha = Math.max(readableAlpha(solid, transparency),
                Math.round(255f * cardOpacity(solid, title, transparency)));
        final int darkest = over(solid, BLACK, alpha, 0), lightest = over(solid, WHITE, alpha, 254);
        final boolean darkInk = contrast(BLACK, darkest) >= contrast(WHITE, lightest);
        final int target = darkInk ? BLACK : WHITE, worst = darkInk ? darkest : lightest;
        return new Section((alpha << 24) | (solid & 0x00ffffff),
                ink(title, solid, worst, target), ink(detail, solid, worst, target), ink(value, solid, worst, target));
    }

    private static int readableAlpha(int solid, int transparency) {
        int requested = 255 - Math.round(2.55f * Math.max(0, Math.min(100, transparency)));
        int low = requested, high = 255;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (canRead(solid, mid)) high = mid;
            else low = mid + 1;
        }
        // Keep a small margin for rounding differences in compositors.
        return Math.min(255, low + (low > requested ? 2 : 0));
    }

    /** Preserve existing theme text; the safest opacity at which it stays readable on any image. */
    public static float cardOpacity(int surface, int themeInk, int transparency) {
        final int solid = surface | 0xff000000;
        final int ink = over(themeInk, solid, themeInk >>> 24);
        final boolean darkInk = luminance(ink) <= luminance(solid);
        final double target = Math.min(TARGET, contrast(ink, solid));
        int requested = 255 - Math.round(2.55f * Math.max(0, Math.min(100, transparency)));
        int low = 0, high = 255;
        while (low < high) {
            int mid = (low + high) >>> 1;
            int worst = darkInk ? over(solid, BLACK, mid, 0) : over(solid, WHITE, mid, 254);
            int compositedInk = over(themeInk, worst, themeInk >>> 24, darkInk ? 254 : 0);
            final boolean matchesInk = (luminance(compositedInk) <= luminance(worst)) == darkInk;
            if (matchesInk && contrast(compositedInk, worst) >= target) high = mid;
            else low = mid + 1;
        }
        // Keep one extra alpha step when RGB rounding and the draw's own transition alpha cross.
        return Math.max(requested, Math.min(255, low + 1)) / 255f;
    }

    private static boolean canRead(int surface, int alpha) {
        return contrast(BLACK, over(surface, BLACK, alpha, 0)) >= TARGET
                || contrast(WHITE, over(surface, WHITE, alpha, 254)) >= TARGET;
    }

    private static int ink(int preferred, int surface, int worst, int target) {
        int base = over(preferred, surface, preferred >>> 24);
        if (fits(base, worst, target)) return base;
        int lo = 0, hi = 255;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (fits(over(target, base, mid), worst, target)) hi = mid;
            else lo = mid + 1;
        }
        return over(target, base, lo);
    }

    private static boolean fits(int color, int worst, int target) {
        return (target == BLACK ? luminance(color) <= luminance(worst) : luminance(color) >= luminance(worst))
                && contrast(color, worst) >= TARGET;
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
