package org.telegram.ui.Components;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.forkgram.ModPreferenceKeys;

/** An opt-in local accent. Does not alter the wallpaper, theme, or any message. */
public final class LumaWinterLights {
    private static final int PAPER = 0xff142333;
    private static final int CORD = 0xff738491;
    private static final int MINT = 0xff8ef0c8;
    private static final int GOLD = 0xffffce7e;
    private static final int ICE = 0xff8dddff;
    private static final int FROST = 0xffe0f7ff;
    private static final ThreadLocal<Paint> PAINT = new ThreadLocal<Paint>() {
        @Override protected Paint initialValue() {
            return new Paint(Paint.ANTI_ALIAS_FLAG);
        }
    };

    private LumaWinterLights() {}

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }

    private static boolean setting(String key) {
        try {
            return prefs().getBoolean(key, false);
        } catch (ClassCastException ignored) {
            // An unsupported imported value must not opt in or crash the UI.
            return false;
        }
    }

    public static boolean isEnabled() {
        return setting(ModPreferenceKeys.PREF_WINTER_LIGHTS);
    }

    public static boolean isIcy() {
        return setting(ModPreferenceKeys.PREF_WINTER_LIGHTS_ICE);
    }

    public static void setEnabled(boolean enabled) {
        prefs().edit().putBoolean(ModPreferenceKeys.PREF_WINTER_LIGHTS, enabled).apply();
    }

    public static void setIcy(boolean enabled) {
        prefs().edit().putBoolean(ModPreferenceKeys.PREF_WINTER_LIGHTS_ICE, enabled).apply();
    }

    /** Observe while attached. Run the returned callback when detaching or destroying the screen. */
    public static Runnable observe(Runnable callback) {
        SharedPreferences store = prefs();
        SharedPreferences.OnSharedPreferenceChangeListener observer = (ignored, key) -> {
            if (key == null || ModPreferenceKeys.PREF_WINTER_LIGHTS.equals(key)
                    || ModPreferenceKeys.PREF_WINTER_LIGHTS_ICE.equals(key)) {
                callback.run();
            }
        };
        store.registerOnSharedPreferenceChangeListener(observer);
        return () -> store.unregisterOnSharedPreferenceChangeListener(observer);
    }

    /** Draws in [0,width] × [0,height], with no animation or view state. Caller gates opt-in. */
    public static void draw(Canvas canvas, float width, float height) {
        if (!(width >= AndroidUtilities.dpf2(12)) || !(height >= AndroidUtilities.dpf2(3))
                || Float.isInfinite(width) || Float.isInfinite(height)) return;
        final int clip = canvas.save();
        try {
            // Native Skia may antialias a rounded edge just outside its bounds.
            // Keep the decorative layer off neighboring controls even at small sizes.
            canvas.clipRect(0, 0, width, height);
            Paint paint = PAINT.get();
            boolean icy = isIcy();
            float middle = height * .5f;
            paint.setColor(PAPER);
            canvas.drawRoundRect(0, 0, width, height, middle, middle, paint);
            int lights = width < AndroidUtilities.dpf2(46) ? 3 : 7;
            float spacing = width / (lights + 1);
            float radius = Math.min(height * .24f, Math.min(spacing * .27f, AndroidUtilities.dpf2(1.7f)));
            paint.setColor(CORD);
            canvas.drawLine(spacing, middle, width - spacing, middle, paint);
            for (int i = 0; i < lights; i++) {
                boolean first = (i & 1) == 0;
                paint.setColor(first ? (icy ? ICE : MINT) : (icy ? FROST : GOLD));
                float y = lights == 3 ? middle : middle + (first ? -.48f : .48f) * radius;
                canvas.drawCircle((i + 1) * spacing, y, radius, paint);
            }
        } finally {
            canvas.restoreToCount(clip);
        }
    }
}
