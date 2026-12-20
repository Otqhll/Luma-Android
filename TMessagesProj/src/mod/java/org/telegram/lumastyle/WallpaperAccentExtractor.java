package org.telegram.lumastyle;

/** Picks a crisp, OLED-readable accent color from wallpaper pixels without Android dependencies. */
public final class WallpaperAccentExtractor {
    private static final int HUE_BUCKETS = 24;
    private static final int DEFAULT_FALLBACK = 0xFF60A5FA;

    private WallpaperAccentExtractor() {}

    /** Returns an opaque 0xFFRRGGBB accent color derived from the strongest colorful hue cluster. */
    public static int extractAccent(int[] argb, int fallbackColor) {
        int safeFallback = (fallbackColor & 0x00FFFFFF) != 0 ? (fallbackColor | 0xFF000000) : DEFAULT_FALLBACK;
        if (argb == null || argb.length == 0) return safeFallback;

        double[] scores = new double[HUE_BUCKETS];
        double[] sumR = new double[HUE_BUCKETS];
        double[] sumG = new double[HUE_BUCKETS];
        double[] sumB = new double[HUE_BUCKETS];
        double[] hsl = new double[3];

        for (int pixel : argb) {
            int a = (pixel >>> 24) & 0xFF;
            if (a < 180) continue;
            int r = (pixel >>> 16) & 0xFF;
            int g = (pixel >>> 8) & 0xFF;
            int b = pixel & 0xFF;

            rgbToHsl(r, g, b, hsl);
            double h = hsl[0];
            double s = hsl[1];
            double l = hsl[2];

            // Skip near-black, near-white and muddy neutrals.
            if (l < 0.14 || l > 0.88 || s < 0.22) continue;

            double lightnessWeight = Math.max(0.15, 1.0 - Math.abs(l - 0.52) * 1.45);
            double weight = s * lightnessWeight;
            int bucket = (int) (h / (360.0 / HUE_BUCKETS));
            if (bucket < 0) bucket = 0;
            if (bucket >= HUE_BUCKETS) bucket = HUE_BUCKETS - 1;

            scores[bucket] += weight;
            sumR[bucket] += r * weight;
            sumG[bucket] += g * weight;
            sumB[bucket] += b * weight;
        }

        int best = -1;
        double bestScore = 0.0;
        for (int i = 0; i < HUE_BUCKETS; i++) {
            if (scores[i] > bestScore) {
                bestScore = scores[i];
                best = i;
            }
        }
        if (best < 0 || bestScore < 0.5) return safeFallback;

        int avgR = clampByte((int) Math.round(sumR[best] / bestScore));
        int avgG = clampByte((int) Math.round(sumG[best] / bestScore));
        int avgB = clampByte((int) Math.round(sumB[best] / bestScore));

        // Keep OLED dark-mode contrast comfortable without clipping neon hues.
        rgbToHsl(avgR, avgG, avgB, hsl);
        double tunedS = clamp(hsl[1], 0.52, 0.88);
        double tunedL = clamp(hsl[2], 0.54, 0.68);
        return hslToRgb(hsl[0], tunedS, tunedL);
    }

    private static int clampByte(int value) {
        return value < 0 ? 0 : Math.min(255, value);
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(max, value);
    }

    static void rgbToHsl(int rInt, int gInt, int bInt, double[] out) {
        double r = rInt / 255.0;
        double g = gInt / 255.0;
        double b = bInt / 255.0;
        double max = Math.max(r, Math.max(g, b));
        double min = Math.min(r, Math.min(g, b));
        double delta = max - min;
        double l = (max + min) * 0.5;
        double h = 0.0;
        double s = 0.0;

        if (delta > 1e-6) {
            s = l > 0.5 ? delta / (2.0 - max - min) : delta / (max + min);
            if (max == r) {
                h = ((g - b) / delta) + (g < b ? 6.0 : 0.0);
            } else if (max == g) {
                h = ((b - r) / delta) + 2.0;
            } else {
                h = ((r - g) / delta) + 4.0;
            }
            h *= 60.0;
        }
        out[0] = h;
        out[1] = s;
        out[2] = l;
    }

    static int hslToRgb(double h, double s, double l) {
        double c = (1.0 - Math.abs(2.0 * l - 1.0)) * s;
        double x = c * (1.0 - Math.abs((h / 60.0) % 2.0 - 1.0));
        double m = l - c * 0.5;
        double r, g, b;
        if (h < 60.0) {
            r = c; g = x; b = 0;
        } else if (h < 120.0) {
            r = x; g = c; b = 0;
        } else if (h < 180.0) {
            r = 0; g = c; b = x;
        } else if (h < 240.0) {
            r = 0; g = x; b = c;
        } else if (h < 300.0) {
            r = x; g = 0; b = c;
        } else {
            r = c; g = 0; b = x;
        }
        int ri = clampByte((int) Math.round((r + m) * 255.0));
        int gi = clampByte((int) Math.round((g + m) * 255.0));
        int bi = clampByte((int) Math.round((b + m) * 255.0));
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }
}
