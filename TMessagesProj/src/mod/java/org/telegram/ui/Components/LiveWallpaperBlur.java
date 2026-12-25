package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DispatchQueue2;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.GlassMaterial;
import org.telegram.messenger.forkgram.MainScreenBackground;

/** Reuses a small GPU layer, or one outstanding software frame on older devices. */
final class LiveWallpaperBlur {
    private int width, height, step;
    private boolean shaderUnavailable;
    private float chatRadius;
    private WallpaperBlurGeometry geometry;
    private Hardware hardware;
    private Software software;

    void draw(Canvas canvas, int w, int h, int source, int blurStep, int style, boolean zoom, float radius,
              LiveWallpaperRenderer renderer, LiveWallpaperScene scene, boolean moving, Runnable onReady) {
        if (w <= 0 || h <= 0) return;
        float safeRadius = (Float.isNaN(radius) || Float.isInfinite(radius)) ? 0f : Math.max(0f, radius);
        if (geometry == null || width != w || height != h || step != blurStep || chatRadius != safeRadius || geometry.style != style) {
            width = w;
            height = h;
            step = blurStep;
            chatRadius = safeRadius;
            geometry = new WallpaperBlurGeometry(w, h, step, safeRadius, style);
        }
        boolean refraction = GlassMaterial.refracts(style);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()
                && (!refraction || Build.VERSION.SDK_INT >= 33 && !shaderUnavailable)) {
            if (hardware == null) hardware = new Hardware();
            if (hardware.configure(geometry)) {
                renderer.snapshot(scene, source, zoom);
                scene.prepare(onReady);
                hardware.draw(canvas, w, h, geometry, scene);
                return;
            }
            shaderUnavailable = true;
        }
        if (software == null) software = new Software();
        software.draw(canvas, w, h, geometry, renderer, source, zoom, moving, onReady);
    }

    void release() {
        if (software != null) software.release();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hardware != null) {
            hardware.layer.discardDisplayList();
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static final class Hardware {
        final RenderNode layer = new RenderNode("Live wallpaper blur");
        private WallpaperBlurGeometry applied;

        boolean configure(WallpaperBlurGeometry size) {
            if (applied == size) return true;
            RenderEffect effect = size.effectRadius == 0 ? null : RenderEffect.createBlurEffect(
                    size.effectRadius, size.effectRadius, Shader.TileMode.CLAMP);
            if (GlassMaterial.refracts(size.style) && Build.VERSION.SDK_INT >= 33) {
                try {
                    RenderEffect glass = Lens.effect(size);
                    effect = effect == null ? glass : RenderEffect.createChainEffect(glass, effect);
                } catch (IllegalArgumentException | IllegalStateException ex) {
                    FileLog.e(ex);
                    return false;
                }
            }
            layer.setPosition(0, 0, size.width, size.height);
            layer.setClipToBounds(true);
            layer.setRenderEffect(effect);
            applied = size;
            return true;
        }

        void draw(Canvas canvas, int w, int h, WallpaperBlurGeometry size, LiveWallpaperScene scene) {
            Canvas target = layer.beginRecording();
            try {
                scene.draw(target, size.width, size.height);
            } finally {
                layer.endRecording();
            }
            canvas.save();
            canvas.scale((float) w / size.width, (float) h / size.height);
            canvas.drawRenderNode(layer);
            canvas.restore();
        }
    }

    @RequiresApi(33)
    private static final class Lens {
        // Matches SoftwareLens on API 23-30: period-aware seam feather, curved lens profile,
        // 2D corner cushion on Grid panes, and seam-attenuated chromatic dispersion.
        private static final String CODE = """
                uniform shader wallpaper;
                uniform float2 bounds;
                uniform float period;
                uniform float2 bend;
                half4 main(float2 p) {
                    float safePeriod = max(1.0, period);
                    float2 safeBounds = max(float2(1.0), bounds);
                    float2 shift;
                    float dispFade = 1.0;
                    if (bend.x == 0.0) {
                        float angX = 6.2831853 * p.x / (.42 * safePeriod);
                        float angY = 6.2831853 * p.y / (.28 * safePeriod);
                        float waveX = .03125 * cos(angX);
                        float waveY = .036 * sin(angY);
                        float micro = .0085 * sin(angX * 2.0 + angY);
                        shift = safePeriod * float2(waveY + .5 * waveX + micro, waveX - .65 * micro);
                    } else {
                        float2 cell = clamp(fract(p / safePeriod), float2(0.0), float2(1.0));
                        float seam = clamp(1.35 / safePeriod, 0.055, 0.14);
                        float edgeX = smoothstep(0.0, seam, cell.x) * smoothstep(0.0, seam, 1.0 - cell.x);
                        float edgeY = bend.y > 0.0
                                ? smoothstep(0.0, seam, cell.y) * smoothstep(0.0, seam, 1.0 - cell.y)
                                : 1.0;
                        float2 u = cell - 0.5;
                        float2 curved = u * (1.0 - 0.72 * u * u);
                        float maskX = bend.y > 0.0 ? edgeX * mix(0.35, 1.0, edgeY) : edgeX;
                        float maskY = bend.y > 0.0 ? edgeY * mix(0.35, 1.0, edgeX) : 0.0;
                        shift = curved * safePeriod * float2(bend.x * maskX, bend.y * maskY);
                        dispFade = edgeX * edgeY;
                    }
                    float2 lo = float2(.5);
                    float2 hi = safeBounds - .5;
                    float dispScale = bend.x == 0.0 ? 0.14 : 0.075;
                    float2 disp = shift * (dispScale * dispFade);
                    float dispLen = length(disp);
                    float maxDisp = max(0.0, min(2.6, safePeriod * 0.055));
                    if (dispLen > maxDisp) disp *= maxDisp / dispLen;
                    half4 cG = wallpaper.eval(clamp(p + shift, lo, hi));
                    half4 cR = wallpaper.eval(clamp(p + shift + disp, lo, hi));
                    half4 cB = wallpaper.eval(clamp(p + shift - disp, lo, hi));
                    half a = cG.a;
                    half3 rgb = clamp(half3(cR.r, cG.g, cB.b), half3(0.0), half3(a));
                    return half4(rgb, a);
                }
                """;

        static RenderEffect effect(WallpaperBlurGeometry size) {
            RuntimeShader lens = new RuntimeShader(CODE);
            float bw = Math.max(1f, size.width);
            float bh = Math.max(1f, size.height);
            float period = Math.max(1f, GlassMaterial.period(size.style, size.width, size.height));
            lens.setFloatUniform("bounds", bw, bh);
            lens.setFloatUniform("period", period);
            boolean grid = size.style == MainScreenBackground.STYLE_GRID;
            float bend = size.style == MainScreenBackground.STYLE_LIQUID ? 0f : grid ? .48f : .82f;
            lens.setFloatUniform("bend", bend, grid ? bend : 0f);
            return RenderEffect.createRuntimeShaderEffect(lens, "wallpaper");
        }
    }

    /** Software parity for the AGSL Lens shader on API 23-30 (precomputed lookup, zero per-frame allocs). */
    private static final class SoftwareLens {
        private static final double TAU = 6.283185307179586;

        private final int w, h, rows;
        private final boolean liquid, grid;
        private final float period, bendX, bendY, seam, dispScale, maxDisp;
        private final float[] edgeX, edgeY, shiftX, shiftY, waveX, waveY, angX, angY;
        private final int[] src, band;

        SoftwareLens(int width, int height, int style) {
            w = Math.max(1, width);
            h = Math.max(1, height);
            rows = Math.min(32, h);
            liquid = style == MainScreenBackground.STYLE_LIQUID;
            grid = style == MainScreenBackground.STYLE_GRID;
            period = Math.max(1f, GlassMaterial.period(style, w, h));
            bendX = liquid ? 0f : grid ? .48f : .82f;
            bendY = grid ? bendX : 0f;
            seam = Math.max(0.055f, Math.min(0.14f, 1.35f / period));
            dispScale = liquid ? 0.14f : 0.075f;
            maxDisp = Math.min(2.6f, period * 0.055f);

            src = new int[w * h];
            band = new int[w * rows];
            if (liquid) {
                edgeX = edgeY = shiftX = shiftY = null;
                waveX = new float[w];
                waveY = new float[h];
                angX = new float[w];
                angY = new float[h];
                for (int x = 0; x < w; x++) {
                    float ax = (float) (TAU * (x + 0.5) / (0.42 * period));
                    angX[x] = ax;
                    waveX[x] = 0.03125f * (float) Math.cos(ax);
                }
                for (int y = 0; y < h; y++) {
                    float ay = (float) (TAU * (y + 0.5) / (0.28 * period));
                    angY[y] = ay;
                    waveY[y] = 0.036f * (float) Math.sin(ay);
                }
            } else {
                waveX = waveY = angX = angY = null;
                edgeX = new float[w];
                shiftX = new float[w];
                for (int x = 0; x < w; x++) {
                    float p = (x + 0.5f) / period;
                    float cell = p - (float) Math.floor(p);
                    if (cell < 0f) cell = 0f;
                    else if (cell > 1f) cell = 1f;
                    float ex = smoothstep(seam, cell) * smoothstep(seam, 1f - cell);
                    float u = cell - 0.5f;
                    edgeX[x] = ex;
                    shiftX[x] = u * (1f - 0.72f * u * u) * period * bendX * ex;
                }
                if (grid) {
                    edgeY = new float[h];
                    shiftY = new float[h];
                    for (int y = 0; y < h; y++) {
                        float p = (y + 0.5f) / period;
                        float cell = p - (float) Math.floor(p);
                        if (cell < 0f) cell = 0f;
                        else if (cell > 1f) cell = 1f;
                        float ey = smoothstep(seam, cell) * smoothstep(seam, 1f - cell);
                        float u = cell - 0.5f;
                        edgeY[y] = ey;
                        shiftY[y] = u * (1f - 0.72f * u * u) * period * bendY * ey;
                    }
                } else {
                    edgeY = shiftY = null;
                }
            }
        }

        private static float smoothstep(float edge, float x) {
            if (edge <= 0f) return x > 0f ? 1f : 0f;
            float t = Math.max(0f, Math.min(1f, x / edge));
            return t * t * (3f - 2f * t);
        }

        private int sampleHorizontal(int rowOff, float x) {
            float maxX = w - 1;
            float cx = !(x > 0f) ? 0f : (x >= maxX ? maxX : x);
            int x0 = (int) cx;
            int x1 = x0 + 1 < w ? x0 + 1 : x0;
            float fx = cx - x0;
            int c0 = src[rowOff + x0];
            if (x0 == x1 || fx <= 0.001f) return c0;
            int c1 = src[rowOff + x1];
            if (fx >= 0.999f) return c1;
            int a = Math.round(((c0 >>> 24) & 0xFF) + (((c1 >>> 24) & 0xFF) - ((c0 >>> 24) & 0xFF)) * fx);
            int r = Math.round(((c0 >>> 16) & 0xFF) + (((c1 >>> 16) & 0xFF) - ((c0 >>> 16) & 0xFF)) * fx);
            int g = Math.round(((c0 >>> 8) & 0xFF) + (((c1 >>> 8) & 0xFF) - ((c0 >>> 8) & 0xFF)) * fx);
            int b = Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * fx);
            return (a << 24) | (r << 16) | (g << 8) | b;
        }

        private int sampleBilinear(float x, float y) {
            float maxX = w - 1;
            float maxY = h - 1;
            float cx = !(x > 0f) ? 0f : (x >= maxX ? maxX : x);
            float cy = !(y > 0f) ? 0f : (y >= maxY ? maxY : y);
            int x0 = (int) cx;
            int y0 = (int) cy;
            int x1 = x0 + 1 < w ? x0 + 1 : x0;
            int y1 = y0 + 1 < h ? y0 + 1 : y0;
            int r0 = y0 * w;
            int c00 = src[r0 + x0];
            if (x0 == x1 && y0 == y1) return c00;
            float fx = cx - x0;
            float fy = cy - y0;
            if (fx <= 0.001f && fy <= 0.001f) return c00;
            int r1 = y1 * w;
            int c10 = src[r0 + x1];
            int c01 = src[r1 + x0];
            int c11 = src[r1 + x1];
            float invX = 1f - fx;
            float invY = 1f - fy;
            float w00 = invX * invY;
            float w10 = fx * invY;
            float w01 = invX * fy;
            float w11 = fx * fy;
            int a = Math.round(((c00 >>> 24) & 0xFF) * w00 + ((c10 >>> 24) & 0xFF) * w10 + ((c01 >>> 24) & 0xFF) * w01 + ((c11 >>> 24) & 0xFF) * w11);
            int r = Math.round(((c00 >>> 16) & 0xFF) * w00 + ((c10 >>> 16) & 0xFF) * w10 + ((c01 >>> 16) & 0xFF) * w01 + ((c11 >>> 16) & 0xFF) * w11);
            int g = Math.round(((c00 >>> 8) & 0xFF) * w00 + ((c10 >>> 8) & 0xFF) * w10 + ((c01 >>> 8) & 0xFF) * w01 + ((c11 >>> 8) & 0xFF) * w11);
            int b = Math.round((c00 & 0xFF) * w00 + (c10 & 0xFF) * w10 + (c01 & 0xFF) * w01 + (c11 & 0xFF) * w11);
            return (a << 24) | (r << 16) | (g << 8) | b;
        }

        void apply(Bitmap bitmap) {
            if (bitmap == null || bitmap.isRecycled() || !bitmap.isMutable()
                    || bitmap.getWidth() != w || bitmap.getHeight() != h) {
                return;
            }
            bitmap.getPixels(src, 0, w, 0, 0, w, h);
            for (int top = 0; top < h; top += rows) {
                int bandH = Math.min(rows, h - top);
                int out = 0;
                for (int y = top; y < top + bandH; y++) {
                    int rowOff = y * w;
                    if (!liquid && !grid) {
                        for (int x = 0; x < w; x++) {
                            float sx = shiftX[x];
                            float dx = sx * (dispScale * edgeX[x]);
                            if (dx > maxDisp) dx = maxDisp;
                            else if (dx < -maxDisp) dx = -maxDisp;
                            float px = x + sx;
                            int cG = sampleHorizontal(rowOff, px);
                            int a = (cG >>> 24) & 0xFF;
                            int g = (cG >>> 8) & 0xFF;
                            int r = Math.abs(dx) > 0.15f
                                    ? (sampleHorizontal(rowOff, px + dx) >>> 16) & 0xFF
                                    : (cG >>> 16) & 0xFF;
                            int b = Math.abs(dx) > 0.15f
                                    ? sampleHorizontal(rowOff, px - dx) & 0xFF
                                    : cG & 0xFF;
                            if (r > a) r = a;
                            if (g > a) g = a;
                            if (b > a) b = a;
                            band[out++] = (a << 24) | (r << 16) | (g << 8) | b;
                        }
                    } else if (grid) {
                        float ey = edgeY[y];
                        float syBase = shiftY[y];
                        float mxFromY = 0.35f + 0.65f * ey;
                        for (int x = 0; x < w; x++) {
                            float ex = edgeX[x];
                            float sx = shiftX[x] * mxFromY;
                            float sy = syBase * (0.35f + 0.65f * ex);
                            float fade = dispScale * ex * ey;
                            float dx = sx * fade;
                            float dy = sy * fade;
                            float dispLen = (float) Math.hypot(dx, dy);
                            if (dispLen > maxDisp) {
                                float k = maxDisp / dispLen;
                                dx *= k;
                                dy *= k;
                            }
                            float px = x + sx;
                            float py = y + sy;
                            int cG = sampleBilinear(px, py);
                            int a = (cG >>> 24) & 0xFF;
                            int g = (cG >>> 8) & 0xFF;
                            int r, b;
                            if (dispLen > 0.15f) {
                                r = (sampleBilinear(px + dx, py + dy) >>> 16) & 0xFF;
                                b = sampleBilinear(px - dx, py - dy) & 0xFF;
                            } else {
                                r = (cG >>> 16) & 0xFF;
                                b = cG & 0xFF;
                            }
                            if (r > a) r = a;
                            if (g > a) g = a;
                            if (b > a) b = a;
                            band[out++] = (a << 24) | (r << 16) | (g << 8) | b;
                        }
                    } else {
                        float wy = waveY[y];
                        float ay = angY[y];
                        for (int x = 0; x < w; x++) {
                            float wx = waveX[x];
                            float micro = 0.0085f * (float) Math.sin(angX[x] * 2f + ay);
                            float sx = period * (wy + 0.5f * wx + micro);
                            float sy = period * (wx - 0.65f * micro);
                            float dx = sx * dispScale;
                            float dy = sy * dispScale;
                            float dispLen = (float) Math.hypot(dx, dy);
                            if (dispLen > maxDisp) {
                                float k = maxDisp / dispLen;
                                dx *= k;
                                dy *= k;
                            }
                            float px = x + sx;
                            float py = y + sy;
                            int cG = sampleBilinear(px, py);
                            int a = (cG >>> 24) & 0xFF;
                            int g = (cG >>> 8) & 0xFF;
                            int r, b;
                            if (dispLen > 0.15f) {
                                r = (sampleBilinear(px + dx, py + dy) >>> 16) & 0xFF;
                                b = sampleBilinear(px - dx, py - dy) & 0xFF;
                            } else {
                                r = (cG >>> 16) & 0xFF;
                                b = cG & 0xFF;
                            }
                            if (r > a) r = a;
                            if (g > a) g = a;
                            if (b > a) b = a;
                            band[out++] = (a << 24) | (r << 16) | (g << 8) | b;
                        }
                    }
                }
                bitmap.setPixels(band, 0, w, 0, top, w, bandH);
            }
        }
    }

    private static final class Software implements Runnable {
        private static final DispatchQueue2 queue = new DispatchQueue2(
                "wallpaperBlur", true, Process.THREAD_PRIORITY_BACKGROUND);
        private final LiveWallpaperScene scene = new LiveWallpaperScene();
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Rect bounds = new Rect();
        private final Runnable publish = this::publish;
        private volatile boolean released;
        private Runnable onReady;
        private Bitmap front, back;
        private Canvas target;
        private WallpaperBlurGeometry requested, rendering, mapped;
        private SoftwareLens refraction;
        private int source;
        private boolean zoom;
        private boolean inFlight, refresh;
        private long lastRequest;

        void draw(Canvas canvas, int w, int h, WallpaperBlurGeometry size, LiveWallpaperRenderer renderer,
                  int source, boolean zoom, boolean moving, Runnable onReady) {
            this.onReady = onReady;
            if (this.source != source || requested != size || this.zoom != zoom) {
                // A frame from a different material is not a valid preview even when
                // the source and dimensions match (notably Liquid -> Normal).
                if (this.source != source || requested != null && (requested.style != size.style
                        || (requested.width > requested.height) != (size.width > size.height))) {
                    front = null;
                }
                this.source = source;
                this.zoom = zoom;
                requested = size;
                refresh = true;
            }
            long now = SystemClock.uptimeMillis();
            if (!inFlight && (refresh || now - lastRequest >= (moving ? 24 : 32))) {
                inFlight = true;
                lastRequest = now;
                rendering = size;
                renderer.snapshot(scene, source, zoom);
                queue.postRunnable(this);
            }
            if (front == null) {
                canvas.drawColor(0xff060914);
            } else {
                bounds.set(0, 0, w, h);
                canvas.drawBitmap(front, null, bounds, paint);
            }
        }

        void release() {
            released = true;
            onReady = null;
            front = null;
            if (!inFlight) {
                back = null;
                target = null;
                refraction = null;
                mapped = null;
                scene.release();
            }
        }

        // The worker exclusively owns the scene and back buffer until publish() on the UI thread.
        @Override
        public void run() {
            if (!released) {
                try {
                    scene.prepareOnWorker();
                    if (!released) {
                        int w = rendering.width, h = rendering.height;
                        if (back == null || back.getWidth() != w || back.getHeight() != h) {
                            if (back != null && !back.isRecycled()) back.recycle();
                            back = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        }
                        if (target == null) target = new Canvas();
                        target.setBitmap(back);
                        scene.draw(target, w, h);
                        target.setBitmap(null);
                        if (rendering.stackRadius > 0) Utilities.stackBlurBitmap(back, rendering.stackRadius);
                        if (mapped != rendering) {
                            refraction = GlassMaterial.refracts(rendering.style)
                                    ? new SoftwareLens(w, h, rendering.style) : null;
                            mapped = rendering;
                        }
                        if (refraction != null) refraction.apply(back);
                    }
                } catch (RuntimeException e) {
                    FileLog.e(e);
                    target = null;
                    back = null;
                }
            }
            if (released) {
                back = null;
                target = null;
                refraction = null;
                mapped = null;
                scene.release();
            }
            AndroidUtilities.runOnUIThread(publish);
        }

        private void publish() {
            if (released) {
                inFlight = false;
                back = null;
                return;
            }
            inFlight = false;
            if (back == null) return;
            boolean notify = refresh;
            if (requested == rendering && source == scene.source && zoom == scene.zoom) {
                Bitmap previous = front;
                front = back;
                back = previous;
                refresh = false;
            }
            // Normal animation has its own clock. Completion alone must not restart a paused view.
            if (notify && onReady != null) onReady.run();
        }
    }
}
