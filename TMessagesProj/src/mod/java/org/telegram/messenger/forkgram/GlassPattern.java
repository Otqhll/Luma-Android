package org.telegram.messenger.forkgram;

/** All dimensions are relative to the wallpaper, including in the small style samples. */
enum GlassPattern {
    NARROW(6), WIDE(16), GRID(16), LIQUID(128);

    static final int SAMPLE_SIZE = 128;
    static final int GRAIN_SIZE = 64;
    private static final double TAU = 2.0 * Math.PI;
    static final int[] BAYER_4X4 = {
             0,  8,  2, 10,
            12,  4, 14,  6,
             3, 11,  1,  9,
            15,  7, 13,  5
    };
    private final int samplePeriod;

    GlassPattern(int samplePeriod) {
        this.samplePeriod = samplePeriod;
    }

    float period(int width, int height) {
        return Math.max(1f, Math.min(width, height) * (samplePeriod / (float) SAMPLE_SIZE));
    }

    int tileSize() {
        // Double texel density on the full-span liquid sheet so caustic crests stay crisp at 1080p+.
        return this == LIQUID ? SAMPLE_SIZE * 2 : SAMPLE_SIZE;
    }

    static double bayerDither(int x, int y) {
        return (BAYER_4X4[((y & 3) << 2) | (x & 3)] + .5) / 16.0 - .5;
    }

    // Combine 4x4 ordered dither with a low-amplitude integer hash so smooth dark gradients never band.
    static int[] ditherGrainPixels() {
        int[] pixels = new int[GRAIN_SIZE * GRAIN_SIZE];
        for (int y = 0; y < GRAIN_SIZE; y++) {
            int row = y * GRAIN_SIZE;
            for (int x = 0; x < GRAIN_SIZE; x++) {
                int h = (x * 374761393 + y * 668265263) ^ 0x5bf03635;
                h = (h ^ (h >>> 13)) * 1274126177;
                h ^= h >>> 16;
                float micro = ((h >>> 24) / 255f) - .5f;
                float level = (float) bayerDither(x, y) * 2.4f + micro * 1.4f;
                int alpha = Math.max(0, Math.min(3, Math.round(Math.abs(level))));
                pixels[row + x] = (alpha << 24) | (level >= 0f ? 0x00FFFFFF : 0);
            }
        }
        return pixels;
    }

    // One seamless tile with unbiased ordered dithering to avoid 8-bit OLED banding.
    int[] tile(int size) {
        if (size <= 0) return new int[0];
        int[] pixels = new int[size * size];
        if (this == NARROW || this == WIDE) {
            boolean narrow = this == NARROW;
            double[] rowShade = new double[size];
            for (int x = 0; x < size; x++) {
                rowShade[x] = fluteShade((x + .5) / size, narrow);
            }
            for (int y = 0; y < size; y++) {
                int row = y * size;
                for (int x = 0; x < size; x++) {
                    int quantized = (int) Math.round(rowShade[x] + bayerDither(x, y));
                    int alpha = Math.max(0, Math.min(255, Math.abs(quantized)));
                    pixels[row + x] = (alpha << 24) | (quantized >= 0 ? 0x00ffffff : 0);
                }
            }
            return pixels;
        }
        for (int y = 0; y < size; y++) {
            double v = (y + .5) / size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                double u = (x + .5) / size;
                int quantized = (int) Math.round(shadeAt(u, v) + bayerDither(x, y));
                int alpha = Math.max(0, Math.min(255, Math.abs(quantized)));
                pixels[row + x] = (alpha << 24) | (quantized >= 0 ? 0x00ffffff : 0);
            }
        }
        return pixels;
    }

    private double shadeAt(double u, double v) {
        if (this == LIQUID) {
            return liquidShade(u, v);
        }
        if (this == GRID) {
            return gridShade(u, v);
        }
        return fluteShade(u, this == NARROW);
    }

    private static double liquidShade(double u, double v) {
        double warpX = Math.sin(TAU * u);
        double warpY = Math.sin(TAU * v);
        double sA = Math.sin(TAU * (2.0 * v + .18 * warpX));
        double sB = Math.sin(TAU * (2.0 * u - v + .14 * warpY));
        double crestA = Math.max(0.0, sA);
        double crestA2 = crestA * crestA;
        double crestB = Math.max(0.0, sB);
        double caustic = 28.0 * crestA2 * crestA2
                + 16.0 * crestB * crestB * crestB
                + 10.0 * Math.sin(TAU * (u + v + .12 * Math.cos(TAU * (u - v))));
        double trough = 15.0 * Math.min(0.0, sA) + 7.0 * Math.min(0.0, sB);
        return caustic + trough;
    }

    private static double gridShade(double u, double v) {
        double bx = bevel(u);
        double by = bevel(v);
        // Combine X/Y bevels without harsh additive spikes at pane corners.
        double rim = bx + by - .42 * (bx > 0 && by > 0 ? Math.min(bx, by) : bx < 0 && by < 0 ? Math.max(bx, by) : 0.0);
        double corner = 12.0 * smoothFalloff(u, .18) * smoothFalloff(v, .18);
        double diag = 1.0 - (u + v) * .5;
        double sheen = 10.0 * (diag - .5) + 9.0 * smoothFalloff(Math.abs(u + v - .58), 1.0 / 3.0);
        // Subtle outer groove separates adjacent molded glass panes cleanly.
        double seam = -10.0 * Math.max(edgeProximity(u, .035), edgeProximity(v, .035));
        return Math.max(-44.0, Math.min(58.0, rim + corner + sheen + seam));
    }

    private static double fluteShade(double u, boolean narrow) {
        if (narrow) {
            double lead = smoothstep(0.0, .055, u);
            double peak = Math.max(0.0, 1.0 - Math.abs(u - .11) / .15);
            double peak2 = peak * peak;
            double specular = 46.0 * peak2 * peak;
            double dome = 15.0 * Math.cos(TAU * (u - .20)) - 3.0;
            double groove = -18.0 * smoothstep(.80, 1.0, u);
            return lead * (specular + dome) + groove;
        }
        double lead = smoothstep(0.0, .065, u);
        double peak = Math.max(0.0, 1.0 - Math.abs(u - .11) / .11);
        double peak2 = peak * peak;
        double specular = 48.0 * peak2 * peak;
        double graze = 16.0 * smoothFalloff(Math.abs(u - .065), .045);
        double dome = 16.0 * Math.cos(TAU * (u - .25)) - 3.0;
        // Faint internal Fresnel reflection near the trailing edge of wide glass slats.
        double backRim = 11.0 * smoothFalloff(Math.abs(u - .82), .09);
        double groove = -22.0 * smoothstep(.88, 1.0, u);
        return lead * (specular + graze + dome) + backRim + groove;
    }

    private static double bevel(double t) {
        return 34.0 * smoothFalloff(t, .13) - 24.0 * smoothFalloff(1.0 - t, .13);
    }

    private static double smoothFalloff(double dist, double width) {
        if (dist >= width) return 0.0;
        double x = 1.0 - Math.max(0.0, dist) / width;
        return x * x * (3.0 - 2.0 * x);
    }

    private static double edgeProximity(double t, double width) {
        return Math.max(smoothFalloff(t, width), smoothFalloff(1.0 - t, width));
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
    }

    int[] offsets(int count, float period, boolean horizontal) {
        return offsets(count, period, horizontal, .5f);
    }

    int[] offsets(int count, float period, boolean horizontal, float pixelCenter) {
        if (count <= 0) return new int[0];
        int[] result = new int[count];
        if (!horizontal && (this == NARROW || this == WIDE)) return result;
        if (Float.isNaN(period) || Float.isInfinite(period) || period <= 0f) period = 1f;
        if (Float.isNaN(pixelCenter) || Float.isInfinite(pixelCenter)) pixelCenter = .5f;
        double liquidFreq = TAU / (horizontal ? .42 : .28);
        double fluteScale = this == GRID ? .48 : .82;
        for (int i = 0; i < count; i++) {
            double phase = (i + pixelCenter) / period;
            double offset;
            if (this == LIQUID) {
                double angle = liquidFreq * phase;
                offset = horizontal ? .03125 * Math.cos(angle) : .036 * Math.sin(angle);
            } else {
                offset = (phase - Math.floor(phase) - .5) * fluteScale;
            }
            result[i] = (int) Math.round(offset * period);
        }
        return result;
    }

    int sampleShade(int x, int y, int dx, int dy) {
        double u = (positiveMod(x, samplePeriod) + .5) / samplePeriod;
        double v = (positiveMod(y, samplePeriod) + .5) / samplePeriod;
        double base = shadeAt(u, v);
        if (this == LIQUID) {
            return (int) Math.round(base * 1.18 + (dx + dy) * .45);
        }
        return (int) Math.round(base * (this == GRID ? 1.05 : 1.0));
    }

    private static int positiveMod(int value, int modulus) {
        int mod = value % modulus;
        return mod < 0 ? mod + modulus : mod;
    }
}
