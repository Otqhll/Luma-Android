package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;

public class ChatGlassStyle {

    private static final float[] BUBBLE_ALPHAS = {1.0f, 0.89f, 0.79f, 0.69f, 0.59f, 0.50f};

    private static final Object LOCK = new Object();
    private static volatile boolean initialized;
    private static volatile int cachedBlurStep;
    private static volatile int cachedStyle;
    private static volatile int cachedBubbleStep;

    private static int clampStyle(int style) {
        return Math.max(MainScreenBackground.STYLE_NORMAL, Math.min(MainScreenBackground.STYLE_LIQUID, style));
    }

    private static int safeInt(SharedPreferences p, String key, int def) {
        try {
            return p.getInt(key, def);
        } catch (ClassCastException ignored) {
            // Reset corrupted integer preference on next write.
            return def;
        }
    }

    private static boolean safeBoolean(SharedPreferences p, String key, boolean def) {
        try {
            return p.getBoolean(key, def);
        } catch (ClassCastException ignored) {
            // Reset corrupted boolean preference on next write.
            return def;
        }
    }

    private static void ensureInit() {
        if (initialized) return;
        synchronized (LOCK) {
            if (initialized) return;
            SharedPreferences p = MessagesController.getGlobalMainSettings();
            if (p == null) return;
            cachedBlurStep = MainScreenBackground.clampStep(safeInt(p, PREF_CHAT_BLUR, 0));
            cachedStyle = clampStyle(safeInt(p, PREF_CHAT_STYLE, MainScreenBackground.STYLE_NORMAL));
            if (p.contains(PREF_CHAT_BUBBLE_TRANSPARENCY_STEP)) {
                cachedBubbleStep = MainScreenBackground.clampStep(safeInt(p, PREF_CHAT_BUBBLE_TRANSPARENCY_STEP, 0));
            } else {
                cachedBubbleStep = safeBoolean(p, PREF_CHAT_TRANSLUCENT_BUBBLES, false) ? 3 : 0;
            }
            initialized = true;
        }
    }

    static void invalidateCache() {
        synchronized (LOCK) {
            initialized = false;
        }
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
        int clamped = MainScreenBackground.clampStep(step);
        synchronized (LOCK) {
            if (initialized && cachedBlurStep == clamped) return;
            cachedBlurStep = clamped;
        }
        SharedPreferences p = MessagesController.getGlobalMainSettings();
        if (p != null) p.edit().putInt(PREF_CHAT_BLUR, clamped).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setStyle(int style) {
        ensureInit();
        int clamped = clampStyle(style);
        synchronized (LOCK) {
            if (initialized && cachedStyle == clamped) return;
            cachedStyle = clamped;
        }
        SharedPreferences p = MessagesController.getGlobalMainSettings();
        if (p != null) p.edit().putInt(PREF_CHAT_STYLE, clamped).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setBubbleTransparencyStep(int step) {
        ensureInit();
        int clamped = MainScreenBackground.clampStep(step);
        synchronized (LOCK) {
            if (initialized && cachedBubbleStep == clamped) return;
            cachedBubbleStep = clamped;
        }
        SharedPreferences p = MessagesController.getGlobalMainSettings();
        if (p != null) {
            p.edit()
                    .putInt(PREF_CHAT_BUBBLE_TRANSPARENCY_STEP, clamped)
                    .putBoolean(PREF_CHAT_TRANSLUCENT_BUBBLES, clamped > 0)
                    .apply();
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.chatGlassStyleChangedFork);
    }

    public static void setTranslucentBubbles(boolean enabled) {
        setBubbleTransparencyStep(enabled ? 3 : 0);
    }
}
