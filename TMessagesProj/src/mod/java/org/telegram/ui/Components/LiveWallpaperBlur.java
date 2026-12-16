package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DispatchQueue2;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

/** Reuses a small GPU layer, or one outstanding software frame on older devices. */
final class LiveWallpaperBlur {
    private int width, height, step;
    private float chatRadius;
    private WallpaperBlurGeometry geometry;
    private Hardware hardware;
    private Software software;

    void draw(Canvas canvas, int w, int h, int source, int blurStep, boolean zoom, float radius,
              LiveWallpaperRenderer renderer, LiveWallpaperScene scene, boolean moving, Runnable onReady) {
        if (width != w || height != h || step != blurStep || chatRadius != radius) {
            width = w;
            height = h;
            step = blurStep;
            chatRadius = radius;
            geometry = new WallpaperBlurGeometry(w, h, step, radius);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
            if (hardware == null) hardware = new Hardware();
            renderer.snapshot(scene, source, zoom);
            scene.prepare(onReady);
            hardware.draw(canvas, w, h, geometry, scene);
        } else {
            if (software == null) software = new Software();
            software.draw(canvas, w, h, geometry, renderer, source, zoom, moving, onReady);
        }
    }

    void release() {
        if (software != null) software.released = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hardware != null) {
            hardware.layer.discardDisplayList();
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static final class Hardware {
        final RenderNode layer = new RenderNode("Live wallpaper blur");
        private WallpaperBlurGeometry applied;

        void draw(Canvas canvas, int w, int h, WallpaperBlurGeometry size, LiveWallpaperScene scene) {
            if (applied != size) {
                layer.setPosition(0, 0, size.width, size.height);
                layer.setRenderEffect(RenderEffect.createBlurEffect(
                        size.effectRadius, size.effectRadius, Shader.TileMode.CLAMP));
                applied = size;
            }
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

    private static final class Software implements Runnable {
        private static final DispatchQueue2 queue = new DispatchQueue2(
                "wallpaperBlur", true, Process.THREAD_PRIORITY_BACKGROUND);
        private final LiveWallpaperScene scene = new LiveWallpaperScene();
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect bounds = new Rect();
        private final Runnable publish = this::publish;
        private volatile boolean released;
        private Runnable onReady;
        private Bitmap front, back;
        private Canvas target;
        private WallpaperBlurGeometry requested, rendering;
        private int source;
        private boolean zoom;
        private boolean inFlight, refresh;
        private long lastRequest;

        void draw(Canvas canvas, int w, int h, WallpaperBlurGeometry size, LiveWallpaperRenderer renderer,
                  int source, boolean zoom, boolean moving, Runnable onReady) {
            this.onReady = onReady;
            if (this.source != source || requested != size || this.zoom != zoom) {
                if (this.source != source || requested != null
                        && (requested.width > requested.height) != (size.width > size.height)) {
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

        // The worker exclusively owns the scene and back buffer until publish() on the UI thread.
        @Override
        public void run() {
            if (released) return;
            try {
                scene.prepareOnWorker();
                if (released) return;
                int w = rendering.width, h = rendering.height;
                if (back == null || back.getWidth() != w || back.getHeight() != h) {
                    back = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                }
                if (target == null) target = new Canvas();
                target.setBitmap(back);
                scene.draw(target, w, h);
                target.setBitmap(null);
                Utilities.stackBlurBitmap(back, rendering.stackRadius);
            } catch (RuntimeException e) {
                FileLog.e(e);
                target = null;
                back = null;
            }
            AndroidUtilities.runOnUIThread(publish);
        }

        private void publish() {
            if (released) return;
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
