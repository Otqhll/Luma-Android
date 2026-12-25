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
    private static final float[] LIGHT_RADIAL_STOPS = {0f, .22f, .48f, .76f, 1f};
    private static final int[] LIGHT_RADIAL_COLORS_SAMPLE = {0x75FFF5E0, 0x42F4EBDD, 0x229ECBFF, 0x0C74ADFF, 0x0074ADFF};
    private static final int[] LIGHT_RADIAL_COLORS = {0x52FFF5E0, 0x30F0E9DC, 0x189ECBFF, 0x0774ADFF, 0x0074ADFF};
    private static final float[] LIGHT_SHEEN_STOPS = {0f, .26f, .55f, 1f};
    private static final int[] LIGHT_SHEEN_COLORS_SAMPLE = {0x30FFFFFF, 0x0EFFFFFF, 0x00FFFFFF, 0x18000000};
    private static final int[] LIGHT_SHEEN_COLORS = {0x1EFFFFFF, 0x08FFFFFF, 0x00FFFFFF, 0x10000000};
    private static final float[] LIQUID_SHEEN_STOPS = {0f, .24f, .50f, .72f, .86f, 1f};
    private static final int[] LIQUID_SHEEN_COLORS_SAMPLE = {0x0AFFFFFF, 0x2CFFFFFF, 0x00FFFFFF, 0x1EFFFFFF, 0x00000000, 0x16000000};
    private static final int[] LIQUID_SHEEN_COLORS = {0x08FFFFFF, 0x1EFFFFFF, 0x00FFFFFF, 0x14FFFFFF, 0x00000000, 0x10000000};
    private static final float[] MATERIAL_SHEEN_STOPS = {0f, .28f, .58f, 1f};
    private static final int[] MATERIAL_SHEEN_COLORS_SAMPLE = {0x26FFFFFF, 0x08FFFFFF, 0x00FFFFFF, 0x18000000};
    private static final int[] MATERIAL_SHEEN_COLORS = {0x16FFFFFF, 0x05FFFFFF, 0x00FFFFFF, 0x0E000000};

    private static final ThreadLocal<GlassMaterial> LOCAL = new ThreadLocal<>();
    private static volatile Bitmap sharedGrainBitmap;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint sheenPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint grainPaint = new Paint();
    private final Matrix scale = new Matrix();
    private final Shader[] tiles = new Shader[STYLE_LIQUID + 1];
    private Bitmap grainBitmap;
    private BitmapShader grainShader;
    private int lastStyle = -1, lastWidth, lastHeight;

    private GlassMaterial() {}

    private static GlassMaterial local() {
        GlassMaterial material = LOCAL.get();
        if (material == null) {
            material = new GlassMaterial();
            LOCAL.set(material);
        }
        return material;
    }

    /** Shared 64x64 deterministic ordered-dither grain tile for anti-banding across glass and live backdrops. */
    public static Bitmap ditherGrain() {
        Bitmap existing = sharedGrainBitmap;
        if (existing != null && !existing.isRecycled()) return existing;
        synchronized (GlassMaterial.class) {
            existing = sharedGrainBitmap;
            if (existing != null && !existing.isRecycled()) return existing;
            int[] pixels = GlassPattern.ditherGrainPixels();
            Bitmap created = Bitmap.createBitmap(pixels, GlassPattern.GRAIN_SIZE, GlassPattern.GRAIN_SIZE, Bitmap.Config.ARGB_8888);
            sharedGrainBitmap = created;
            return created;
        }
    }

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
        GlassMaterial material = local();
        material.configure(w, h, style);
        if (material.paint.getShader() != null) {
            canvas.drawRect(0, 0, w, h, material.paint);
        }
        if (material.sheenPaint.getShader() != null) {
            canvas.drawRect(0, 0, w, h, material.sheenPaint);
        }
        if (style == STYLE_LIGHT || style == STYLE_LIQUID) {
            material.drawGrain(canvas, w, h);
        }
    }

    static void drawDitherGrain(Canvas canvas, int w, int h) {
        if (canvas == null || w <= 0 || h <= 0) return;
        local().drawGrain(canvas, w, h);
    }

    private void drawGrain(Canvas canvas, int w, int h) {
        Bitmap grain = ditherGrain();
        if (grainShader == null || grainBitmap != grain) {
            grainBitmap = grain;
            grainShader = new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            grainPaint.setShader(grainShader);
        }
        canvas.drawRect(0, 0, w, h, grainPaint);
    }

    private void configure(int w, int h, int style) {
        if (w == lastWidth && h == lastHeight && style == lastStyle) return;
        if (style == STYLE_LIGHT) {
            paint.setShader(createLightRadialShader(w, h, false));
            sheenPaint.setShader(createLightSheenShader(w, h, false));
        } else {
            GlassPattern pattern = pattern(style);
            if (pattern == null) {
                paint.setShader(null);
                sheenPaint.setShader(null);
                lastStyle = -1;
                return;
            }
            int tileSize = pattern.tileSize();
            if (tiles[style] == null) {
                Bitmap tile = Bitmap.createBitmap(pattern.tile(tileSize), tileSize, tileSize, Bitmap.Config.ARGB_8888);
                tiles[style] = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            }
            float factor = pattern.period(w, h) / tileSize;
            scale.setScale(factor, factor);
            tiles[style].setLocalMatrix(scale);
            paint.setShader(tiles[style]);
            sheenPaint.setShader(createMaterialSheenShader(w, h, style, false));
        }
        lastWidth = w;
        lastHeight = h;
        lastStyle = style;
    }

    private static Shader createLightRadialShader(int w, int h, boolean sample) {
        return new RadialGradient(w * .72f, h * .24f, Math.max(w, h) * .78f,
                sample ? LIGHT_RADIAL_COLORS_SAMPLE : LIGHT_RADIAL_COLORS,
                LIGHT_RADIAL_STOPS, Shader.TileMode.CLAMP);
    }

    private static Shader createLightSheenShader(int w, int h, boolean sample) {
        return new LinearGradient(0, 0, w, h,
                sample ? LIGHT_SHEEN_COLORS_SAMPLE : LIGHT_SHEEN_COLORS,
                LIGHT_SHEEN_STOPS, Shader.TileMode.CLAMP);
    }

    private static Shader createMaterialSheenShader(int w, int h, int style, boolean sample) {
        if (style == STYLE_LIQUID) {
            return new LinearGradient(0, h * .1f, w, h * .92f,
                    sample ? LIQUID_SHEEN_COLORS_SAMPLE : LIQUID_SHEEN_COLORS,
                    LIQUID_SHEEN_STOPS, Shader.TileMode.CLAMP);
        }
        return new LinearGradient(0, 0, w, h,
                sample ? MATERIAL_SHEEN_COLORS_SAMPLE : MATERIAL_SHEEN_COLORS,
                MATERIAL_SHEEN_STOPS, Shader.TileMode.CLAMP);
    }

    // The picker shows a sharp, untinted sample of each material, independent of slider values.
    static void styleSample(Bitmap bitmap, int style) {
        if (style == STYLE_NORMAL || !isWritableBitmap(bitmap)) return;
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        if (style == STYLE_LIGHT) {
            Canvas canvas = new Canvas(bitmap);
            GlassMaterial material = local();
            material.paint.setShader(createLightRadialShader(w, h, true));
            canvas.drawRect(0, 0, w, h, material.paint);
            material.sheenPaint.setShader(createLightSheenShader(w, h, true));
            canvas.drawRect(0, 0, w, h, material.sheenPaint);
            material.drawGrain(canvas, w, h);
            material.lastStyle = -1;
            return;
        }

        if (pattern(style) != null) {
            new Refraction(w, h, style, true).apply(bitmap);
            Canvas canvas = new Canvas(bitmap);
            GlassMaterial material = local();
            material.sheenPaint.setShader(createMaterialSheenShader(w, h, style, true));
            canvas.drawRect(0, 0, w, h, material.sheenPaint);
            material.drawGrain(canvas, w, h);
            material.lastStyle = -1;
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
                    int dyY = dy[y];
                    if (liquid) {
                        for (int x = 0; x < w; x++) {
                            int dxX = dx[x];
                            int sx = Math.max(0, Math.min(w - 1, x + dyY + (dxX >> 1)));
                            int sy = Math.max(0, Math.min(h - 1, y + dxX));
                            int pixel = src[sy * w + sx];
                            band[i++] = sample ? compositeShade(pixel, pattern.sampleShade(x, y, dxX, dyY)) : pixel;
                        }
                    } else {
                        int sy = Math.max(0, Math.min(h - 1, y + dyY));
                        int srcRow = sy * w;
                        for (int x = 0; x < w; x++) {
                            int dxX = dx[x];
                            int sx = Math.max(0, Math.min(w - 1, x + dxX));
                            int pixel = src[srcRow + sx];
                            band[i++] = sample ? compositeShade(pixel, pattern.sampleShade(x, y, dxX, dyY)) : pixel;
                        }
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

    // Alpha-composite pure white/black highlights so colors never clip or hue-shift.
    private static int compositeShade(int color, int shade) {
        if (shade == 0) {
            return color;
        }
        int alpha = Math.min(255, Math.abs(shade));
        int inv = 255 - alpha;
        int a = (color >>> 24) & 0xFF;
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;
        if (shade > 0) {
            r = (r * inv + 255 * alpha + 127) / 255;
            g = (g * inv + 255 * alpha + 127) / 255;
            b = (b * inv + 255 * alpha + 127) / 255;
        } else {
            r = (r * inv + 127) / 255;
            g = (g * inv + 127) / 255;
            b = (b * inv + 127) / 255;
        }
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
