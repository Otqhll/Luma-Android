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
                if (scale == 1f) still = frame.copy(Bitmap.Config.ARGB_8888, false);
            } else {
                still = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                new Canvas(still).drawBitmap(frame, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
            }
        }
        Bitmap sprite = still;
        // Allow the original click to present its sheet first, then animate above that window.
        AndroidUtilities.runOnUIThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() || !enabled() || !activity.getWindow().getDecorView().isShown()) return;
            Dialog previous = active.get();
            if (previous != null && previous.isShowing()) previous.dismiss();
            Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
            Window window = dialog.getWindow();
            if (window == null) return;
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DialogCapturePolicy.inherit(dialog, activity, protectedSource);
            window.setWindowAnimations(0);
            Reveal layer = new Reveal(activity, sprite, seed, account, document);
            layer.setContentDescription(getString(R.string.Close));
            layer.setOnClickListener(v -> dialog.dismiss());
            dialog.setContentView(layer);
            ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
            clock.setDuration(1760);
            clock.setInterpolator(new LinearInterpolator());
            clock.addUpdateListener(a -> {
                layer.phase = a.getAnimatedFraction();
                layer.invalidate();
            });
            clock.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (dialog.isShowing()) dialog.dismiss();
                }
            });
            dialog.setOnDismissListener(d -> {
                clock.removeAllListeners();
                clock.cancel();
            });
            try {
                dialog.show();
                active = new WeakReference<>(dialog);
                clock.start();
            } catch (WindowManager.BadTokenException ignored) {
                // Activity closed between the tap and the first frame.
            }
        }, 100);
    }

    private static final class Reveal extends View {
        private final Bitmap sprite;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF oval = new RectF();
        private final Path star = new Path();
        private final float[] particles;
        private final ImageReceiver animation;
        private final int primary, secondary;
        private final int pattern;
        private final RadialGradient halo;
        private float phase;

        Reveal(Activity activity, Bitmap sprite, int seed, int account, TLRPC.Document document) {
            super(activity);
            this.sprite = sprite;
            boolean lite = SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW;
            particles = new float[(lite ? 32 : 76) * 4];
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
            primary = Color.HSVToColor(new float[]{hue, .64f, 1f});
            secondary = Color.HSVToColor(new float[]{(hue + 62f) % 360f, .58f, 1f});
            halo = new RadialGradient(0, 0, 1, new int[]{primary, primary & 0xffffff | 0x64000000, 0},
                    new float[]{0, .42f, 1f}, Shader.TileMode.CLAMP);
            for (int i = 0; i < particles.length; i++) particles[i] = rng.nextFloat();
            star.moveTo(0, -1);
            star.quadTo(.12f, -.1f, .78f, 0);
            star.quadTo(.12f, .1f, 0, 1);
            star.quadTo(-.12f, .1f, -.78f, 0);
            star.quadTo(-.12f, -.1f, 0, -1);
            star.close();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (animation != null) animation.onAttachedToWindow();
        }

        @Override protected void onDetachedFromWindow() {
            if (animation != null) animation.onDetachedFromWindow();
            super.onDetachedFromWindow();
        }

        private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

        @Override protected void onDraw(Canvas c) {
            float t = phase, fade = clamp(t * 8) * clamp((1f - t) * 5);
            int w = getWidth(), h = getHeight();
            float unit = Math.min(w, h);
            c.drawColor(Color.argb((int) (209 * fade), 7, 8, 24));
            c.translate(w * .5f, h * .48f);
            c.save();
            float s = unit * (.42f + .23f * (float) Math.sin(t * Math.PI));
            c.scale(s, s);
            paint.setShader(halo);
            paint.setAlpha((int) (fade * 190));
            c.drawCircle(0, 0, 1, paint);
            c.restore();
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 3; i++) {
                float r = unit * (.23f + i * .055f + .12f * t);
                oval.set(-r, -r * .66f, r, r * .66f);
                c.save();
                c.rotate(i * 60 + t * 80);
                paint.setColor(i == 1 ? Color.WHITE : secondary);
                paint.setAlpha((int) (fade * 150));
                paint.setStrokeWidth(dp(1 + i % 2));
                c.drawArc(oval, t * (i == 1 ? -430 : 380), 106, false, paint);
                c.restore();
            }
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < particles.length; i += 4) {
                float age = clamp((t - particles[i] * .22f) * 1.28f);
                float angle = particles[i + 1] * 6.2832f + age * (pattern == 0 ? 1.5f : -.34f);
                float radius = (.13f + particles[i + 2] * .99f) * age * (2 - age);
                float x = (float) Math.cos(angle) * radius * w * .65f;
                float y = (float) Math.sin(angle) * radius * h * .72f;
                if (pattern == 1) y += h * .39f * age * age;
                if (pattern == 2) x += dp(20) * Math.sin(age * 12 + i);
                paint.setColor(i % 12 == 0 ? Color.WHITE : i % 8 == 0 ? primary : secondary);
                paint.setAlpha((int) (fade * 255 * Math.sin(age * 3.14159f)));
                float size = dp(3) + particles[i + 3] * dp(9);
                c.save();
                c.translate(x, y);
                c.rotate(age * 170 + i);
                c.scale(size, size);
                c.drawPath(star, paint);
                c.restore();
            }
            float enter = clamp(t * 3.2f);
            float pop = 1 + (float) Math.sin(enter * 4.35f - 1.57f) * (1 - enter) * (1 - enter);
            c.rotate((1 - enter) * -28 + 3 * (float) Math.sin(t * 9));
            c.translate(0, dp(7) * (float) Math.sin(t * 10));
            paint.setColor(Color.WHITE);
            paint.setAlpha((int) (255 * fade));
            float radius = unit * .226f * pop * (.9f + .1f * fade);
            if (animation != null && animation.hasImageLoaded()) {
                animation.setImageCoords(-radius, -radius, radius * 2, radius * 2);
                animation.setAlpha(fade);
                animation.draw(c);
                if (animation.getBitmap() != null) return;
            }
            if (sprite != null) {
                float scale = radius / Math.max(sprite.getWidth(), sprite.getHeight());
                float x = sprite.getWidth() * scale, y = sprite.getHeight() * scale;
                oval.set(-x, -y, x, y);
                c.drawBitmap(sprite, null, oval, paint);
            } else {
                c.scale(radius, radius);
                c.drawPath(star, paint);
            }
        }
    }
}
