package org.telegram.messenger.forkgram;

/** All dimensions are relative to the wallpaper, including in the small style samples. */
enum GlassPattern {
    NARROW(6), WIDE(16), GRID(16), LIQUID(128);

    static final int SAMPLE_SIZE = 128;
    private final int samplePeriod;

    GlassPattern(int samplePeriod) {
        this.samplePeriod = samplePeriod;
    }

    float period(int width, int height) {
        return Math.max(1f, Math.min(width, height) * (samplePeriod / (float) SAMPLE_SIZE));
    }

    // One seamless tile. Its alpha carries the highlights and shadows over a photo or live frame.
    int[] tile(int size) {
        if (size <= 0) return new int[0];
        int[] pixels = new int[size * size];
        double[] wave = new double[size];
        for (int i = 0; i < size; i++) wave[i] = Math.sin(2 * Math.PI * i / size);
        for (int y = 0; y < size; y++) {
            double v = (y + .5) / size;
            for (int x = 0; x < size; x++) {
                double u = (x + .5) / size;
                double shade;
                if (this == LIQUID) {
                    int bend = (int) (size * .2 * wave[x]);
                    double crest = wave[positiveMod(3 * y + bend, size)];
                    double ripple = wave[positiveMod(2 * x - y + size / 4, size)];
                    shade = 17 * crest + 7 * ripple;
                } else if (this == GRID) {
                    shade = bevel(u) + bevel(v) + 8 * (1 - u - v);
                } else {
                    shade = 34 * Math.pow(1 - u, 12) + 18 * (.5 - u) - 18 * u * u;
                }
                int alpha = Math.max(0, Math.min(255, (int) Math.round(Math.abs(shade))));
                pixels[y * size + x] = (alpha << 24) | (shade >= 0 ? 0x00ffffff : 0);
            }
        }
        return pixels;
    }

    private static double bevel(double t) {
        return 36 * Math.max(0, 1 - t * 16) - 28 * Math.max(0, 16 * t - 15);
    }

    int[] offsets(int count, float period, boolean horizontal) {
        return offsets(count, period, horizontal, .5f);
    }

    int[] offsets(int count, float period, boolean horizontal, float pixelCenter) {
        if (count <= 0) return new int[0];
        int[] result = new int[count];
        if (!horizontal && (this == NARROW || this == WIDE)) return result;
        if ((Float.isNaN(period) || Float.isInfinite(period)) || period <= 0f) period = 1f;
        if ((Float.isNaN(pixelCenter) || Float.isInfinite(pixelCenter))) pixelCenter = .5f;
        for (int i = 0; i < count; i++) {
            double phase = (i + pixelCenter) / period;
            double offset;
            if (this == LIQUID) {
                double angle = 2 * Math.PI * phase / (horizontal ? .42 : .28);
                offset = horizontal ? .03125 * Math.cos(angle) : .036 * Math.sin(angle);
            } else {
                offset = (phase - Math.floor(phase) - .5) * (this == GRID ? .48 : .82);
            }
            result[i] = (int) Math.round(offset * period);
        }
        return result;
    }

    int sampleShade(int x, int y, int dx, int dy) {
        if (this == LIQUID) return (dx + dy) >> 1;
        float u = positiveMod(x, samplePeriod) / (float) samplePeriod;
        if (this == GRID) {
            float v = positiveMod(y, samplePeriod) / (float) samplePeriod;
            if (u < .08f || v < .08f) return 20;
            if (u > .92f || v > .92f) return -16;
            return Math.round((.5f - (u + v) * .5f) * 14f);
        }
        return Math.round(u < .14f ? (1f - u / .14f) * 44f : (.48f - u) * 34f);
    }

    private static int positiveMod(int value, int modulus) {
        int mod = value % modulus;
        return mod < 0 ? mod + modulus : mod;
    }
}
