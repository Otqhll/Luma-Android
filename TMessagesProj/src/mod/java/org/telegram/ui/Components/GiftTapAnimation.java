package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.lang.ref.WeakReference;
import java.util.Random;

/** Animate a separate copy of the gift without restarting the sticker in the chat or sheet. */
public final class GiftTapAnimation {
    public interface Target {
        void onGiftTap();
    }

    private static WeakReference<Dialog> active = new WeakReference<>(null);
    private static Runnable pendingReveal;
    private static Bitmap pendingSprite;

    private GiftTapAnimation() {}

    public static void bind(BackupImageView image) {
        if (!enabled()) return;
        image.setContentDescription(getString(R.string.ModGiftReplay));
        image.setOnClickListener(v -> play(image));
    }

    private static boolean enabled() {
        return PersonalOption.GIFT_ANIMATIONS.enabled() && SharedConfig.animationsEnabled()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    public static void play(BackupImageView image) {
        if (image != null) reveal(image.getImageReceiver());
    }

    public static void reveal(ImageReceiver receiver) {
        if (receiver != null) reveal(receiver, receiver.getParentView());
    }

    public static void reveal(ImageReceiver receiver, View anchor) {
        if (receiver == null || anchor == null || !anchor.isShown() || !enabled()) return;
        Activity activity = AndroidUtilities.findActivity(anchor.getContext());
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        boolean protectedSource = DialogCapturePolicy.protectedSource(anchor);
        ImageLocation media = receiver.getMediaLocation();
        ImageLocation image = receiver.getImageLocation();
        TLRPC.Document document = media != null && media.document != null ? media.document
                : image != null ? image.document : null;
        int account = receiver.getCurrentAccount();
        String key = receiver.getImageKey();
        int seed = document != null ? Long.hashCode(document.id) : key == null ? anchor.getId() : key.hashCode();
        Bitmap frame = receiver.getBitmap();
        Bitmap still = null;
        if (frame != null && !frame.isRecycled() && frame.getWidth() > 0 && frame.getHeight() > 0) {
            float scale = Math.min(1f, 512f / Math.max(frame.getWidth(), frame.getHeight()));
            int w = Math.max(1, Math.round(frame.getWidth() * scale));
            int h = Math.max(1, Math.round(frame.getHeight() * scale));
            if (Build.VERSION.SDK_INT >= 26 && frame.getConfig() == Bitmap.Config.HARDWARE) {
                Bitmap swCopy = frame.copy(Bitmap.Config.ARGB_8888, false);
                if (swCopy != null) {
                    if (scale < 1f) {
                        still = Bitmap.createScaledBitmap(swCopy, w, h, true);
                        if (still != swCopy) swCopy.recycle();
                    } else {
                        still = swCopy;
                    }
                }
            } else {
                still = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                new Canvas(still).drawBitmap(frame, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
            }
        }
        Bitmap sprite = still;
        if (pendingReveal != null) {
            AndroidUtilities.cancelRunOnUIThread(pendingReveal);
            pendingReveal = null;
        }
        if (pendingSprite != null && !pendingSprite.isRecycled()) {
            pendingSprite.recycle();
        }
        pendingSprite = sprite;
        // Allow the original click to present its sheet first, then animate above that window.
        Runnable task = new Runnable() {
            @Override
            public void run() {
                if (pendingReveal == this) {
                    pendingReveal = null;
                    pendingSprite = null;
                }
                if (activity.isFinishing() || activity.isDestroyed() || !enabled() || !activity.getWindow().getDecorView().isShown()) {
                    if (sprite != null && !sprite.isRecycled()) sprite.recycle();
                    return;
                }
                Dialog previous = active.get();
                if (previous != null && previous.isShowing()) previous.dismiss();
                Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
                Window window = dialog.getWindow();
                if (window == null) {
                    if (sprite != null && !sprite.isRecycled()) sprite.recycle();
                    return;
                }
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                DialogCapturePolicy.inherit(dialog, activity, protectedSource);
                window.setWindowAnimations(0);
                Reveal layer = new Reveal(activity, sprite, seed, account, document);
                layer.setContentDescription(getString(R.string.Close));
                dialog.setContentView(layer);
                ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
                clock.setDuration(1760);
                clock.setInterpolator(new LinearInterpolator());
                ValueAnimator[] dismissFade = new ValueAnimator[1];
                boolean[] dismissing = new boolean[1];
                boolean[] dialogClosed = new boolean[1];
                layer.setOnClickListener(v -> {
                    if (dismissing[0] || dialogClosed[0] || !dialog.isShowing()) return;
                    dismissing[0] = true;
                    ValueAnimator fadeOut = ValueAnimator.ofFloat(layer.dismissAlpha, 0f);
                    fadeOut.setDuration(190);
                    fadeOut.setInterpolator(CubicBezierInterpolator.EASE_OUT_CUBIC);
                    fadeOut.addUpdateListener(a -> {
                        layer.dismissAlpha = (float) a.getAnimatedValue();
                        layer.invalidate();
                    });
                    fadeOut.addListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator animation) {
                            if (!dialogClosed[0] && dialog.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) {
                                dialog.dismiss();
                            }
                        }
                    });
                    dismissFade[0] = fadeOut;
                    fadeOut.start();
                });
                clock.addUpdateListener(a -> {
                    layer.phase = a.getAnimatedFraction();
                    layer.invalidate();
                });
                clock.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        if (!dialogClosed[0] && dialog.isShowing()) dialog.dismiss();
                    }
                });
                dialog.setOnDismissListener(d -> {
                    dialogClosed[0] = true;
                    if (dismissFade[0] != null) {
                        dismissFade[0].removeAllUpdateListeners();
                        dismissFade[0].removeAllListeners();
                        dismissFade[0].cancel();
                        dismissFade[0] = null;
                    }
                    clock.removeAllUpdateListeners();
                    clock.removeAllListeners();
                    clock.cancel();
                    layer.releaseResources();
                    if (active.get() == dialog) active.clear();
                });
                try {
                    dialog.show();
                    active = new WeakReference<>(dialog);
                    clock.start();
                } catch (WindowManager.BadTokenException ignored) {
                    dialogClosed[0] = true;
                    clock.removeAllUpdateListeners();
                    clock.removeAllListeners();
                    clock.cancel();
                    layer.releaseResources();
                }
            }
        };
        pendingReveal = task;
        AndroidUtilities.runOnUIThread(task, 100);
    }

    private static final class Reveal extends View {
        private static final int PARTICLE_STRIDE = 6;
        private static final int WARM_GOLD_RGB = 0xFFE9A6;
        private static final int WARM_AMBER_RGB = 0xFFB86C;
        private static final int WARM_ROSE_RGB = 0xFF987A;
        private static final float TAU = 6.2831853f;

        private Bitmap sprite;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final Path star = new Path();
        private final Path diamond = new Path();
        private final float[] particles;
        private final int rayCount;
        private final ImageReceiver animation;
        private final int primaryRgb, secondaryRgb;
        private final int primarySheenRgb, secondarySheenRgb;
        private final int pattern;
        private final RadialGradient scrimShader;
        private final RadialGradient halo;
        private final RadialGradient secondaryHalo;
        private final RadialGradient focalHalo;
        private boolean released;
        private float phase;
        private float dismissAlpha = 1f;

        Reveal(Activity activity, Bitmap sprite, int seed, int account, TLRPC.Document document) {
            super(activity);
            this.sprite = sprite;
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);
            rayPaint.setStyle(Paint.Style.STROKE);
            rayPaint.setStrokeCap(Paint.Cap.ROUND);

            boolean lite = SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW;
            int count = lite ? 36 : 72;
            rayCount = lite ? 8 : 12;
            particles = new float[count * PARTICLE_STRIDE];
            if (document != null && LiteMode.isEnabled(LiteMode.FLAG_ANIMATED_STICKERS_CHAT)
                    && (MessageObject.isAnimatedStickerDocument(document, true) || MessageObject.isVideoSticker(document))) {
                animation = new ImageReceiver(this);
                animation.setCurrentAccount(account);
                animation.setUniqKeyPrefix("luma_reveal_");
                animation.setAllowLoadingOnAttachedOnly(true);
                animation.setAutoRepeat(1);
                StarsIntroActivity.setGiftImage(animation, document, lite ? 112 : 192);
            } else {
                animation = null;
            }

            Random rng = new Random(seed);
            pattern = rng.nextInt(3);
            float hue = rng.nextInt(360);
            int primary = Color.HSVToColor(new float[]{hue, 0.64f, 1f});
            int secondary = Color.HSVToColor(new float[]{(hue + 58f) % 360f, 0.56f, 1f});
            primaryRgb = primary & 0x00FFFFFF;
            secondaryRgb = secondary & 0x00FFFFFF;
            primarySheenRgb = blendTowardWhite(primaryRgb, 0.68f);
            secondarySheenRgb = blendTowardWhite(secondaryRgb, 0.68f);

            int primaryCore = blendTowardWhite(primaryRgb, 0.52f);
            scrimShader = new RadialGradient(0f, 0f, 1f,
                    new int[]{0xBC0E1128, 0xD8080A1B, 0xEC040510},
                    new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP);
            halo = new RadialGradient(0f, 0f, 1f,
                    new int[]{0xD0000000 | primaryCore, 0x99000000 | primaryRgb, 0x2E000000 | primaryRgb, 0},
                    new float[]{0f, 0.30f, 0.64f, 1f}, Shader.TileMode.CLAMP);
            secondaryHalo = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x7A000000 | secondaryRgb, 0x28000000 | secondaryRgb, 0},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
            focalHalo = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x54FFFFFF, 0x36000000 | primaryRgb, 0},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);

            for (int i = 0; i < count; i++) {
                int base = i * PARTICLE_STRIDE;
                particles[base] = rng.nextFloat() * 0.24f; // staggered launch delay
                // Even golden-angle base + organic jitter avoids clumping while staying deterministic.
                particles[base + 1] = ((i * 2.39996f) + (rng.nextFloat() - 0.5f) * 0.42f) % TAU;
                particles[base + 2] = 0.22f + rng.nextFloat() * 0.92f; // travel radius scale
                particles[base + 3] = rng.nextFloat(); // size norm
                particles[base + 4] = rng.nextFloat() * TAU; // twinkle phase offset
                particles[base + 5] = (rng.nextBoolean() ? 1f : -1f) * (0.7f + rng.nextFloat() * 1.1f); // spin rate
            }

            // Slender concave 4-point star flare.
            star.moveTo(0f, -1f);
            star.quadTo(0.085f, -0.085f, 0.86f, 0f);
            star.quadTo(0.085f, 0.085f, 0f, 1f);
            star.quadTo(-0.085f, 0.085f, -0.86f, 0f);
            star.quadTo(-0.085f, -0.085f, 0f, -1f);
            star.close();

            // Crisp micro-diamond facet for secondary embers.
            diamond.moveTo(0f, -1f);
            diamond.lineTo(0.56f, 0f);
            diamond.lineTo(0f, 1f);
            diamond.lineTo(-0.56f, 0f);
            diamond.close();
        }

        void releaseResources() {
            if (released) return;
            released = true;
            if (animation != null) {
                animation.onDetachedFromWindow();
                animation.clearImage();
            }
            paint.setShader(null);
            if (sprite != null && !sprite.isRecycled()) {
                sprite.recycle();
            }
            sprite = null;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!released && animation != null) animation.onAttachedToWindow();
        }

        @Override protected void onDetachedFromWindow() {
            releaseResources();
            super.onDetachedFromWindow();
        }

        private static float clamp(float v) {
            return Math.max(0f, Math.min(1f, v));
        }

        private static float easeOutCubic(float t) {
            float inv = 1f - t;
            return 1f - inv * inv * inv;
        }

        private static float easeOutQuart(float t) {
            float inv = 1f - t;
            float inv2 = inv * inv;
            return 1f - inv2 * inv2;
        }

        private static float easeOutBack(float t) {
            float c1 = 1.70158f;
            float c3 = c1 + 1f;
            float p = t - 1f;
            return 1f + c3 * p * p * p + c1 * p * p;
        }

        private static float smoothstep(float e0, float e1, float x) {
            float u = clamp((x - e0) / (e1 - e0));
            return u * u * (3f - 2f * u);
        }

        private static int blendRgb(int rgb0, int rgb1, float amount) {
            float t = clamp(amount);
            int r0 = (rgb0 >>> 16) & 0xFF;
            int g0 = (rgb0 >>> 8) & 0xFF;
            int b0 = rgb0 & 0xFF;
            int r = Math.min(255, Math.round(r0 + (((rgb1 >>> 16) & 0xFF) - r0) * t));
            int g = Math.min(255, Math.round(g0 + (((rgb1 >>> 8) & 0xFF) - g0) * t));
            int b = Math.min(255, Math.round(b0 + ((rgb1 & 0xFF) - b0) * t));
            return (r << 16) | (g << 8) | b;
        }

        private static int blendTowardWhite(int rgb, float amount) {
            return blendRgb(rgb, 0xFFFFFF, amount);
        }

        private static int withAlpha(int rgb, float alpha01) {
            int ai = Math.max(0, Math.min(255, Math.round(alpha01 * 255f)));
            return (ai << 24) | (rgb & 0x00FFFFFF);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            if (released) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            final float t = phase;
            final float enterFade = easeOutCubic(clamp(t * 7.5f));
            final float exitFade = easeOutCubic(clamp((1f - t) * 4.5f));
            final float dismiss = clamp(dismissAlpha);
            final float fade = enterFade * exitFade * dismiss;
            final float unit = Math.min(w, h);
            final float cx = w * 0.5f;
            final float cy = h * 0.48f;

            // 1. Deep radial vignette scrim.
            float diag = (float) Math.hypot(w * 0.5f, h * 0.5f) * 1.12f;
            c.save();
            c.translate(cx, cy);
            c.scale(diag, diag);
            paint.setShader(scrimShader);
            paint.setColor(Color.WHITE);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * fade))));
            c.drawCircle(0f, 0f, 1f, paint);
            c.restore();

            c.save();
            c.translate(cx, cy);

            // 2. Dual-tone atmospheric halos with an initial impact bloom flash.
            float burst = easeOutQuart(clamp(t * 3.8f));
            float impactFlash = (1f - easeOutCubic(clamp(t * 3.0f))) * enterFade;
            float breath = (float) Math.sin(t * Math.PI);

            c.save();
            float primaryScale = unit * (0.36f + 0.25f * burst + 0.08f * breath);
            c.scale(primaryScale, primaryScale);
            paint.setShader(halo);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(fade * (175f + 58f * impactFlash)))));
            c.drawCircle(0f, 0f, 1f, paint);
            c.restore();

            c.save();
            float orbit = t * 1.9f;
            c.translate((float) Math.cos(orbit) * unit * 0.085f, (float) Math.sin(orbit) * unit * 0.06f);
            float secScale = unit * (0.30f + 0.16f * breath);
            c.scale(secScale, secScale);
            paint.setShader(secondaryHalo);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(fade * 145f))));
            c.drawCircle(0f, 0f, 1f, paint);
            c.restore();
            paint.setShader(null);

            // 3. Multi-layered soft shockwave rings.
            float wave1 = clamp(t * 1.85f);
            if (wave1 > 0f && wave1 < 1f) {
                float e1 = easeOutCubic(wave1);
                float fade1 = (1f - wave1) * (1f - wave1) * fade;
                float r1 = unit * (0.08f + 0.54f * e1);
                ringPaint.setStrokeWidth(dp(11f * (1f - 0.65f * e1) + 2f));
                ringPaint.setColor(withAlpha(primaryRgb, 0.30f * fade1));
                c.drawCircle(0f, 0f, r1, ringPaint);
                ringPaint.setStrokeWidth(dp(2.2f * (1f - 0.55f * e1) + 0.8f));
                ringPaint.setColor(withAlpha(0xFFFFFF, 0.72f * fade1));
                c.drawCircle(0f, 0f, r1 * 0.96f, ringPaint);
            }

            float wave2 = clamp((t - 0.08f) * 1.65f);
            if (wave2 > 0f && wave2 < 1f) {
                float e2 = easeOutQuart(wave2);
                float tail2 = 1f - wave2;
                float endTaper2 = 1f - smoothstep(0.64f, 1f, wave2);
                float fade2 = smoothstep(0f, 0.08f, wave2) * tail2 * tail2 * endTaper2 * fade;
                float r2 = unit * (0.06f + 0.44f * e2);
                ringPaint.setStrokeWidth(dp(7f * (1f - 0.6f * e2) + 1.5f));
                ringPaint.setColor(withAlpha(secondaryRgb, 0.28f * fade2));
                c.drawCircle(0f, 0f, r2, ringPaint);
                ringPaint.setStrokeWidth(dp(1.4f * (1f - 0.55f * e2) + 0.45f));
                ringPaint.setColor(withAlpha(WARM_GOLD_RGB, 0.55f * fade2));
                c.drawCircle(0f, 0f, r2 * 0.92f, ringPaint);
            }

            // Soft tilted orbital ribbons with glow, filament, and delicate inner specular sheen.
            for (int i = 0; i < 3; i++) {
                float r = unit * (0.21f + i * 0.056f + 0.14f * easeOutCubic(t));
                oval.set(-r, -r * 0.64f, r, r * 0.64f);
                c.save();
                c.rotate(i * 58f + t * (i == 1 ? -76f : 86f));
                float start = t * (i == 1 ? -400f : 350f);
                float sweep = 96f + 22f * breath;
                int rgb = i == 1 ? 0xFFFFFF : i == 0 ? primaryRgb : secondaryRgb;
                ringPaint.setStrokeWidth(dp(4.0f));
                ringPaint.setColor(withAlpha(rgb, 0.18f * fade));
                c.drawArc(oval, start, sweep, false, ringPaint);
                ringPaint.setStrokeWidth(dp(i == 1 ? 1.5f : 1.15f));
                ringPaint.setColor(withAlpha(rgb, (i == 1 ? 0.60f : 0.46f) * fade));
                c.drawArc(oval, start, sweep, false, ringPaint);
                if (fade > 0.02f) {
                    float ir = r * 0.945f;
                    oval.set(-ir, -ir * 0.64f, ir, ir * 0.64f);
                    float sheenStart = start + sweep * (i == 1 ? 0.16f : 0.42f);
                    float sheenSweep = sweep * 0.46f;
                    int sheenRgb = i == 1 ? WARM_GOLD_RGB : i == 0 ? primarySheenRgb : secondarySheenRgb;
                    ringPaint.setStrokeWidth(dp(i == 1 ? 0.85f : 0.65f));
                    ringPaint.setColor(withAlpha(sheenRgb, (i == 1 ? 0.72f : 0.56f) * (0.72f + 0.28f * breath) * fade));
                    c.drawArc(oval, sheenStart, sheenSweep, false, ringPaint);
                }
                c.restore();
            }

            // 4. Crisp initial radial glint rays.
            float rayLife = clamp(t / 0.44f);
            if (rayLife > 0f && rayLife < 1f) {
                float rEase = easeOutQuart(rayLife);
                float rFade = (1f - rayLife) * (1f - rayLife) * fade;
                float stepAngle = TAU / rayCount;
                for (int i = 0; i < rayCount; i++) {
                    boolean major = (i & 1) == 0;
                    float a = i * stepAngle + t * 0.35f;
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    float inner = unit * (0.14f + (major ? 0.18f : 0.14f) * rEase);
                    float len = unit * ((major ? 0.19f : 0.12f) * (1f - 0.65f * rEase));
                    float outer = inner + len;
                    int rgb = major ? (i % 4 == 0 ? 0xFFFFFF : WARM_GOLD_RGB) : primaryRgb;
                    rayPaint.setStrokeWidth(dp(major ? 2.1f : 1.25f) * (1f - 0.45f * rEase));
                    rayPaint.setColor(withAlpha(rgb, (major ? 0.78f : 0.52f) * rFade));
                    c.drawLine(cos * inner, sin * inner, cos * outer, sin * outer, rayPaint);
                }
            }

            // 5. Varied radial star and diamond sparkle burst with individualized twinkle phase.
            for (int base = 0, idx = 0; base < particles.length; base += PARTICLE_STRIDE, idx++) {
                float age = clamp((t - particles[base]) * 1.32f);
                if (age <= 0f || age >= 1f) continue;

                float travel = easeOutCubic(age);
                float angle = particles[base + 1] + travel * (pattern == 0 ? 1.35f : -0.32f);
                float radial = (0.10f + particles[base + 2] * 0.94f) * travel;
                float x = (float) Math.cos(angle) * radial * w * 0.62f;
                float y = (float) Math.sin(angle) * radial * h * 0.68f;
                if (pattern == 1) y += h * 0.34f * age * age;
                if (pattern == 2) x += dp(18f) * (float) Math.sin(age * 11f + particles[base + 4]);

                float twinkle = 0.58f + 0.42f * (float) Math.sin(age * 13f + particles[base + 4]);
                float envelope = smoothstep(0f, 0.14f, age) * (1f - easeOutCubic(clamp((age - 0.42f) / 0.58f)));
                float alpha = fade * envelope * twinkle;
                if (alpha <= 0.015f) continue;

                boolean hero = (idx % 4 == 0);
                boolean micro = (idx % 3 == 1);
                int rgb = idx % 5 == 0 ? 0xFFFFFF
                        : idx % 5 == 1 ? WARM_GOLD_RGB
                        : idx % 2 == 0 ? primaryRgb : secondaryRgb;
                if (micro) {
                    float outerHeat = smoothstep(0.42f, 0.96f, radial);
                    if (outerHeat > 0.01f) {
                        float warmthBias = ((idx * 37) & 15) / 15f;
                        int emberRgb = warmthBias < 0.5f
                                ? blendRgb(WARM_GOLD_RGB, WARM_AMBER_RGB, warmthBias * 2f)
                                : blendRgb(WARM_AMBER_RGB, WARM_ROSE_RGB, (warmthBias - 0.5f) * 2f);
                        rgb = blendRgb(rgb, emberRgb, outerHeat * (0.28f + 0.34f * age));
                    }
                }

                float size = (dp(micro ? 2.4f : hero ? 5.2f : 3.4f) + particles[base + 3] * dp(hero ? 8.5f : 5.5f))
                        * (0.45f + 0.72f * smoothstep(0f, 0.22f, age)) * (1f - 0.35f * age);

                if (hero) {
                    paint.setColor(withAlpha(rgb, alpha * 0.26f));
                    c.drawCircle(x, y, size * 1.45f, paint);
                }

                c.save();
                c.translate(x, y);
                c.rotate(age * 145f * particles[base + 5] + idx * 17f);
                c.scale(size, size);
                paint.setColor(withAlpha(rgb, Math.min(1f, alpha * 1.05f)));
                c.drawPath(micro ? diamond : star, paint);
                c.restore();

                if (hero && size > dp(4f)) {
                    paint.setColor(withAlpha(0xFFFFFF, Math.min(1f, alpha * 0.92f)));
                    c.drawCircle(x, y, size * 0.22f, paint);
                }
            }

            // 6. Gift focal reveal with elastic ease-out-back pop and blended levitation settle.
            float enter = clamp(t * 3.1f);
            float pop = 0.54f + 0.46f * easeOutBack(enter);
            float exitScale = (1f - 0.12f * (1f - exitFade)) * (1f - 0.08f * (1f - dismiss));
            float floatBlend = smoothstep(0.20f, 0.52f, t);
            c.rotate((1f - easeOutCubic(enter)) * -22f + 2.8f * floatBlend * (float) Math.sin(t * 8.5f));
            c.translate(0f, dp(6.5f) * floatBlend * (float) Math.sin(t * 9.5f));

            float radius = unit * 0.228f * pop * exitScale;

            // Soft rim halo keeps darker gifts crisp against the deep radial scrim.
            c.save();
            float rimR = radius * 1.24f;
            c.scale(rimR, rimR);
            paint.setShader(focalHalo);
            paint.setColor(Color.WHITE);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(fade * 215f))));
            c.drawCircle(0f, 0f, 1f, paint);
            c.restore();
            paint.setShader(null);

            paint.setColor(Color.WHITE);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * fade))));
            if (animation != null && animation.hasImageLoaded()) {
                animation.setImageCoords(-radius, -radius, radius * 2f, radius * 2f);
                animation.setAlpha(fade);
                animation.draw(c);
                if (animation.getBitmap() != null) {
                    c.restore();
                    return;
                }
            }
            if (sprite != null && !sprite.isRecycled()) {
                float scale = radius / Math.max(sprite.getWidth(), sprite.getHeight());
                float x = sprite.getWidth() * scale, y = sprite.getHeight() * scale;
                oval.set(-x, -y, x, y);
                c.drawBitmap(sprite, null, oval, paint);
            } else {
                c.save();
                c.scale(radius, radius);
                c.drawPath(star, paint);
                c.restore();
            }
            c.restore();
        }
    }
}
