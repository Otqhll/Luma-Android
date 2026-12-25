package org.telegram.lumastyle;

/** Picks a crisp, OLED-readable accent color from wallpaper pixels without Android dependencies. */
public final class WallpaperAccentExtractor {
    private static final int HUE_BUCKETS = 36;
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
        double step = 360.0 / HUE_BUCKETS;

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

            // Skip near-black, near-white, and low-chroma muddy neutrals.
            double chroma = (1.0 - Math.abs(2.0 * l - 1.0)) * s;
            if (l < 0.13 || l > 0.89 || s < 0.22 || chroma < 0.12) continue;

            double lightnessWeight = Math.max(0.15, 1.0 - Math.abs(l - 0.52) * 1.40);
            // Weight perceptually chromatic pixels quadratically so vibrant accents beat washed-out backgrounds.
            double vibrance = s * s * (0.45 + 1.15 * chroma);
            double muddyPenalty = isMutedBeigeBand(h, s, chroma) ? 0.55 : 1.0;
            double weight = vibrance * lightnessWeight * muddyPenalty;
            double pos = h / step;
            int b0 = (int) Math.floor(pos);
            double frac = pos - b0;
            b0 = ((b0 % HUE_BUCKETS) + HUE_BUCKETS) % HUE_BUCKETS;
            int b1 = (b0 + 1) % HUE_BUCKETS;
            double w0 = (1.0 - frac) * weight;
            double w1 = frac * weight;

            scores[b0] += w0;
            sumR[b0] += r * w0;
            sumG[b0] += g * w0;
            sumB[b0] += b * w0;

            scores[b1] += w1;
            sumR[b1] += r * w1;
            sumG[b1] += g * w1;
            sumB[b1] += b * w1;
        }

        int best = -1;
        double bestScore = 0.0;
        for (int i = 0; i < HUE_BUCKETS; i++) {
            int prev = (i - 1 + HUE_BUCKETS) % HUE_BUCKETS;
            int next = (i + 1) % HUE_BUCKETS;
            double clusterScore = scores[prev] + scores[i] + scores[next];
            if (clusterScore > bestScore) {
                bestScore = clusterScore;
                best = i;
            }
        }
        double minScore = Math.max(0.35, Math.min(2.0, argb.length * 0.001));
        if (best < 0 || bestScore < minScore) return safeFallback;

        int prev = (best - 1 + HUE_BUCKETS) % HUE_BUCKETS;
        int next = (best + 1) % HUE_BUCKETS;
        int avgR = clampByte((int) Math.round((sumR[prev] + sumR[best] + sumR[next]) / bestScore));
        int avgG = clampByte((int) Math.round((sumG[prev] + sumG[best] + sumG[next]) / bestScore));
        int avgB = clampByte((int) Math.round((sumB[prev] + sumB[best] + sumB[next]) / bestScore));

        // Keep OLED dark-mode contrast crisp across perceptually dim blues and bright yellows.
        rgbToHsl(avgR, avgG, avgB, hsl);
        double h = hsl[0];
        double minL = (h >= 210.0 && h <= 290.0) ? 0.59 : 0.54;
        double maxL = (h >= 48.0 && h <= 130.0) ? 0.62 : 0.68;
        double tunedS = clamp(hsl[1], 0.54, 0.88);
        double tunedL = clamp(hsl[2], minL, maxL);
        return hslToRgb(h, tunedS, tunedL);
    }

    private static boolean isMutedBeigeBand(double h, double s, double chroma) {
        return h >= 18.0 && h <= 58.0 && s < 0.45 && chroma < 0.32;
    }

    private static int clampByte(int value) {
        return value < 0 ? 0 : Math.min(255, value);
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(max, value);
    }

    static void rgbToHsl(int rInt, int gInt, int bInt, double[] out) {
        double r = clampByte(rInt) / 255.0;
        double g = clampByte(gInt) / 255.0;
        double b = clampByte(bInt) / 255.0;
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
            h = ((h % 360.0) + 360.0) % 360.0;
        }
        out[0] = h;
        out[1] = clamp(s, 0.0, 1.0);
        out[2] = clamp(l, 0.0, 1.0);
    }

    static int hslToRgb(double h, double s, double l) {
        double safeH = (!Double.isNaN(h) && !Double.isInfinite(h)) ? (((h % 360.0) + 360.0) % 360.0) : 0.0;
        double safeS = (!Double.isNaN(s) && !Double.isInfinite(s)) ? clamp(s, 0.0, 1.0) : 0.0;
        double safeL = (!Double.isNaN(l) && !Double.isInfinite(l)) ? clamp(l, 0.0, 1.0) : 0.5;
        double c = (1.0 - Math.abs(2.0 * safeL - 1.0)) * safeS;
        double x = c * (1.0 - Math.abs((safeH / 60.0) % 2.0 - 1.0));
        double m = safeL - c * 0.5;
        double r, g, b;
        if (safeH < 60.0) {
            r = c; g = x; b = 0;
        } else if (safeH < 120.0) {
            r = x; g = c; b = 0;
        } else if (safeH < 180.0) {
            r = 0; g = c; b = x;
        } else if (safeH < 240.0) {
            r = 0; g = x; b = c;
        } else if (safeH < 300.0) {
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
