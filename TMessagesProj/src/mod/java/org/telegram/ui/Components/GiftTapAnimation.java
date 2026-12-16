package org.telegram.ui.Components;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;

import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.PersonalOption;

/** Replay the asset already bound by Telegram, without taking over list click handling. */
public final class GiftTapAnimation {
    private GiftTapAnimation() {}

    public static void bind(BackupImageView image) {
        image.setContentDescription(getString(R.string.ModGiftReplay));
        image.setOnClickListener(v -> play(image));
    }

    private static boolean enabled() {
        return PersonalOption.GIFT_ANIMATIONS.enabled() && SharedConfig.animationsEnabled()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    public static void play(BackupImageView image) {
        if (!enabled() || !image.isShown()) return;
        restart(image.getImageReceiver());
        // Also give static and still-loading gifts feedback. Leave layout and transition scales intact.
        ScaleAnimation pulse = new ScaleAnimation(1f, 0.88f, 1f, 0.88f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        pulse.setInterpolator(t -> (float) Math.sin(Math.PI * t));
        pulse.setDuration(240);
        image.startAnimation(pulse);
    }

    public static void replay(ImageReceiver receiver) {
        if (receiver != null && enabled()) restart(receiver);
    }

    private static void restart(ImageReceiver receiver) {
        RLottieDrawable lottie = receiver.getLottieAnimation();
        if (lottie != null) {
            lottie.setCurrentFrame(0, true);
            if (!lottie.isRunning()) lottie.restart(true);
        } else {
            AnimatedFileDrawable video = receiver.getAnimation();
            if (video != null && receiver.isAllowStartAnimation()) {
                video.seekTo(0, false);
                receiver.startAnimation();
            }
        }
    }
}
