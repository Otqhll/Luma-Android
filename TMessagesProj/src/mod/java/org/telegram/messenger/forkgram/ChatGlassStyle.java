package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;

public class ChatGlassStyle {

    private static final float[] BUBBLE_ALPHAS = {1.0f, 0.88f, 0.77f, 0.66f, 0.55f, 0.45f};

    private static volatile boolean initialized;
    private static volatile int cachedBlurStep;
    private static volatile int cachedStyle;
    private static volatile int cachedBubbleStep;

    private static void ensureInit() {
        if (!initialized) {
            SharedPreferences p = MessagesController.getGlobalMainSettings();
            cachedBlurStep = MainScreenBackground.clampStep(p.getInt(PREF_CHAT_BLUR, 0));
            int s = p.getInt(PREF_CHAT_STYLE, MainScreenBackground.STYLE_NORMAL);
            cachedStyle = Math.max(MainScreenBackground.STYLE_NORMAL, Math.min(MainScreenBackground.STYLE_LIQUID, s));
            if (p.contains(PREF_CHAT_BUBBLE_TRANSPARENCY_STEP)) {
                cachedBubbleStep = MainScreenBackground.clampStep(p.getInt(PREF_CHAT_BUBBLE_TRANSPARENCY_STEP, 0));
            } else {
                boolean legacy = p.getBoolean(PREF_CHAT_TRANSLUCENT_BUBBLES, false);
                cachedBubbleStep = legacy ? 3 : 0;
            }
            initialized = true;
        }
    }

    static void invalidateCache() {
        initialized = false;
    }

    public static int getBlurStep() {
        ensureInit();
        return cachedBlurStep;
    }

    public static int getStyle() {
        ensureInit();
        return cachedStyle;
    }

    public static int getBubbleTransparencyStep() {
        ensureInit();
        return cachedBubbleStep;
    }

    public static float getBubbleAlphaFactor() {
        ensureInit();
        return BUBBLE_ALPHAS[MainScreenBackground.clampStep(cachedBubbleStep)];
    }

    public static boolean isTranslucentBubbles() {
        ensureInit();
        return cachedBubbleStep > 0;
    }

    public static void setBlurStep(int step) {
        ensureInit();
        cachedBlurStep = MainScreenBackground.clampStep(step);
        MessagesController.getGlobalMainSettings().edit().putInt(PREF_CHAT_BLUR, cachedBlurStep).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setStyle(int style) {
        ensureInit();
        cachedStyle = Math.max(MainScreenBackground.STYLE_NORMAL, Math.min(MainScreenBackground.STYLE_LIQUID, style));
        MessagesController.getGlobalMainSettings().edit().putInt(PREF_CHAT_STYLE, cachedStyle).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setBubbleTransparencyStep(int step) {
        ensureInit();
        cachedBubbleStep = MainScreenBackground.clampStep(step);
        MessagesController.getGlobalMainSettings().edit()
                .putInt(PREF_CHAT_BUBBLE_TRANSPARENCY_STEP, cachedBubbleStep)
                .putBoolean(PREF_CHAT_TRANSLUCENT_BUBBLES, cachedBubbleStep > 0)
                .apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setTranslucentBubbles(boolean enabled) {
        setBubbleTransparencyStep(enabled ? 3 : 0);
    }
}
