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
        // Match GlassPattern in the worker path, with smoothed rib seams and bounded optical dispersion.
        private static final String CODE = """
                uniform shader wallpaper;
                uniform float2 bounds;
                uniform float period;
                uniform float2 bend;
                half4 main(float2 p) {
                    float2 shift;
                    if (bend.x == 0.0) {
                        float v = .03125 * cos(6.2831853 * p.x / (.42 * period));
                        shift = period * float2(.036 * sin(6.2831853 * p.y / (.28 * period)) + .5 * v, v);
                    } else {
                        float2 cell = fract(p / period);
                        float edgeX = smoothstep(0.0, 0.04, cell.x) * smoothstep(0.0, 0.04, 1.0 - cell.x);
                        float edgeY = bend.y > 0.0
                                ? smoothstep(0.0, 0.04, cell.y) * smoothstep(0.0, 0.04, 1.0 - cell.y)
                                : 1.0;
                        shift = (cell - .5) * period * float2(bend.x * edgeX, bend.y * edgeY);
                    }
                    float2 lo = float2(.5);
                    float2 hi = max(lo, bounds - .5);
                    float dispScale = bend.x == 0.0 ? 0.14 : 0.075;
                    float2 disp = shift * dispScale;
                    float dispLen = length(disp);
                    float maxDisp = min(2.6, period * 0.055);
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
        private GlassMaterial.Refraction refraction;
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
                                    ? new GlassMaterial.Refraction(w, h, rendering.style) : null;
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
