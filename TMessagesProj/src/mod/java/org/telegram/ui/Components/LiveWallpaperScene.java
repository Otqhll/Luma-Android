package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.Components.orbit.OrbitalScene;

/** One painter per drawing thread. Only the input values are copied at frame boundaries. */
final class LiveWallpaperScene {
    int source;
    boolean zoom;
    float timeSec, parallaxX, parallaxY, swipeEnergy, streakX, streakY;
    float meteorProgress, meteorStartX, meteorStartY, meteorDirX, meteorDirY;
    int tintPct, tintColor;
    Bitmap apkArtworkBitmap;

    private final OrbitalScene orbitalScene = new OrbitalScene();
    private final Winter3DScene winter3DScene = new Winter3DScene();
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int tintWidth, tintHeight, lastTintPct, lastTintColor;
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meteorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();

    private static final int STAR_COUNT = 84;
    private static final float[] LAYER_PARALLAX = {.32f, .78f, 1.48f};
    private static final float[] LAYER_RADIUS = {1.05f, 1.65f, 2.4f};
    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final int[] starLayer = new int[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];

    LiveWallpaperScene() {
        int seed = 0x4E81C3A5;
        for (int i = 0; i < STAR_COUNT; i++) {
            seed = seed * 1103515245 + 12345;
            starX[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
            seed = seed * 1103515245 + 12345;
            starY[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
            starLayer[i] = i % 3;
            seed = seed * 1103515245 + 12345;
            starPhase[i] = (((seed >>> 16) & 0x7FFF) / 32767f) * 6.28318f;
        }
        meteorPaint.setStrokeCap(Paint.Cap.ROUND);
        starPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    void prepare(Runnable invalidate) {
        if (MainScreenBackground.isOrbitalScene(source)) orbitalScene.prepare(source, invalidate);
        else if (MainScreenBackground.isWinter3DScene(source)) winter3DScene.prepare(source, invalidate);
    }

    void prepareOnWorker() {
        if (MainScreenBackground.isOrbitalScene(source)) orbitalScene.prepareOnWorker(source);
        else if (MainScreenBackground.isWinter3DScene(source)) winter3DScene.prepareOnWorker(source);
    }

    void release() {
        orbitalScene.release();
        winter3DScene.release();
        apkArtworkBitmap = null;
    }

    void draw(Canvas canvas, int width, int height) {
        canvas.save();
        if (zoom) canvas.scale(1.14f, 1.14f, width * .5f, height * .5f);
        if (source == MainScreenBackground.SOURCE_LIVE_APK_ART) {
            drawLiveApkArt(canvas, width, height);
        } else if (MainScreenBackground.isWinter3DScene(source)) {
            winter3DScene.draw(canvas, width, height, source, timeSec, parallaxX, parallaxY);
        } else {
            orbitalScene.draw(canvas, width, height, source, timeSec, parallaxX, parallaxY);
        }
        if (!MainScreenBackground.isWinter3DScene(source)) {
            drawMeteor(canvas, width, height);
        }

        if (tintPct > 0) {
            if (tintWidth != width || tintHeight != height || lastTintPct != tintPct || lastTintColor != tintColor) {
                tintWidth = width;
                tintHeight = height;
                lastTintPct = tintPct;
                lastTintColor = tintColor;
                tintPaint.setShader(new LinearGradient(0, 0, width * .4f, height,
                        ColorUtils.setAlphaComponent(tintColor, Math.min(175, Math.round(tintPct * 1.95f))),
                        ColorUtils.setAlphaComponent(tintColor, Math.min(125, Math.round(tintPct * 1.10f))),
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, width, height, tintPaint);
        }
        canvas.restore();
    }

    private void drawLiveApkArt(Canvas canvas, int w, int h) {
        if (apkArtworkBitmap != null && !apkArtworkBitmap.isRecycled()) {
            float breathe = 1.16f + 0.035f * (float) Math.sin(timeSec * 0.45f) + swipeEnergy * 0.04f;
            float bw = apkArtworkBitmap.getWidth();
            float bh = apkArtworkBitmap.getHeight();
            float scale = Math.max(w / bw, h / bh) * breathe;
            float drawW = bw * scale;
            float drawH = bh * scale;
            float shiftX = -parallaxX * Math.min(w * 0.09f, (drawW - w) * 0.45f);
            float shiftY = -parallaxY * Math.min(h * 0.07f, (drawH - h) * 0.45f);
            float left = (w - drawW) * 0.5f + shiftX;
            float top = (h - drawH) * 0.5f + shiftY;
            srcRect.set(0, 0, apkArtworkBitmap.getWidth(), apkArtworkBitmap.getHeight());
            dstRect.set(left, top, left + drawW, top + drawH);
            canvas.save();
            canvas.rotate(parallaxX * 1.6f, w * 0.5f, h * 0.5f);
            canvas.drawBitmap(apkArtworkBitmap, srcRect, dstRect, bmpPaint);
            canvas.restore();

            float sweepX = w * (0.5f + 0.42f * (float) Math.sin(timeSec * 0.38f + parallaxX * 1.3f));
            float sweepY = h * (0.36f + 0.14f * (float) Math.cos(timeSec * 0.31f + parallaxY * 1.3f));
            if (orbPaint.getShader() == null) {
                orbPaint.setShader(new RadialGradient(0f, 0f, 1f,
                        new int[]{0x2CFFFFFF, 0x1488C6FF, 0x00000000},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            }
            // Transform the canvas, not the shader: keep the same native gradient across frames.
            final float radius = Math.max(w, h) * .52f;
            final int glow = canvas.save();
            canvas.translate(sweepX, sweepY);
            canvas.scale(radius, radius);
            canvas.drawRect(-sweepX / radius, -sweepY / radius,
                    (w - sweepX) / radius, (h - sweepY) / radius, orbPaint);
            canvas.restoreToCount(glow);

            drawStarfield(canvas, w, h, parallaxX * w * 0.15f, parallaxY * h * 0.12f);
        } else {
            canvas.drawColor(0xff060914);
        }
    }

    private void drawStarfield(Canvas canvas, int w, int h, float px, float py) {
        float density = Math.max(1f, w / 360f);
        float streakX = this.streakX * w;
        float streakY = this.streakY * h;
        boolean drawStreaks = Math.abs(streakX) > 2.2f || Math.abs(streakY) > 2.2f;

        for (int i = 0; i < STAR_COUNT; i++) {
            int layer = starLayer[i];
            float mul = LAYER_PARALLAX[layer];
            float sx = ((starX[i] * w - px * mul + w * 8f) % w);
            float sy = ((starY[i] * h - py * mul + h * 8f) % h);
            float twinkle = 0.55f + 0.45f * (float) Math.sin(timeSec * (1.8f + layer * 0.7f) + starPhase[i]);
            int alpha = Math.max(24, Math.min(245, Math.round((105 + layer * 50) * twinkle)));
            starPaint.setColor((alpha << 24) | (layer == 2 ? 0xE6F2FF : 0xFFFFFF));
            float r = LAYER_RADIUS[layer] * density;
            if (drawStreaks && layer >= 1) {
                starPaint.setStrokeWidth(r * 1.45f);
                canvas.drawLine(sx, sy, sx - streakX * mul, sy - streakY * mul, starPaint);
            } else {
                canvas.drawCircle(sx, sy, r, starPaint);
            }
        }
    }

    private void drawMeteor(Canvas canvas, int w, int h) {
        if (meteorProgress > 0.02f) {
            float density = Math.max(1f, w / 360f);
            float p = 1f - meteorProgress;
            float headX = w * meteorStartX + meteorDirX * p * w * 0.72f;
            float headY = h * meteorStartY + p * h * meteorDirY;
            float tailX = headX - meteorDirX * w * 0.20f;
            float tailY = headY - h * meteorDirY * 0.28f;
            int ma = Math.round(230 * (float) Math.sin(meteorProgress * Math.PI));
            meteorPaint.setStrokeWidth(2.6f * density);
            meteorPaint.setShader(new LinearGradient(tailX, tailY, headX, headY,
                    0x00FFFFFF, ColorUtils.setAlphaComponent(0xFFE0F2FE, Math.max(0, Math.min(255, ma))),
                    Shader.TileMode.CLAMP));
            canvas.drawLine(tailX, tailY, headX, headY, meteorPaint);
        }
    }
}
