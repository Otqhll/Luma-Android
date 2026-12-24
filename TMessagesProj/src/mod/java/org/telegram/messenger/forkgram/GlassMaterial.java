package org.telegram.messenger.forkgram;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import static org.telegram.messenger.forkgram.MainScreenBackground.*;

/** The UI and bitmap workers each own their shader matrices. */
public final class GlassMaterial {
    private static final ThreadLocal<GlassMaterial> LOCAL = new ThreadLocal<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix scale = new Matrix();
    private final Shader[] tiles = new Shader[STYLE_LIQUID + 1];
    private int lastStyle = -1, lastWidth, lastHeight;
    private static final int SIZE = GlassPattern.SAMPLE_SIZE;

    private GlassMaterial() {}

    private static GlassPattern pattern(int style) {
        return switch (style) {
            case STYLE_NARROW_STRIPES -> GlassPattern.NARROW;
            case STYLE_WIDE_STRIPES -> GlassPattern.WIDE;
            case STYLE_GRID -> GlassPattern.GRID;
            case STYLE_LIQUID -> GlassPattern.LIQUID;
            default -> null;
        };
    }

    static void draw(Canvas canvas, int w, int h, int style) {
        if (canvas == null || style <= STYLE_NORMAL || style > STYLE_LIQUID || w <= 0 || h <= 0) return;
        GlassMaterial material = LOCAL.get();
        if (material == null) {
            material = new GlassMaterial();
            LOCAL.set(material);
        }
        material.configure(w, h, style);
        if (material.paint.getShader() != null) {
            canvas.drawRect(0, 0, w, h, material.paint);
        }
    }

    private void configure(int w, int h, int style) {
        if (w == lastWidth && h == lastHeight && style == lastStyle) return;
        if (style == STYLE_LIGHT) {
            paint.setShader(new RadialGradient(w * .72f, h * .28f, Math.max(w, h) * .75f,
                    new int[]{0x4afff4dc, 0x1a99c8ff, 0x0099c8ff},
                    new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        } else {
            GlassPattern pattern = pattern(style);
            if (pattern == null) {
                paint.setShader(null);
                return;
            }
            if (tiles[style] == null) {
                Bitmap tile = Bitmap.createBitmap(pattern.tile(SIZE), SIZE, SIZE, Bitmap.Config.ARGB_8888);
                tiles[style] = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            }
            float factor = pattern.period(w, h) / SIZE;
            scale.setScale(factor, factor);
            tiles[style].setLocalMatrix(scale);
            paint.setShader(tiles[style]);
        }
        lastWidth = w;
        lastHeight = h;
        lastStyle = style;
    }

    // The picker shows a sharp, untinted sample of each material, independent of slider values.
    static void styleSample(Bitmap bitmap, int style) {
        if (style == STYLE_NORMAL || !isWritableBitmap(bitmap)) return;
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        if (style == STYLE_LIGHT) {
            Canvas canvas = new Canvas(bitmap);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(w * 0.72f, h * 0.28f, Math.max(w, h) * 0.75f,
                    new int[]{0x66FFF4DC, 0x2299C8FF, 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, p);

            p.setShader(new LinearGradient(0, 0, w, h,
                    new int[]{0x28FFFFFF, 0x00FFFFFF, 0x22000000},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, p);
            return;
        }

        if (pattern(style) != null) {
            new Refraction(w, h, style, true).apply(bitmap);
        }
    }

    static void refract(Bitmap bitmap, int style) {
        if (pattern(style) != null && isWritableBitmap(bitmap)) {
            new Refraction(bitmap.getWidth(), bitmap.getHeight(), style).apply(bitmap);
        }
    }

    private static boolean isWritableBitmap(Bitmap bitmap) {
        return bitmap != null && !bitmap.isRecycled() && bitmap.isMutable()
                && bitmap.getWidth() > 0 && bitmap.getHeight() > 0;
    }

    /** Owned by the scene worker and reused across frames of the same size and style. */
    public static final class Refraction {
        private final GlassPattern pattern;
        private final int w, h, rows;
        private final int[] dx, dy, src, band;
        private final boolean sample;

        public Refraction(int width, int height, int style) {
            this(width, height, style, false);
        }

        private Refraction(int width, int height, int style, boolean sample) {
            this.sample = sample;
            pattern = pattern(style);
            if (pattern == null || width <= 0 || height <= 0) {
                w = 0;
                h = 0;
                rows = 0;
                dx = dy = src = band = null;
                return;
            }
            w = width;
            h = height;
            float period = pattern.period(w, h);
            dx = pattern.offsets(w, period, true, sample ? 0f : .5f);
            dy = pattern.offsets(h, period, false, sample ? 0f : .5f);
            rows = Math.min(32, h);
            src = new int[w * h];
            band = new int[w * rows];
        }

        public void apply(Bitmap bitmap) {
            if (pattern == null || w <= 0 || h <= 0 || !isWritableBitmap(bitmap)
                    || bitmap.getWidth() != w || bitmap.getHeight() != h) {
                return;
            }
            boolean liquid = pattern == GlassPattern.LIQUID;
            bitmap.getPixels(src, 0, w, 0, 0, w, h);
            for (int top = 0; top < h; top += rows) {
                int height = Math.min(rows, h - top);
                int i = 0;
                for (int y = top; y < top + height; y++) {
                    for (int x = 0; x < w; x++) {
                        int sx = Math.max(0, Math.min(w - 1, x + (liquid ? dy[y] + (dx[x] >> 1) : dx[x])));
                        int sy = Math.max(0, Math.min(h - 1, y + (liquid ? dx[x] : dy[y])));
                        int pixel = src[sy * w + sx];
                        band[i++] = sample ? adjustBrightness(pixel, pattern.sampleShade(x, y, dx[x], dy[y])) : pixel;
                    }
                }
                bitmap.setPixels(band, 0, w, 0, top, w, height);
            }
        }
    }

    public static boolean refracts(int style) {
        return pattern(style) != null;
    }

    public static float period(int style, int width, int height) {
        GlassPattern p = pattern(style);
        return p != null ? p.period(width, height) : 1f;
    }

    private static int adjustBrightness(int color, int delta) {
        if (delta == 0) {
            return color;
        }
        int a = (color >>> 24) & 0xFF;
        int r = Math.max(0, Math.min(255, ((color >>> 16) & 0xFF) + delta));
        int g = Math.max(0, Math.min(255, ((color >>> 8) & 0xFF) + delta));
        int b = Math.max(0, Math.min(255, (color & 0xFF) + delta));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
