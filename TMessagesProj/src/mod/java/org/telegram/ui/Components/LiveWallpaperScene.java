package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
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

    private final OrbitalScene orbitalScene = new OrbitalScene();
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int tintWidth, tintHeight, lastTintPct, lastTintColor;
    private final Paint meteorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    LiveWallpaperScene() {
        meteorPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    void prepare(Runnable invalidate) {
        if (MainScreenBackground.isOrbitalScene(source)) orbitalScene.prepare(source, invalidate);
    }

    void prepareOnWorker() {
        if (MainScreenBackground.isOrbitalScene(source)) orbitalScene.prepareOnWorker(source);
    }

    void release() {
        orbitalScene.release();
        tintPaint.setShader(null);
        meteorPaint.setShader(null);
        tintWidth = tintHeight = 0;
    }

    void draw(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) return;
        canvas.save();
        if (zoom) canvas.scale(1.14f, 1.14f, width * .5f, height * .5f);
        orbitalScene.draw(canvas, width, height, source, timeSec, parallaxX, parallaxY);
        drawMeteor(canvas, width, height);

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
