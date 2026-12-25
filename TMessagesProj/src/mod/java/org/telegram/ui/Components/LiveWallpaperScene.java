package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.Components.orbit.OrbitalScene;

/** One painter per drawing thread. Only the input values are copied at frame boundaries. */
final class LiveWallpaperScene {
    int source;
    boolean zoom;
    float timeSec, parallaxX, parallaxY, swipeEnergy, chromaShift;
    float meteorProgress, meteorStartX, meteorStartY, meteorDirX, meteorDirY;
    int tintPct, tintColor;

    private final OrbitalScene orbitalScene = new OrbitalScene();
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int tintWidth, tintHeight, lastTintPct, lastTintColor;

    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chromaticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meteorGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meteorCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meteorHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meteorGlintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix meteorMatrix = new Matrix();
    private Shader meteorGlowShader;
    private Shader meteorCoreShader;
    private Shader meteorHeadShader;
    private Shader vignetteShader;
    private Shader chromaticShader;
    private Shader specularShader;
    private int lastSpecColor;

    LiveWallpaperScene() {
        meteorGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        meteorCorePaint.setStrokeCap(Paint.Cap.ROUND);
        meteorGlintPaint.setStyle(Paint.Style.STROKE);
        meteorGlintPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private void ensureShaders() {
        if (vignetteShader == null) {
            vignetteShader = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x00000000, 0x00000000, 0x1c02040a, 0x4202040a},
                    new float[]{0f, 0.50f, 0.80f, 1f}, Shader.TileMode.CLAMP);
            vignettePaint.setShader(vignetteShader);
        }
        if (chromaticShader == null) {
            chromaticShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x2278c8ff, 0x0d64b4ff, 0x00000000, 0x0dffcb8c, 0x24ffce96},
                    new float[]{0f, 0.23f, 0.50f, 0.77f, 1f}, Shader.TileMode.CLAMP);
            chromaticPaint.setShader(chromaticShader);
        }
        if (meteorGlowShader == null) {
            meteorGlowShader = new LinearGradient(0f, 0f, 1f, 0f,
                    new int[]{0x007dd3fc, 0x3a7dd3fc, 0x99bae6fd, 0xd8f0f9ff},
                    new float[]{0f, 0.35f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            meteorCoreShader = new LinearGradient(0f, 0f, 1f, 0f,
                    new int[]{0x00ffffff, 0x26e0f2fe, 0xc8f0f9ff, 0xffffffff},
                    new float[]{0f, 0.48f, 0.84f, 1f}, Shader.TileMode.CLAMP);
            meteorHeadShader = new RadialGradient(0f, 0f, 1f,
                    new int[]{0xffffffff, 0xc8e0f2fe, 0x447dd3fc, 0x007dd3fc},
                    new float[]{0f, 0.24f, 0.58f, 1f}, Shader.TileMode.CLAMP);
            meteorGlowPaint.setShader(meteorGlowShader);
            meteorCorePaint.setShader(meteorCoreShader);
            meteorHeadPaint.setShader(meteorHeadShader);
        }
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
        tintWidth = tintHeight = 0;
        specularPaint.setShader(null);
        specularShader = null;
        lastSpecColor = 0;
    }

    void draw(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) return;
        ensureShaders();
        canvas.save();
        if (zoom) canvas.scale(1.14f, 1.14f, width * .5f, height * .5f);
        orbitalScene.draw(canvas, width, height, source, timeSec, parallaxX, parallaxY);
        drawMeteor(canvas, width, height);
        canvas.restore();

        // Elliptical photographic corner vignette hugging all four corners symmetrically.
        float energy = (Float.isNaN(swipeEnergy) || Float.isInfinite(swipeEnergy)) ? 0f : Math.max(0f, Math.min(1f, swipeEnergy));
        vignettePaint.setAlpha(Math.round(255f * (0.86f - 0.14f * energy)));
        canvas.save();
        canvas.translate(width * .5f, height * .49f);
        canvas.scale(Math.max(1f, width * .78f), Math.max(1f, height * .74f));
        canvas.drawCircle(0f, 0f, 1f, vignettePaint);
        canvas.restore();

        // Swipe-energy specular lift: zero overdraw and pure blacks at rest.
        if (energy > 0.005f) {
            int specBase = tintPct > 0
                    ? ColorUtils.blendARGB(0xffe0f2fe, tintColor, 0.35f)
                    : 0xffe0f2fe;
            if (specularShader == null || lastSpecColor != specBase) {
                lastSpecColor = specBase;
                specularShader = new RadialGradient(0f, 0f, 1f,
                        new int[]{
                                ColorUtils.setAlphaComponent(0xffffffff, 22),
                                ColorUtils.setAlphaComponent(specBase, 14),
                                ColorUtils.setAlphaComponent(specBase, 0)
                        },
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                specularPaint.setShader(specularShader);
            }
            float lift = energy * energy * (3f - 2f * energy);
            float px = (Float.isNaN(parallaxX) || Float.isInfinite(parallaxX)) ? 0f : Math.max(-1f, Math.min(1f, parallaxX));
            float py = (Float.isNaN(parallaxY) || Float.isInfinite(parallaxY)) ? 0f : Math.max(-1f, Math.min(1f, parallaxY));
            specularPaint.setAlpha(Math.round(255f * lift));
            float specR = Math.max(width, height) * (0.62f + 0.16f * lift);
            canvas.save();
            canvas.translate(width * (0.5f + px * 0.20f), height * (0.36f + py * 0.14f));
            canvas.scale(specR, specR * 0.92f);
            canvas.drawCircle(0f, 0f, 1f, specularPaint);
            canvas.restore();
        }

        // Delicate warm/cool edge chromatic parallax during sustained horizontal swipe (zero overdraw at rest).
        float chroma = (Float.isNaN(chromaShift) || Float.isInfinite(chromaShift))
                ? 0f : Math.max(-1f, Math.min(1f, chromaShift));
        float chromaMag = Math.abs(chroma);
        if (chromaMag > 0.01f) {
            float curve = chromaMag * chromaMag * (3f - 2f * chromaMag);
            if (tintPct > 0) curve *= Math.max(0.42f, 1f - tintPct * 0.006f);
            chromaticPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * curve))));
            canvas.save();
            canvas.translate(width * 0.5f, 0f);
            canvas.scale(chroma >= 0f ? width * 0.5f : -width * 0.5f, 1f);
            canvas.drawRect(-1f, 0f, 1f, height, chromaticPaint);
            canvas.restore();
        }

        if (tintPct > 0) {
            if (tintWidth != width || tintHeight != height || lastTintPct != tintPct || lastTintColor != tintColor) {
                tintWidth = width;
                tintHeight = height;
                lastTintPct = tintPct;
                lastTintColor = tintColor;
                int topAlpha = Math.min(172, Math.round(tintPct * 1.92f));
                int midAlpha = Math.min(118, Math.round(tintPct * 1.18f));
                int botAlpha = Math.min(150, Math.round(tintPct * 1.56f));
                tintPaint.setShader(new LinearGradient(0, 0, width * .38f, height,
                        new int[]{
                                ColorUtils.setAlphaComponent(tintColor, topAlpha),
                                ColorUtils.setAlphaComponent(tintColor, midAlpha),
                                ColorUtils.setAlphaComponent(tintColor, botAlpha)
                        },
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, width, height, tintPaint);
        }
    }

    private void drawMeteor(Canvas canvas, int w, int h) {
        if (Float.isNaN(meteorProgress) || Float.isInfinite(meteorProgress) || meteorProgress <= 0.005f) return;
        float density = Math.max(1f, w / 360f);
        float p = 1f - meteorProgress;
        float headX = w * meteorStartX + meteorDirX * p * w * 0.72f;
        float headY = h * meteorStartY + p * h * meteorDirY;
        float tailX = headX - meteorDirX * w * (0.72f * 0.30f);
        float tailY = headY - h * meteorDirY * 0.30f;
        float dx = headX - tailX;
        float dy = headY - tailY;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1f) return;

        float fade = (float) Math.sin(Math.max(0f, Math.min(1f, meteorProgress)) * Math.PI);
        int glowAlpha = Math.max(0, Math.min(255, Math.round(185f * fade)));
        int coreAlpha = Math.max(0, Math.min(255, Math.round(245f * fade)));

        meteorMatrix.setScale(len, 1f);
        meteorGlowShader.setLocalMatrix(meteorMatrix);
        meteorCoreShader.setLocalMatrix(meteorMatrix);

        float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));
        canvas.save();
        canvas.translate(tailX, tailY);
        canvas.rotate(angleDeg);

        // Wide atmospheric cyan-indigo trail glow
        meteorGlowPaint.setStrokeWidth(6.6f * density);
        meteorGlowPaint.setAlpha(glowAlpha);
        canvas.drawLine(0f, 0f, len, 0f, meteorGlowPaint);

        // Razor-crisp white-hot core streak
        meteorCorePaint.setStrokeWidth(1.9f * density);
        meteorCorePaint.setAlpha(coreAlpha);
        canvas.drawLine(len * 0.16f, 0f, len, 0f, meteorCorePaint);
        canvas.restore();

        // Radiant comet head flare + subtle cross-glint peak
        float headR = (6.8f + 2.4f * fade) * density;
        canvas.save();
        canvas.translate(headX, headY);
        canvas.scale(headR, headR);
        meteorHeadPaint.setAlpha(coreAlpha);
        canvas.drawCircle(0f, 0f, 1f, meteorHeadPaint);
        canvas.restore();
        if (fade > 0.35f) {
            float g = Math.min(1f, (fade - 0.35f) / 0.65f);
            float glint = g * g * (3f - 2f * g);
            float arm = (4.8f + 6.8f * glint) * density;
            meteorGlintPaint.setColor(ColorUtils.setAlphaComponent(0xffbae6fd, Math.round(68f * glint)));
            meteorGlintPaint.setStrokeWidth(Math.max(1.2f, 2.4f * density));
            canvas.drawLine(headX - arm, headY, headX + arm, headY, meteorGlintPaint);
            canvas.drawLine(headX, headY - arm, headX, headY + arm, meteorGlintPaint);
            meteorGlintPaint.setColor(ColorUtils.setAlphaComponent(0xfff0f9ff, Math.round(182f * glint)));
            meteorGlintPaint.setStrokeWidth(Math.max(0.8f, 1.05f * density));
            canvas.drawLine(headX - arm, headY, headX + arm, headY, meteorGlintPaint);
            canvas.drawLine(headX, headY - arm, headX, headY + arm, meteorGlintPaint);
            float diag = arm * 0.42f;
            meteorGlintPaint.setColor(ColorUtils.setAlphaComponent(0xffe0f2fe, Math.round(110f * glint)));
            meteorGlintPaint.setStrokeWidth(Math.max(0.7f, 0.8f * density));
            canvas.drawLine(headX - diag, headY - diag, headX + diag, headY + diag, meteorGlintPaint);
            canvas.drawLine(headX - diag, headY + diag, headX + diag, headY - diag, meteorGlintPaint);
        }
    }
}
