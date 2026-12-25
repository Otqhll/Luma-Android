package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;

/** Shared motion, interactive overlays and live background rendering for chats and previews. */
public class LiveWallpaperRenderer {

    private float targetParallaxX = 0f;
    private float targetParallaxY = 0f;
    private final WallpaperSpring springX = new WallpaperSpring();
    private final WallpaperSpring springY = new WallpaperSpring();
    private float gyroTargetX = 0f;
    private float gyroTargetY = 0f;
    private float gyroX = 0f;
    private float gyroY = 0f;
    private float impulseX = 0f;
    private float impulseY = 0f;
    private float swirlPhaseX = 0f;
    private float swipeEnergy = 0f;
    private float chromaShift = 0f;

    // Interactive finger spotlight (tracks active touch smoothly)
    private float touchNormX = 0.5f;
    private float touchNormY = 0.5f;
    private float touchGlowAlpha = 0f;
    private boolean fingerDown = false;

    // Shooting star state
    private float meteorProgress = 0f;
    private float meteorStartX = 0.2f;
    private float meteorStartY = 0.18f;
    private float meteorDirX = 1f;
    private float meteorDirY = 0.35f;

    // Pooled expanding touch ripples (zero allocation)
    private static final int MAX_RIPPLES = 6;
    private final float[] rippleX = new float[MAX_RIPPLES];
    private final float[] rippleY = new float[MAX_RIPPLES];
    private final float[] rippleProgress = new float[MAX_RIPPLES]; // 0 = inactive, >0..1 active
    private final float[] rippleStrength = new float[MAX_RIPPLES];
    private int nextRippleSlot = 0;

    // Pooled drifting swipe stardust particles (zero allocation)
    private static final int MAX_SPARKS = 28;
    private final float[] sparkX = new float[MAX_SPARKS];
    private final float[] sparkY = new float[MAX_SPARKS];
    private final float[] sparkVx = new float[MAX_SPARKS];
    private final float[] sparkVy = new float[MAX_SPARKS];
    private final float[] sparkLife = new float[MAX_SPARKS];
    private final float[] sparkSize = new float[MAX_SPARKS];
    private int nextSparkSlot = 0;
    private int sparkRandSeed = 0x51A7E29;

    private long lastFrameMs = 0L;
    private float timeSec = SharedWallpaperMotion.currentTimeSec();

    private int currentSource = MainScreenBackground.SOURCE_NONE;

    private final Paint wake = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path wakeCurve = new android.graphics.Path();
    private final float[] trailX = new float[15], trailY = new float[15];
    private boolean trackingTrail;
    private float trailLife;

    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int orbStyle, orbAccent;
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();

    public LiveWallpaperRenderer() {
        wake.setStyle(Paint.Style.STROKE);
        wake.setStrokeCap(Paint.Cap.ROUND);
        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeCap(Paint.Cap.ROUND);
        sparkPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public static boolean areMotionAnimationsEnabled() {
        return SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
                && (android.os.Build.VERSION.SDK_INT < 26
                || android.animation.ValueAnimator.areAnimatorsEnabled());
    }

    private static float finiteOrZero(float value) {
        return (Float.isNaN(value) || Float.isInfinite(value)) ? 0f : value;
    }

    private float getSwipeGain() {
        if (!CustomUiConfig.isWallpaperSwipeEnabled() || !areMotionAnimationsEnabled()) {
            return 0f;
        }
        float scale = finiteOrZero(CustomUiConfig.getWallpaperSwipeScale());
        return scale > 0f ? scale : 0f;
    }

    public void setTargetParallax(float nx, float ny) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        this.targetParallaxX = Math.max(-1.25f, Math.min(1.25f, finiteOrZero(nx) * Math.min(1.35f, gain)));
        this.targetParallaxY = Math.max(-1.25f, Math.min(1.25f, finiteOrZero(ny) * Math.min(1.35f, gain)));
    }

    public void setTargetParallaxX(float nx) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        this.targetParallaxX = Math.max(-1.25f, Math.min(1.25f, finiteOrZero(nx) * Math.min(1.35f, gain)));
    }

    /**
     * Feeds smooth 3D accelerometer/gyroscope device tilt (normalized -1..1) blended harmoniously
     * with touch swipe parallax.
     */
    public void setGyroTilt(float nx, float ny) {
        if (!CustomUiConfig.isWallpaperGyroEnabled() || !areMotionAnimationsEnabled()) {
            gyroTargetX = 0f;
            gyroTargetY = 0f;
            return;
        }
        float gain = Math.min(1.3f, Math.max(0.35f, getSwipeGain()));
        gyroTargetX = Math.max(-0.55f, Math.min(0.55f, finiteOrZero(nx) * 0.42f * gain));
        gyroTargetY = Math.max(-0.45f, Math.min(0.45f, finiteOrZero(ny) * 0.34f * gain));
    }

    public void addScrollParallaxY(float deltaNorm) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        float scaled = finiteOrZero(deltaNorm) * gain;
        this.targetParallaxY = Math.max(-1.25f, Math.min(1.25f, targetParallaxY + scaled));
        addSwipeImpulse(0f, scaled * 2.8f);
    }

    public void addSwipeParallax(float dxNorm, float dyNorm) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        float sdx = finiteOrZero(dxNorm) * gain;
        float sdy = finiteOrZero(dyNorm) * gain;
        this.targetParallaxX = Math.max(-1.25f, Math.min(1.25f, targetParallaxX + sdx));
        this.targetParallaxY = Math.max(-1.25f, Math.min(1.25f, targetParallaxY + sdy));
        addSwipeImpulse(sdx * 3.1f, sdy * 2.7f);
    }

    /**
     * Feeds live finger position and swipe delta for interactive spotlight, trail sparks,
     * and tactile wave deformation across all live wallpapers.
     */
    public void onTouchSwipe(float normX, float normY, float dxNorm, float dyNorm) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        float safeNx = finiteOrZero(normX);
        float safeNy = finiteOrZero(normY);
        float safeDx = finiteOrZero(dxNorm);
        float safeDy = finiteOrZero(dyNorm);
        fingerDown = true;
        touchNormX = Math.max(0f, Math.min(1f, safeNx));
        touchNormY = Math.max(0f, Math.min(1f, safeNy));
        if (CustomUiConfig.isWallpaperTouchRipplesEnabled()) {
            if (!trackingTrail) {
                java.util.Arrays.fill(trailX, touchNormX);
                java.util.Arrays.fill(trailY, touchNormY);
                trackingTrail = true;
            }
            trailX[0] = touchNormX;
            trailY[0] = touchNormY;
            trailLife = 1f;
        }
        addSwipeParallax(safeDx, safeDy);

        float speed = (float) Math.hypot(safeDx, safeDy) * gain;
        swipeEnergy = Math.min(1f, swipeEnergy + speed * 3.2f);
        if (CustomUiConfig.isWallpaperTouchRipplesEnabled() && speed > 0.008f) {
            int fxStyle = CustomUiConfig.getWallpaperTouchEffectStyle();
            int sparkCount = fxStyle == CustomUiConfig.WP_TOUCH_STARDUST_BURST ? 3 : 1;
            for (int k = 0; k < sparkCount; k++) {
                spawnTrailSpark(touchNormX, touchNormY, -safeDx * 1.8f, -safeDy * 1.8f, Math.min(1.5f, 0.55f + speed * 8f));
            }
            if (speed > 0.055f) {
                spawnTouchRipple(touchNormX, touchNormY, Math.min(1f, 0.35f + speed * 3.5f));
            }
        }
    }

    /**
     * Feeds kinetic fling velocity on finger release so the live scene glides with natural momentum.
     */
    public void onTouchRelease(float velXNormPerSec, float velYNormPerSec) {
        fingerDown = false;
        trackingTrail = false;
        float gain = getSwipeGain();
        if (gain > 0.001f) {
            float vx = Math.max(-4.5f, Math.min(4.5f, finiteOrZero(velXNormPerSec) * gain));
            float vy = Math.max(-4.5f, Math.min(4.5f, finiteOrZero(velYNormPerSec) * gain));
            springX.addVelocity(vx * 0.52f);
            springY.addVelocity(vy * 0.45f);
            addSwipeImpulse(vx * 0.35f, vy * 0.30f);
            float speed = (float) Math.hypot(vx, vy);
            if (speed > 0.65f) {
                swipeEnergy = Math.min(1f, swipeEnergy + 0.45f);
                if (CustomUiConfig.isWallpaperTouchRipplesEnabled()) {
                    spawnTouchRipple(touchNormX, touchNormY, Math.min(1f, speed * 0.35f));
                    for (int i = 0; i < 4; i++) {
                        spawnTrailSpark(touchNormX, touchNormY, vx * 0.14f, vy * 0.14f, 1.15f);
                    }
                }
            }
        }
        relaxParallaxOnRelease();
    }

    /**
     * Spawns a gentle luminous ripple at tap coordinates.
     */
    public void onTap(float normX, float normY) {
        if (!CustomUiConfig.isWallpaperTouchRipplesEnabled() || !areMotionAnimationsEnabled()) {
            return;
        }
        touchNormX = Math.max(0f, Math.min(1f, finiteOrZero(normX)));
        touchNormY = Math.max(0f, Math.min(1f, finiteOrZero(normY)));
        spawnTouchRipple(touchNormX, touchNormY, 0.85f);
        if (CustomUiConfig.getWallpaperTouchEffectStyle() == CustomUiConfig.WP_TOUCH_STARDUST_BURST) {
            for (int i = 0; i < 6; i++) {
                float a = i * 1.0472f;
                spawnTrailSpark(touchNormX, touchNormY, (float) Math.cos(a) * 0.25f, (float) Math.sin(a) * 0.25f, 1.3f);
            }
        }
        swipeEnergy = Math.min(1f, swipeEnergy + 0.25f);
    }

    public void relaxParallaxOnRelease() {
        targetParallaxX = 0f;
        targetParallaxY = 0f;
    }

    public void addSwipeImpulse(float dx, float dy) {
        float gain = getSwipeGain();
        if (gain <= 0.001f) {
            return;
        }
        float safeDx = finiteOrZero(dx);
        float safeDy = finiteOrZero(dy);
        impulseX = Math.max(-3.6f, Math.min(3.6f, impulseX + safeDx));
        impulseY = Math.max(-3.6f, Math.min(3.6f, impulseY + safeDy));
        float mag = (float) Math.hypot(safeDx, safeDy);
        swipeEnergy = Math.min(1f, swipeEnergy + mag * 0.35f);
        if (mag > 0.22f && meteorProgress <= 0.02f) {
            meteorProgress = 1f;
            meteorDirX = safeDx >= 0 ? 1f : -1f;
            meteorDirY = Math.max(-0.5f, Math.min(0.65f, 0.26f + safeDy * 0.25f));
            meteorStartX = safeDx >= 0 ? 0.10f : 0.90f;
            meteorStartY = 0.10f + ((Math.abs(timeSec * 0.43f)) % 0.42f);
        }
    }

    private void spawnTouchRipple(float nx, float ny, float strength) {
        int slot = nextRippleSlot;
        nextRippleSlot = (nextRippleSlot + 1) % MAX_RIPPLES;
        rippleX[slot] = nx;
        rippleY[slot] = ny;
        rippleProgress[slot] = 0.001f;
        rippleStrength[slot] = Math.max(0.25f, Math.min(1.2f, strength));
    }

    private void spawnTrailSpark(float nx, float ny, float vx, float vy, float sizeScale) {
        int slot = nextSparkSlot;
        nextSparkSlot = (nextSparkSlot + 1) % MAX_SPARKS;
        sparkRandSeed = sparkRandSeed * 1103515245 + 12345;
        float jitterX = (((sparkRandSeed >>> 16) & 0x7FFF) / 32767f - 0.5f) * 0.045f;
        sparkRandSeed = sparkRandSeed * 1103515245 + 12345;
        float jitterY = (((sparkRandSeed >>> 16) & 0x7FFF) / 32767f - 0.5f) * 0.045f;
        sparkX[slot] = nx + jitterX;
        sparkY[slot] = ny + jitterY;
        sparkVx[slot] = vx * 0.45f + jitterX * 2.2f;
        sparkVy[slot] = vy * 0.45f + jitterY * 2.2f - 0.035f;
        sparkLife[slot] = 1.0f;
        sparkSize[slot] = Math.max(0.6f, Math.min(2.2f, sizeScale));
    }

    private boolean drifting;

    public boolean isDrifting() {
        return drifting;
    }

    public float cameraX() {
        return drifting ? WallpaperMotion.x(timeSec, getParallaxX()) : getParallaxX();
    }

    public float cameraY() {
        return drifting ? WallpaperMotion.y(timeSec, getParallaxY()) : getParallaxY();
    }

    public float getParallaxX() {
        float v = Math.max(-1f, Math.min(1f, springX.position() + gyroX));
        return CustomUiConfig.isWallpaperParallaxInvert() ? -v : v;
    }

    public float getParallaxY() {
        float v = Math.max(-1f, Math.min(1f, springY.position() + gyroY));
        return CustomUiConfig.isWallpaperParallaxInvert() ? -v : v;
    }

    public float getVelocityX() {
        float value = springX.velocity() + impulseX * 0.45f;
        return CustomUiConfig.isWallpaperParallaxInvert() ? -value : value;
    }

    public float getVelocityY() {
        float value = springY.velocity() + impulseY * 0.45f;
        return CustomUiConfig.isWallpaperParallaxInvert() ? -value : value;
    }

    public boolean hasActiveEffects() {
        if (trailLife > .01f || touchGlowAlpha > 0.01f || swipeEnergy > 0.01f
                || Math.abs(chromaShift) > 0.01f || meteorProgress > 0f) {
            return true;
        }
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (rippleProgress[i] > 0f) return true;
        }
        for (int i = 0; i < MAX_SPARKS; i++) {
            if (sparkLife[i] > 0f) return true;
        }
        return false;
    }

    public boolean stepPhysics() {
        if (!areMotionAnimationsEnabled()) {
            pauseMotion();
            return false;
        }
        final long now = SystemClock.uptimeMillis();
        final float dt = WallpaperSpring.frameSeconds(lastFrameMs, now);
        lastFrameMs = now;

        drifting = CustomUiConfig.isWallpaperSwipeEnabled();
        float speedScale = finiteOrZero(CustomUiConfig.getWallpaperAnimSpeedScale());
        if (speedScale > 0f) {
            timeSec += dt * speedScale;
        }
        if (drifting) {
            final boolean spring = CustomUiConfig.isWallpaperSpringInertiaEnabled();
            springX.step(targetParallaxX, dt, spring);
            springY.step(targetParallaxY, dt, spring);
        } else {
            targetParallaxX = targetParallaxY = 0f;
            springX.reset();
            springY.reset();
            impulseX = impulseY = 0f;
        }

        if (CustomUiConfig.isWallpaperGyroEnabled()) {
            final float gyroFollow = 1f - (float) Math.exp(-dt * 5.5f);
            gyroX += (gyroTargetX - gyroX) * gyroFollow;
            gyroY += (gyroTargetY - gyroY) * gyroFollow;
        } else {
            gyroX = gyroY = gyroTargetX = gyroTargetY = 0f;
        }

        swirlPhaseX += (impulseX * 2.5f + springX.velocity() * 0.7f) * dt;
        float decay = (float) Math.exp(-dt * 3.8f);
        impulseX *= decay;
        impulseY *= decay;
        swipeEnergy *= (float) Math.exp(-dt * 2.6f);
        if (swipeEnergy < 0.004f) {
            swipeEnergy = 0f;
        }
        float rawHoriz = CustomUiConfig.isWallpaperParallaxInvert() ? -springX.position() : springX.position();
        float horizTarget = (drifting && swipeEnergy > 0.04f)
                ? Math.max(-1f, Math.min(1f, rawHoriz * 1.15f))
                : 0f;
        float chromaFollow = 1f - (float) Math.exp(-dt * (Math.abs(horizTarget) > Math.abs(chromaShift) ? 6.5f : 3.2f));
        chromaShift += (horizTarget - chromaShift) * chromaFollow;
        if (Math.abs(chromaShift) < 0.004f) {
            chromaShift = 0f;
        }

        // Touch spotlight smoothing
        float glowTarget = (fingerDown && CustomUiConfig.isWallpaperTouchRipplesEnabled()) ? 1f : 0f;
        touchGlowAlpha += (glowTarget - touchGlowAlpha) * (1f - (float) Math.exp(-dt * (fingerDown ? 12f : 5.5f)));
        if (touchGlowAlpha < 0.004f) {
            touchGlowAlpha = 0f;
        }

        if (trailLife > 0) {
            float follow = 1 - (float) Math.exp(-dt * 53);
            for (int i = trailX.length - 1; i > 0; --i) {
                trailX[i] += (trailX[i - 1] - trailX[i]) * follow;
                trailY[i] += (trailY[i - 1] - trailY[i]) * follow;
            }
            if (!trackingTrail) trailLife = Math.max(0, trailLife - dt * 2.8f);
        }

        // Update pooled touch ripples
        boolean activeEffects = trailLife > 0 || touchGlowAlpha > 0.004f || swipeEnergy > 0.004f
                || Math.abs(chromaShift) > 0.004f;
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (rippleProgress[i] > 0f) {
                rippleProgress[i] += dt * 1.45f;
                if (rippleProgress[i] >= 1f) {
                    rippleProgress[i] = 0f;
                } else {
                    activeEffects = true;
                }
            }
        }

        // Update pooled swipe sparks
        for (int i = 0; i < MAX_SPARKS; i++) {
            if (sparkLife[i] > 0f) {
                sparkX[i] += sparkVx[i] * dt;
                sparkY[i] += sparkVy[i] * dt;
                sparkVx[i] *= (float) Math.exp(-dt * 2.4f);
                sparkVy[i] *= (float) Math.exp(-dt * 2.4f);
                sparkLife[i] -= dt * 1.35f;
                if (sparkLife[i] <= 0f) {
                    sparkLife[i] = 0f;
                } else {
                    activeEffects = true;
                }
            }
        }

        if (meteorProgress > 0f) {
            meteorProgress = Math.max(0f, meteorProgress - dt * 1.45f);
            activeEffects = true;
        }

        SharedWallpaperMotion.publish(now, timeSec, cameraX(), cameraY());

        return activeEffects
                || springX.isMoving(targetParallaxX)
                || springY.isMoving(targetParallaxY)
                || Math.abs(gyroTargetX - gyroX) > 0.002f
                || Math.abs(gyroTargetY - gyroY) > 0.002f
                || Math.abs(impulseX) > 0.005f
                || Math.abs(impulseY) > 0.005f;
    }

    public void resetClock() {
        lastFrameMs = 0L;
        timeSec = SharedWallpaperMotion.syncTime(SystemClock.uptimeMillis(), CustomUiConfig.getWallpaperAnimSpeedScale());
    }

    public void pauseMotion() {
        lastFrameMs = 0L;
        drifting = false;
        targetParallaxX = targetParallaxY = 0f;
        springX.reset();
        springY.reset();
        gyroX = gyroY = gyroTargetX = gyroTargetY = 0f;
        impulseX = impulseY = 0f;
        fingerDown = trackingTrail = false;
        swipeEnergy = chromaShift = touchGlowAlpha = trailLife = meteorProgress = 0f;
        java.util.Arrays.fill(rippleProgress, 0f);
        java.util.Arrays.fill(sparkLife, 0f);
    }

    private final LiveWallpaperScene scene = new LiveWallpaperScene();
    private LiveWallpaperBlur blur;

    void snapshot(LiveWallpaperScene target, int source, boolean zoom) {
        target.source = source;
        target.zoom = zoom;
        target.timeSec = timeSec;
        target.parallaxX = cameraX();
        target.parallaxY = cameraY();
        target.swipeEnergy = swipeEnergy;
        target.chromaShift = chromaShift;
        target.meteorProgress = meteorProgress;
        target.meteorStartX = meteorStartX;
        target.meteorStartY = meteorStartY;
        target.meteorDirX = meteorDirX;
        target.meteorDirY = meteorDirY;
        target.tintPct = CustomUiConfig.getWallpaperThemeTintPct();
        target.tintColor = target.tintPct > 0 ? CustomUiConfig.getEffectiveAccent(0xff38bdf8) : 0;
    }

    public void releaseScene() {
        currentSource = MainScreenBackground.SOURCE_NONE;
        scene.release();
        releaseBlur();
    }

    private void releaseBlur() {
        if (blur != null) {
            blur.release();
            blur = null;
        }
    }

    /** Keep glass and touch feedback at the original resolution, outside the blur layer. */
    public void drawProceduralBaseOnly(Canvas canvas, int width, int height, int source, int blurStep,
                                       int style, boolean zoom, float chatRadius, Runnable onReady) {
        drawProceduralBaseOnly(canvas, width, height, source, blurStep, style, zoom, chatRadius, true, onReady);
    }

    public void drawProceduralBaseOnly(Canvas canvas, int width, int height, int source, int blurStep,
                                       int style, boolean zoom, float chatRadius, boolean animate, Runnable onReady) {
        if (width <= 0 || height <= 0) return;
        if (currentSource != source) {
            currentSource = source;
        }
        boolean moving = animate && stepPhysics();
        if (blurStep <= 0 && style == MainScreenBackground.STYLE_NORMAL) {
            releaseBlur();
            snapshot(scene, source, zoom);
            scene.prepare(onReady);
            scene.draw(canvas, width, height);
            return;
        }
        if (blur == null) blur = new LiveWallpaperBlur();
        blur.draw(canvas, width, height, source, MainScreenBackground.clampStep(blurStep), style, zoom,
                chatRadius, this, scene, moving, onReady);
    }

    // Keep a unit gradient for the active style. Only the transform and opacity vary per frame.
    private void drawGlow(Canvas canvas, int style, int accent, float x, float y, float radius, float opacity) {
        if (radius <= 0f || Float.isNaN(radius) || Float.isInfinite(radius)
                || opacity <= 0f || Float.isNaN(opacity) || Float.isInfinite(opacity)) {
            return;
        }
        if (orbPaint.getShader() == null || orbStyle != style || orbAccent != accent) {
            orbStyle = style;
            orbAccent = accent;
            boolean aura = style == CustomUiConfig.WP_TOUCH_MAGNETIC_AURA;
            boolean prism = style == CustomUiConfig.WP_TOUCH_PRISM_RING;
            int peakAlpha = aura ? 78 : prism ? 48 : style == CustomUiConfig.WP_TOUCH_STARDUST_BURST ? 58 : 50;
            int midAlpha = aura ? 40 : prism ? 30 : 26;
            int outerAlpha = aura ? 14 : prism ? 12 : 9;
            orbPaint.setShader(new RadialGradient(0, 0, 1,
                    new int[]{
                            ColorUtils.setAlphaComponent(prism ? 0xFF38BDF8 : accent, peakAlpha),
                            ColorUtils.setAlphaComponent(prism ? 0xFFF472B6 : Color.WHITE, midAlpha),
                            ColorUtils.setAlphaComponent(prism ? 0xFFFDE047 : accent, outerAlpha),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, aura ? 0.24f : 0.26f, aura ? 0.56f : 0.58f, 1f},
                    Shader.TileMode.CLAMP));
        }
        orbPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255 * opacity))));
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        canvas.drawCircle(0, 0, 1, orbPaint);
        canvas.restore();
    }

    private static float rippleEnvelope(float p, float strength) {
        if (p <= 0f || p >= 1f) return 0f;
        float attack = Math.min(1f, p * 11f);
        float decay = 1f - p;
        return attack * decay * decay * strength;
    }

    /**
     * Draws interactive luminous touch ripples, swipe spotlight & drifting stardust wake.
     * Can be layered cleanly over ANY wallpaper type (procedural, video, photo, or system live).
     */
    public void drawInteractiveSwipeOverlay(Canvas canvas, int w, int h) {
        if (!CustomUiConfig.isWallpaperTouchRipplesEnabled() || w <= 0 || h <= 0) {
            return;
        }
        int fxStyle = CustomUiConfig.getWallpaperTouchEffectStyle();
        if (fxStyle == CustomUiConfig.WP_TOUCH_OFF) {
            return;
        }
        float minDim = Math.min(w, h);
        float density = Math.max(1f, w / 360f);
        int accent = CustomUiConfig.getEffectiveAccent(0xFF7DD3FC);

        if (drifting && trailLife > 0 && swipeEnergy > .01f) {
            float trailFade = trailLife * trailLife * (3f - 2f * trailLife);
            // A tapered, curved light trail follows the last samples of the gesture.
            for (int i = trailX.length - 2; i > 0; --i) {
                float v = 1f - i / (float) trailX.length;
                float x = w * trailX[i], y = h * trailY[i];
                float x0 = (x + w * trailX[i + 1]) * .5f, y0 = (y + h * trailY[i + 1]) * .5f;
                float x1 = (x + w * trailX[i - 1]) * .5f, y1 = (y + h * trailY[i - 1]) * .5f;
                if (Math.abs(x1 - x0) + Math.abs(y1 - y0) < .6f) continue;
                wakeCurve.rewind();
                wakeCurve.moveTo(x0, y0);
                wakeCurve.quadTo(x, y, x1, y1);
                float energy = v * v * swipeEnergy * trailFade;
                wake.setStrokeWidth(density * (1.8f + 12.5f * v));
                wake.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0, Math.min(255, Math.round(68 * energy)))));
                canvas.drawPath(wakeCurve, wake);
                wake.setStrokeWidth(density * (0.9f + 2.3f * v));
                wake.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.max(0, Math.min(255, Math.round(184 * energy)))));
                canvas.drawPath(wakeCurve, wake);
            }
            float headEnergy = Math.min(1f, swipeEnergy * trailFade * 1.15f);
            if (headEnergy > 0.008f) {
                float hx = w * trailX[0], hy = h * trailY[0];
                sparkPaint.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0, Math.min(255, Math.round(92 * headEnergy)))));
                canvas.drawCircle(hx, hy, (4.2f + 1.8f * headEnergy) * density, sparkPaint);
                sparkPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.max(0, Math.min(255, Math.round(220 * headEnergy)))));
                canvas.drawCircle(hx, hy, (1.5f + 0.9f * headEnergy) * density, sparkPaint);
            }
        }

        if (fxStyle == CustomUiConfig.WP_TOUCH_MAGNETIC_AURA) {
            // Magnetic plasma field tracking finger + kinetic orbiting magnetic arcs
            if (touchGlowAlpha > 0.01f || swipeEnergy > 0.02f) {
                float tx = touchNormX * w;
                float ty = touchNormY * h;
                float energy = Math.max(touchGlowAlpha, swipeEnergy * 0.85f);
                float r = minDim * (0.36f + swipeEnergy * 0.16f);
                drawGlow(canvas, fxStyle, accent, tx, ty, r, energy);

                float ringR = minDim * (0.12f + 0.08f * energy);
                ringRect.set(tx - ringR, ty - ringR, tx + ringR, ty + ringR);
                float rot = timeSec * 120f + swirlPhaseX * 90f;
                float outerSweep = 104f + 24f * swipeEnergy;
                // Soft outer plasma halo behind the crisp orbiting arcs
                ripplePaint.setStrokeWidth(5.4f * density);
                ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0, Math.min(255, Math.round(48 * energy)))));
                canvas.drawArc(ringRect, rot, outerSweep + 2f, false, ripplePaint);
                canvas.drawArc(ringRect, rot + 180f, outerSweep + 2f, false, ripplePaint);
                ripplePaint.setStrokeWidth(2.0f * density);
                ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0, Math.min(255, Math.round(158 * energy)))));
                canvas.drawArc(ringRect, rot, outerSweep, false, ripplePaint);
                canvas.drawArc(ringRect, rot + 180f, outerSweep, false, ripplePaint);

                // Subtle outer harmonic opposing filament pair
                float haloR = ringR * 1.26f;
                ringRect.set(tx - haloR, ty - haloR, tx + haloR, ty + haloR);
                float haloSweep = 58f + 18f * swipeEnergy;
                ripplePaint.setStrokeWidth(1.0f * density);
                ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0, Math.min(255, Math.round(58 * energy)))));
                canvas.drawArc(ringRect, rot * 0.55f + 45f, haloSweep, false, ripplePaint);
                canvas.drawArc(ringRect, rot * 0.55f + 225f, haloSweep, false, ripplePaint);

                float innerR = ringR * 0.66f;
                ringRect.set(tx - innerR, ty - innerR, tx + innerR, ty + innerR);
                float innerSweep = 92f + 16f * swipeEnergy;
                ripplePaint.setStrokeWidth(1.3f * density);
                ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.max(0, Math.min(255, Math.round(126 * energy)))));
                canvas.drawArc(ringRect, -rot * 1.4f, innerSweep, false, ripplePaint);
                canvas.drawArc(ringRect, -rot * 1.4f + 180f, innerSweep, false, ripplePaint);
            }
            // Two-harmonic magnetic pulse on tap with smooth attack envelope
            for (int i = 0; i < MAX_RIPPLES; i++) {
                float p = rippleProgress[i];
                if (p <= 0f) continue;
                float rx = rippleX[i] * w;
                float ry = rippleY[i] * h;
                float strength = rippleStrength[i];
                float ease = 1f - (1f - p) * (1f - p);
                float curR = minDim * (0.24f * ease);
                int alpha = Math.max(0, Math.min(160, Math.round(108 * rippleEnvelope(p, strength))));
                if (alpha > 2 && curR > 2f) {
                    ripplePaint.setStrokeWidth(4.5f * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, Math.round(alpha * 0.30f)));
                    canvas.drawCircle(rx, ry, curR, ripplePaint);
                    ripplePaint.setStrokeWidth(1.8f * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, alpha));
                    canvas.drawCircle(rx, ry, curR, ripplePaint);
                }
                if (p > 0.16f) {
                    float p2 = (p - 0.16f) / 0.84f;
                    float ease2 = 1f - (1f - p2) * (1f - p2);
                    float echoR = minDim * (0.17f * ease2);
                    int echoAlpha = Math.max(0, Math.min(140, Math.round(68 * rippleEnvelope(p2, strength))));
                    if (echoAlpha > 2 && echoR > 1.5f) {
                        ripplePaint.setStrokeWidth(1.1f * density);
                        ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, echoAlpha));
                        canvas.drawCircle(rx, ry, echoR, ripplePaint);
                    }
                }
            }
            return;
        }

        if (fxStyle == CustomUiConfig.WP_TOUCH_PRISM_RING) {
            // Chromatic RGB-split triple refraction shockwaves + iridescent spotlight
            if (touchGlowAlpha > 0.01f) {
                float tx = touchNormX * w;
                float ty = touchNormY * h;
                float r = minDim * (0.34f + swipeEnergy * 0.14f);
                drawGlow(canvas, fxStyle, accent, tx, ty, r, touchGlowAlpha);
            }
            float baseDisp = (2.2f + swipeEnergy * 5.0f) * density;
            for (int i = 0; i < MAX_RIPPLES; i++) {
                float p = rippleProgress[i];
                if (p <= 0f) continue;
                float ease = 1f - (1f - p) * (1f - p);
                float rx = rippleX[i] * w;
                float ry = rippleY[i] * h;
                float strength = rippleStrength[i];
                float maxR = minDim * (0.30f + 0.14f * strength);
                float curR = maxR * ease;
                float disp = baseDisp * (0.45f + 0.75f * ease);
                int alpha = Math.max(0, Math.min(195, Math.round(142 * rippleEnvelope(p, strength))));
                if (alpha > 2 && curR > 2f) {
                    ripplePaint.setStrokeWidth((2.2f - 1.3f * p) * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFF38BDF8, alpha));
                    canvas.drawCircle(rx - disp, ry - disp * 0.4f, curR, ripplePaint);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFF472B6, alpha));
                    canvas.drawCircle(rx + disp, ry + disp * 0.4f, curR, ripplePaint);
                    ripplePaint.setStrokeWidth(1.3f * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFDE047, Math.round(alpha * 0.78f)));
                    canvas.drawCircle(rx, ry, curR * 0.86f, ripplePaint);
                    ripplePaint.setStrokeWidth(0.95f * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(alpha * 0.62f)));
                    canvas.drawCircle(rx, ry, curR * 0.93f, ripplePaint);
                }
                if (p > 0.16f) {
                    float p2 = (p - 0.16f) / 0.84f;
                    float ease2 = 1f - (1f - p2) * (1f - p2);
                    float echoR = maxR * 0.74f * ease2;
                    int echoAlpha = Math.max(0, Math.min(150, Math.round(76 * rippleEnvelope(p2, strength))));
                    if (echoAlpha > 2 && echoR > 1.5f) {
                        ripplePaint.setStrokeWidth(0.95f * density);
                        ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, echoAlpha));
                        canvas.drawCircle(rx, ry, echoR, ripplePaint);
                    }
                }
            }
            return;
        }

        // Shared spotlight for Ripples & Sparks (1) and Stardust Burst (3)
        if (touchGlowAlpha > 0.01f) {
            float tx = touchNormX * w;
            float ty = touchNormY * h;
            float r = minDim * (0.34f + swipeEnergy * 0.14f);
            drawGlow(canvas, fxStyle, accent, tx, ty, r, touchGlowAlpha);
        }

        if (fxStyle == CustomUiConfig.WP_TOUCH_RIPPLES_SPARKS) {
            // Three phase-delayed harmonic shockwave ripples with smooth attack envelopes
            for (int i = 0; i < MAX_RIPPLES; i++) {
                float p = rippleProgress[i];
                if (p <= 0f) {
                    continue;
                }
                float rx = rippleX[i] * w;
                float ry = rippleY[i] * h;
                float strength = rippleStrength[i];
                float maxR = minDim * (0.28f + 0.14f * strength);
                float ease = 1f - (1f - p) * (1f - p);
                float curR = maxR * ease;
                int alpha = Math.max(0, Math.min(190, Math.round(128 * rippleEnvelope(p, strength))));
                if (alpha > 2 && curR > 1.5f) {
                    ripplePaint.setStrokeWidth((5.6f - 2.6f * p) * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, Math.round(alpha * 0.28f)));
                    canvas.drawCircle(rx, ry, curR, ripplePaint);

                    ripplePaint.setStrokeWidth((2.3f - 1.4f * p) * density);
                    ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, alpha));
                    canvas.drawCircle(rx, ry, curR, ripplePaint);
                }
                if (p > 0.14f) {
                    float p2 = (p - 0.14f) / 0.86f;
                    float ease2 = 1f - (1f - p2) * (1f - p2);
                    float echoR = maxR * 0.82f * ease2;
                    int echoAlpha = Math.max(0, Math.min(165, Math.round(82 * rippleEnvelope(p2, strength))));
                    if (echoAlpha > 2 && echoR > 1.5f) {
                        ripplePaint.setStrokeWidth((1.35f - 0.65f * p2) * density);
                        ripplePaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, echoAlpha));
                        canvas.drawCircle(rx, ry, echoR, ripplePaint);
                    }
                }
                if (p > 0.29f) {
                    float p3 = (p - 0.29f) / 0.71f;
                    float ease3 = 1f - (1f - p3) * (1f - p3);
                    float crestR = maxR * 0.64f * ease3;
                    int crestAlpha = Math.max(0, Math.min(130, Math.round(52 * rippleEnvelope(p3, strength))));
                    if (crestAlpha > 2 && crestR > 1.5f) {
                        ripplePaint.setStrokeWidth(0.95f * density);
                        ripplePaint.setColor(ColorUtils.setAlphaComponent(accent, crestAlpha));
                        canvas.drawCircle(rx, ry, crestR, ripplePaint);
                    }
                }
            }
        }

        // Drifting swipe wake stardust sparks (enhanced 4-point cross glints in Stardust Burst mode)
        boolean crossGlints = fxStyle == CustomUiConfig.WP_TOUCH_STARDUST_BURST;
        for (int i = 0; i < MAX_SPARKS; i++) {
            float life = sparkLife[i];
            if (life <= 0f) {
                continue;
            }
            float sx = sparkX[i] * w;
            float sy = sparkY[i] * h;
            float fade = life * life;
            int a = Math.max(0, Math.min(235, Math.round((crossGlints ? 215 : 185) * fade)));
            float sr = (1.6f + 1.4f * life) * sparkSize[i] * density;
            int tint = i % 2 == 0 ? 0xFFFFFFFF : accent;
            sparkPaint.setColor(ColorUtils.setAlphaComponent(tint, Math.round(a * 0.30f)));
            canvas.drawCircle(sx, sy, sr * 2.25f, sparkPaint);
            sparkPaint.setColor(ColorUtils.setAlphaComponent(tint, a));
            canvas.drawCircle(sx, sy, sr, sparkPaint);
            sparkPaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.max(0, Math.min(255, Math.round(a * 0.92f)))));
            canvas.drawCircle(sx, sy, Math.max(0.75f, sr * 0.56f), sparkPaint);
            if (crossGlints) {
                float glintRamp = Math.max(0f, Math.min(1f, (sr - 1.2f * density) / density));
                if (glintRamp > 0.02f) {
                    int ga = Math.round(a * glintRamp);
                    float arm = sr * (2.6f + 0.5f * glintRamp);
                    float angle = i * 0.7854f + life * 1.35f * ((i & 1) == 0 ? 1f : -1f);
                    float ca = (float) Math.cos(angle);
                    float sa = (float) Math.sin(angle);
                    float ax = ca * arm;
                    float ay = sa * arm;
                    sparkPaint.setColor(ColorUtils.setAlphaComponent(tint, Math.round(ga * 0.76f)));
                    sparkPaint.setStrokeWidth(Math.max(1f, sr * 0.52f));
                    canvas.drawLine(sx - ax, sy - ay, sx + ax, sy + ay, sparkPaint);
                    canvas.drawLine(sx + ay, sy - ax, sx - ay, sy + ax, sparkPaint);
                    float coreX = ax * 0.58f;
                    float coreY = ay * 0.58f;
                    sparkPaint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, ga));
                    sparkPaint.setStrokeWidth(Math.max(0.8f, sr * 0.28f));
                    canvas.drawLine(sx - coreX, sy - coreY, sx + coreX, sy + coreY, sparkPaint);
                    canvas.drawLine(sx + coreY, sy - coreX, sx - coreY, sy + coreX, sparkPaint);
                }
            }
        }
    }
}
