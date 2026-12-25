package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.messenger.forkgram.GlassMaterial;
import org.telegram.messenger.forkgram.MainScreenBackground;

import java.util.Random;

/** Hosts a live scene, adding scene-matched atmospheric depth, parallax dust, and anti-banding dither. */
public class LiveProceduralBackdropView extends View {

    private static final int MOTE_COUNT = 24;
    private static final int DITHER_ALPHA = 185;

    private final LiveWallpaperRenderer renderer;
    private final Runnable sceneReady = this::invalidate;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint causticPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint motePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ditherPaint = new Paint();
    private final RectF causticOval = new RectF();
    private final Matrix causticMatrix = new Matrix();

    private final float[] moteX = new float[MOTE_COUNT];
    private final float[] moteY = new float[MOTE_COUNT];
    private final float[] moteDepth = new float[MOTE_COUNT];
    private final float[] moteRadius = new float[MOTE_COUNT];
    private final float[] motePhase = new float[MOTE_COUNT];
    private final float[] moteSpeed = new float[MOTE_COUNT];

    private RadialGradient primaryNebula;
    private RadialGradient secondaryNebula;
    private RadialGradient horizonGlow;
    private LinearGradient axisBand;
    private LinearGradient horizonHaze;
    private LinearGradient causticBloomShader;
    private LinearGradient causticCoreShader;
    private Bitmap ditherBitmap;
    private BitmapShader ditherShader;
    private int shaderSource = Integer.MIN_VALUE;
    private int primaryMoteRgb = 0xFFF0D4;
    private int secondaryMoteRgb = 0xA8D2FF;
    private float axisAngleDeg = -24f;
    private float axisOffsetX;
    private float axisOffsetY;
    private float horizonTopRatio = 0.50f;
    private float horizonGlowYRatio = 0.66f;
    private float causticRadiusRatio = 0.48f;
    private float causticSpanDeg = 116f;

    private float smoothedEnergy;
    private long lastEnergyFrameMs;

    private int source = MainScreenBackground.SOURCE_LIVE_SUPER_SATURN;
    private int blurStep = 0;
    private int style = MainScreenBackground.STYLE_NORMAL;
    private boolean zoom = false;
    private boolean animating = true;

    public LiveProceduralBackdropView(@NonNull Context context, @NonNull LiveWallpaperRenderer renderer) {
        super(context);
        this.renderer = renderer;
        causticPaint.setStyle(Paint.Style.STROKE);
        causticPaint.setStrokeCap(Paint.Cap.ROUND);
        motePaint.setStrokeCap(Paint.Cap.ROUND);
        Random rng = new Random(0x5A7B10E3L);
        for (int i = 0; i < MOTE_COUNT; i++) {
            moteX[i] = rng.nextFloat();
            moteY[i] = rng.nextFloat();
            float layer = i < 4 ? 1.0f : i < 12 ? 0.68f : 0.36f;
            moteDepth[i] = layer * (0.85f + rng.nextFloat() * 0.30f);
            moteRadius[i] = (i < 3 ? 1.6f : i < 10 ? 1.05f : 0.65f) + rng.nextFloat() * 0.55f;
            motePhase[i] = i * 2.39996f + rng.nextFloat() * 1.4f;
            moteSpeed[i] = 0.45f + rng.nextFloat() * 0.95f;
        }
    }

    private static float finiteOrZero(float v) {
        return (Float.isNaN(v) || Float.isInfinite(v)) ? 0f : v;
    }

    private static int clampAlpha(float alpha01) {
        return Math.max(0, Math.min(255, Math.round(alpha01 * 255f)));
    }

    private void ensureSceneShaders() {
        Bitmap grain = GlassMaterial.ditherGrain();
        if (ditherShader == null || ditherBitmap != grain) {
            ditherBitmap = grain;
            ditherShader = new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            ditherPaint.setShader(ditherShader);
            ditherPaint.setAlpha(DITHER_ALPHA);
        }
        if (shaderSource == source && primaryNebula != null && secondaryNebula != null
                && horizonGlow != null && axisBand != null && horizonHaze != null
                && causticBloomShader != null && causticCoreShader != null) {
            return;
        }
        shaderSource = source;
        if (source == MainScreenBackground.SOURCE_LIVE_SUPER_MARS) {
            primaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x34F08A55, 0x1BB8492A, 0x085A1F18, 0x00000000},
                    new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP);
            secondaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x268E3B5C, 0x12471A31, 0x00000000},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP);
            axisBand = new LinearGradient(0f, -1f, 0f, 1f,
                    new int[]{0x00000000, 0x12D46A42, 0x20FFC999, 0x0E7B3038, 0x00000000},
                    new float[]{0f, 0.28f, 0.50f, 0.74f, 1f}, Shader.TileMode.CLAMP);
            horizonHaze = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{0x00000000, 0x106E281C, 0x19AA4B2E, 0x20160705, 0x3A000000},
                    new float[]{0f, 0.28f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            horizonGlow = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x1ED86E3E, 0x0D7A2F22, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
            causticBloomShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x22A24558, 0x36F28D58, 0x20D85A3A, 0x00000000},
                    new float[]{0f, 0.24f, 0.50f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            causticCoreShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x2EC95E56, 0x58FFD2AE, 0x2CE07A4E, 0x00000000},
                    new float[]{0f, 0.24f, 0.50f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            primaryMoteRgb = 0xFFD2B0;
            secondaryMoteRgb = 0xE6957E;
            axisAngleDeg = 14f;
            axisOffsetX = -0.04f;
            axisOffsetY = -0.03f;
            horizonTopRatio = 0.48f;
            horizonGlowYRatio = 0.64f;
            causticRadiusRatio = 0.42f;
            causticSpanDeg = 112f;
        } else if (source == MainScreenBackground.SOURCE_LIVE_BLACK_HOLE) {
            primaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x38FFB357, 0x1CD45A21, 0x085B1A11, 0x00000000},
                    new float[]{0f, 0.34f, 0.70f, 1f}, Shader.TileMode.CLAMP);
            secondaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x264D2B78, 0x1022133C, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
            axisBand = new LinearGradient(0f, -1f, 0f, 1f,
                    new int[]{0x00000000, 0x16B8461C, 0x26FFDC9E, 0x12A03F1B, 0x00000000},
                    new float[]{0f, 0.28f, 0.50f, 0.72f, 1f}, Shader.TileMode.CLAMP);
            horizonHaze = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{0x00000000, 0x0E522014, 0x168A3E24, 0x2407040B, 0x42000000},
                    new float[]{0f, 0.30f, 0.54f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            horizonGlow = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x1AE0702A, 0x0D4E2368, 0x00000000},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP);
            causticBloomShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x28C84C18, 0x3EFFBA58, 0x26E06420, 0x00000000},
                    new float[]{0f, 0.22f, 0.50f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            causticCoreShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x34FF8A38, 0x64FFE8B6, 0x34FF7E30, 0x00000000},
                    new float[]{0f, 0.22f, 0.50f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            primaryMoteRgb = 0xFFE5B4;
            secondaryMoteRgb = 0xF5A86E;
            axisAngleDeg = -12f;
            axisOffsetX = -0.05f;
            axisOffsetY = -0.01f;
            horizonTopRatio = 0.52f;
            horizonGlowYRatio = 0.68f;
            causticRadiusRatio = 0.78f;
            causticSpanDeg = 128f;
        } else {
            // Super Saturn and fallback cosmic deep-space palette.
            primaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x306CA6FF, 0x1A3D6FD4, 0x071C3468, 0x00000000},
                    new float[]{0f, 0.38f, 0.74f, 1f}, Shader.TileMode.CLAMP);
            secondaryNebula = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x28F6D79A, 0x12C59B5E, 0x00000000},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
            axisBand = new LinearGradient(0f, -1f, 0f, 1f,
                    new int[]{0x00000000, 0x129CC6FF, 0x1EFFF0D2, 0x0F6B93D6, 0x00000000},
                    new float[]{0f, 0.28f, 0.50f, 0.74f, 1f}, Shader.TileMode.CLAMP);
            horizonHaze = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{0x00000000, 0x102A4B88, 0x18486FB0, 0x1E070D1A, 0x3A000000},
                    new float[]{0f, 0.28f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP);
            horizonGlow = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x1B5C96E8, 0x0C345E9E, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
            causticBloomShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x226CC4FF, 0x34FFE6A8, 0x247BD8FF, 0x00000000},
                    new float[]{0f, 0.24f, 0.50f, 0.76f, 1f}, Shader.TileMode.CLAMP);
            causticCoreShader = new LinearGradient(-1f, 0f, 1f, 0f,
                    new int[]{0x00000000, 0x2E8AD8FF, 0x5AFFF4D8, 0x2E95E0FF, 0x00000000},
                    new float[]{0f, 0.24f, 0.50f, 0.76f, 1f}, Shader.TileMode.CLAMP);
            primaryMoteRgb = 0xFFF0D4;
            secondaryMoteRgb = 0xA8D2FF;
            axisAngleDeg = -24f;
            axisOffsetX = 0f;
            axisOffsetY = -0.02f;
            horizonTopRatio = 0.50f;
            horizonGlowYRatio = 0.66f;
            causticRadiusRatio = 0.50f;
            causticSpanDeg = 118f;
        }
    }

    private void drawCausticArc(Canvas canvas, int w, int h, float minDim, float time, float px, float py,
                                float vx, float vy, float energy, float clarity, float blurFactor,
                                float zoomScale, boolean glass) {
        if (energy <= 0.005f) return;
        float u = Math.min(1f, (energy - 0.005f) / 0.85f);
        float lift = u * u * (3f - 2f * u);
        float glassScale = glass ? 0.72f : 1f;
        float clampedVx = Math.max(-2f, Math.min(2f, vx));
        float clampedVy = Math.max(-2f, Math.min(2f, vy));
        boolean blackHole = source == MainScreenBackground.SOURCE_LIVE_BLACK_HOLE;

        float rx = minDim * (blackHole ? 0.36f : 0.48f) * zoomScale * (0.94f + 0.14f * lift);
        float ry = rx * causticRadiusRatio;
        float sweep = causticSpanDeg * (0.86f + 0.18f * lift);
        float halfChord = Math.max(1f, rx * (float) Math.sin(Math.toRadians(sweep * 0.5f)));
        float cx = w * (0.5f + axisOffsetX - px * 0.085f + clampedVx * 0.018f);
        float cy = h * ((blackHole ? 0.48f : 0.45f) + axisOffsetY - py * 0.068f + clampedVy * 0.014f);
        float angle = axisAngleDeg + px * 6.5f + clampedVx * 3.8f + (float) Math.sin(time * 0.45f) * 1.4f;

        causticOval.set(-rx, -ry, rx, ry);
        causticMatrix.setScale(halfChord, 1f);
        causticBloomShader.setLocalMatrix(causticMatrix);

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angle);

        // Wide ambient caustic bloom crest
        causticPaint.setShader(causticBloomShader);
        causticPaint.setStrokeWidth(minDim * (0.044f + 0.022f * lift) * (1f + blurFactor * 0.65f));
        causticPaint.setAlpha(clampAlpha(lift * (0.82f - blurFactor * 0.22f) * glassScale));
        canvas.drawArc(causticOval, -90f - sweep * 0.5f, sweep, false, causticPaint);

        // Crisp specular filament crest feathered cleanly to zero at both tips
        float coreSweep = sweep * 0.72f;
        float coreHalfChord = Math.max(1f, rx * (float) Math.sin(Math.toRadians(coreSweep * 0.5f)));
        causticMatrix.setScale(coreHalfChord, 1f);
        causticCoreShader.setLocalMatrix(causticMatrix);
        causticPaint.setShader(causticCoreShader);
        causticPaint.setStrokeWidth(Math.max(1f, minDim * (0.0042f + 0.0028f * lift) * (1f + blurFactor * 1.4f)));
        causticPaint.setAlpha(clampAlpha(lift * clarity * 0.92f * glassScale));
        canvas.drawArc(causticOval, -90f - coreSweep * 0.5f, coreSweep, false, causticPaint);

        // Subtle gravitationally lensed counter-arc echo for Black Hole during energetic swipes
        if (blackHole && energy > 0.08f) {
            float echoScale = 0.84f;
            causticOval.set(-rx * echoScale, -ry * echoScale, rx * echoScale, ry * echoScale);
            float echoSweep = sweep * 0.68f;
            float echoHalfChord = Math.max(1f, rx * echoScale * (float) Math.sin(Math.toRadians(echoSweep * 0.5f)));
            causticMatrix.setScale(echoHalfChord, 1f);
            causticBloomShader.setLocalMatrix(causticMatrix);
            causticPaint.setShader(causticBloomShader);
            causticPaint.setStrokeWidth(minDim * (0.028f + 0.014f * lift) * (1f + blurFactor * 0.65f));
            causticPaint.setAlpha(clampAlpha(lift * 0.44f * glassScale));
            canvas.drawArc(causticOval, 90f - echoSweep * 0.5f, echoSweep, false, causticPaint);
        }

        canvas.restore();
    }

    private void drawAtmosphere(Canvas canvas, int w, int h, float time, float px, float py,
                                float vx, float vy, float energy) {
        if (source <= 0) return;
        ensureSceneShaders();

        final float minDim = Math.min(w, h);
        final float maxDim = Math.max(w, h);
        final float diag = (float) Math.hypot(w, h);
        final float blurFactor = blurStep / (float) MainScreenBackground.MAX_STEP;
        final float clarity = 1f - blurFactor * 0.62f;
        final float zoomScale = zoom ? 1.10f : 1.0f;
        final float energyLift = 1f + energy * 0.55f;

        final float driftA = (float) Math.sin(time * 0.27f);
        final float driftB = (float) Math.cos(time * 0.19f);
        final float pulse = 0.90f + 0.10f * (float) Math.sin(time * 0.34f);

        // Two counter-drifting atmospheric nebula layers for richer cosmic depth.
        glowPaint.setShader(primaryNebula);
        glowPaint.setAlpha(clampAlpha(Math.min(1f, 0.74f * clarity * pulse * energyLift)));
        canvas.save();
        float x1 = source == MainScreenBackground.SOURCE_LIVE_SUPER_SATURN
                ? w * (0.72f - px * 0.055f + 0.04f * driftA)
                : w * (0.28f - px * 0.055f + 0.04f * driftA);
        float y1 = source == MainScreenBackground.SOURCE_LIVE_SUPER_SATURN
                ? h * (0.64f - py * 0.045f + 0.03f * driftB)
                : h * (0.34f - py * 0.045f + 0.03f * driftB);
        float r1 = maxDim * 0.62f * zoomScale * (1f + 0.06f * energy);
        canvas.translate(x1, y1);
        canvas.scale(r1, r1 * 0.92f);
        canvas.drawCircle(0f, 0f, 1f, glowPaint);
        canvas.restore();

        glowPaint.setShader(secondaryNebula);
        glowPaint.setAlpha(clampAlpha(Math.min(1f, 0.68f * clarity * (1.06f - 0.12f * driftA) * energyLift)));
        canvas.save();
        float x2 = source == MainScreenBackground.SOURCE_LIVE_SUPER_SATURN
                ? w * (0.26f - px * 0.04f - 0.035f * driftB)
                : w * (0.76f - px * 0.04f - 0.035f * driftB);
        float y2 = source == MainScreenBackground.SOURCE_LIVE_SUPER_SATURN
                ? h * (0.28f - py * 0.035f - 0.03f * driftA)
                : h * (0.70f - py * 0.035f - 0.03f * driftA);
        float r2 = maxDim * 0.54f * zoomScale;
        canvas.translate(x2, y2);
        canvas.scale(r2, r2 * 0.88f);
        canvas.drawCircle(0f, 0f, 1f, glowPaint);
        canvas.restore();

        // Soft diagonal volumetric haze aligned with the scene's orbital/accretion axis.
        bandPaint.setShader(axisBand);
        bandPaint.setAlpha(clampAlpha(Math.min(1f, 0.62f * clarity * pulse * (1f + energy * 0.45f))));
        canvas.save();
        canvas.translate(
                w * (0.5f + axisOffsetX - px * 0.068f + 0.02f * driftA),
                h * (0.47f + axisOffsetY - py * 0.052f + 0.02f * driftB)
        );
        canvas.rotate(axisAngleDeg + px * 5f + driftA * 2.0f);
        canvas.scale(diag * 0.72f, minDim * 0.24f * zoomScale * (1f + 0.08f * energy));
        canvas.drawRect(-1f, -1f, 1f, 1f, bandPaint);
        canvas.restore();

        // Multi-plane parallax cosmic dust (softens gracefully to dreamy bokeh when blurred/refracted).
        boolean glass = style != MainScreenBackground.STYLE_NORMAL;

        // Horizon atmospheric haze band anchors the lower chat-list plane while keeping OLED blacks intact.
        float horizonTop = h * Math.max(0.38f, Math.min(0.62f, horizonTopRatio - py * 0.022f));
        float horizonH = Math.max(1f, h - horizonTop);
        bandPaint.setShader(horizonHaze);
        bandPaint.setAlpha(clampAlpha((0.76f + 0.24f * clarity) * (glass ? 0.78f : 1f)));
        canvas.save();
        canvas.translate(0f, horizonTop);
        canvas.scale(w, horizonH);
        canvas.drawRect(0f, 0f, 1f, 1f, bandPaint);
        canvas.restore();

        glowPaint.setShader(horizonGlow);
        glowPaint.setAlpha(clampAlpha(Math.min(1f, (0.90f + 0.10f * driftB) * clarity * (1f + energy * 0.25f) * (glass ? 0.72f : 1f))));
        canvas.save();
        canvas.translate(w * (0.5f - px * 0.04f + 0.025f * driftA), h * (horizonGlowYRatio - py * 0.028f));
        canvas.scale(w * 0.78f * zoomScale, h * 0.16f * (1f + 0.06f * energy));
        canvas.drawCircle(0f, 0f, 1f, glowPaint);
        canvas.restore();

        if (energy > 0.005f) {
            drawCausticArc(canvas, w, h, minDim, time, px, py, vx, vy, energy, clarity, blurFactor, zoomScale, glass);
        }
        float moteAlphaScale = (1f - blurFactor * 0.72f) * (glass ? 0.52f : 1f);
        if (moteAlphaScale > 0.08f) {
            float unit = Math.max(1f, minDim / 360f);
            float radiusScale = 1f + blurFactor * 1.45f + (glass ? 0.35f : 0f);
            for (int i = 0; i < MOTE_COUNT; i++) {
                float depth = moteDepth[i];
                float rawX = moteX[i] - px * (0.055f + depth * 0.11f) + time * 0.0022f * moteSpeed[i];
                float rawY = moteY[i] - py * (0.045f + depth * 0.095f) - time * 0.0038f * depth;
                float nx = rawX - (float) Math.floor(rawX);
                float ny = rawY - (float) Math.floor(rawY);
                float sx = nx * w;
                float sy = ny * h;
                float twinkle = 0.58f + 0.42f * (float) Math.sin(time * (0.75f + moteSpeed[i] * 0.7f) + motePhase[i]);
                float r = moteRadius[i] * unit * radiusScale * (1f + energy * 0.16f * depth);
                int rgb = (i % 3 == 0) ? primaryMoteRgb : secondaryMoteRgb;

                float haloA = (i < 6 ? 0.24f : 0.14f) * twinkle * moteAlphaScale * (0.85f + energy * 0.45f);
                motePaint.setColor((clampAlpha(haloA) << 24) | rgb);
                canvas.drawCircle(sx, sy, r * 2.8f, motePaint);

                float coreA = (i < 4 ? 0.72f : i < 12 ? 0.48f : 0.32f) * twinkle * moteAlphaScale;
                if (coreA > 0.02f) {
                    motePaint.setColor((clampAlpha(coreA) << 24) | (i < 4 ? 0xFFFFFF : rgb));
                    canvas.drawCircle(sx, sy, Math.max(0.65f, r * (glass ? 1.15f : 0.85f)), motePaint);
                }

                if (i < 3 && !glass && blurStep == 0 && twinkle > 0.70f) {
                    float glint = Math.min(1f, (twinkle - 0.70f) / 0.30f);
                    float arm = r * (2.6f + 2.0f * glint);
                    motePaint.setStrokeWidth(Math.max(0.75f, r * 0.42f));
                    motePaint.setColor((clampAlpha(0.56f * glint * moteAlphaScale) << 24) | primaryMoteRgb);
                    canvas.drawLine(sx - arm, sy, sx + arm, sy, motePaint);
                    canvas.drawLine(sx, sy - arm, sx, sy + arm, motePaint);
                }
            }
        }

        // Whisper-light ordered dither prevents 8-bit OLED banding on smooth deep-space gradients.
        if (style != MainScreenBackground.STYLE_LIGHT) {
            canvas.drawRect(0f, 0f, w, h, ditherPaint);
        }
    }

    public void setConfig(int source, int blurStep, int style, boolean zoom, boolean useDraftApkArt) {
        this.source = source;
        this.style = style;
        this.blurStep = MainScreenBackground.clampStep(blurStep);
        this.zoom = zoom;
        invalidate();
    }

    public void setAnimating(boolean active) {
        if (animating == active) return;
        this.animating = active;
        if (active) {
            lastEnergyFrameMs = 0L;
            renderer.resetClock();
            invalidate();
        } else {
            lastEnergyFrameMs = 0L;
            smoothedEnergy = 0f;
            renderer.pauseMotion();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        lastEnergyFrameMs = 0L;
        smoothedEnergy = 0f;
        renderer.releaseScene();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean active = animating && isShown() && getWindowVisibility() == VISIBLE
                && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        renderer.drawProceduralBaseOnly(canvas, w, h, source, blurStep, style, zoom, 0, active, sceneReady);

        float energy = 0f;
        float vx = 0f;
        float vy = 0f;
        if (active) {
            long now = SystemClock.uptimeMillis();
            float dt = lastEnergyFrameMs == 0L ? 0.016f : Math.min(0.08f, Math.max(0f, (now - lastEnergyFrameMs) * 0.001f));
            lastEnergyFrameMs = now;
            vx = finiteOrZero(renderer.getVelocityX());
            vy = finiteOrZero(renderer.getVelocityY());
            float targetEnergy = Math.min(1f, (float) Math.hypot(vx, vy) * 0.42f);
            float follow = 1f - (float) Math.exp(-dt * (targetEnergy > smoothedEnergy ? 10f : 3.2f));
            smoothedEnergy += (targetEnergy - smoothedEnergy) * follow;
            if (smoothedEnergy < 0.004f) smoothedEnergy = 0f;
            energy = smoothedEnergy;
        } else {
            lastEnergyFrameMs = 0L;
            smoothedEnergy = 0f;
        }

        drawAtmosphere(
                canvas, w, h,
                finiteOrZero(SharedWallpaperMotion.currentTimeSec()),
                finiteOrZero(renderer.cameraX()),
                finiteOrZero(renderer.cameraY()),
                vx,
                vy,
                energy
        );

        if (active) {
            renderer.drawInteractiveSwipeOverlay(canvas, w, h);
            if (renderer.hasActiveEffects() || smoothedEnergy > 0.04f) postInvalidateOnAnimation();
            else postInvalidateDelayed(16);
        }
    }
}
