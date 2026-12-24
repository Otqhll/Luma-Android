package org.telegram.ui.Components;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.forkgram.ModPreferenceKeys;

/** An opt-in local festive garland accent. Does not alter the wallpaper, theme, or any message. */
public final class LumaWinterLights {
    private static final int CORD_WARM = 0x8a95a3ad;
    private static final int CORD_ICY = 0x8a9bc4d8;
    private static final int SOCKET = 0xcc1d2c3a;

    // Warm festive champagne/pine palette
    private static final int[] WARM_BULBS = {
            0xffffd27d, // champagne gold
            0xff7ef0c4, // pine mint
            0xffff9e82, // soft coral
            0xfffff1d0, // warm pearl
    };
    // Cool glacial aurora palette
    private static final int[] ICY_BULBS = {
            0xff8be4ff, // glacier blue
            0xffeaf9ff, // frost white
            0xff95f5dc, // aurora mint
            0xff9ec2ff, // winter sapphire
    };

    private static final ThreadLocal<Paint> PAINT = new ThreadLocal<Paint>() {
        @Override protected Paint initialValue() {
            return new Paint(Paint.ANTI_ALIAS_FLAG);
        }
    };
    private static final ThreadLocal<Path> WIRE = new ThreadLocal<Path>() {
        @Override protected Path initialValue() {
            return new Path();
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
        if (callback == null) return () -> {};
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

    private static volatile LinearGradient glowWarm;
    private static volatile LinearGradient glowIcy;

    /** Subtle ambient glow cast by the header garland onto the glass top edge (zero per-frame allocations). */
    public static void drawHeaderGlow(Canvas canvas, float width, float height, float timeSec) {
        if (canvas == null || !(width > 0f) || !(height > 0f) || Float.isInfinite(width) || Float.isInfinite(height)) return;
        Paint paint = PAINT.get();
        boolean icy = isIcy();
        LinearGradient shader;
        if (icy) {
            if (glowIcy == null) {
                glowIcy = new LinearGradient(0f, 0f, 0f, 1f,
                        new int[]{0x2a7cd8ff, 0x128ce8d8, 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            }
            shader = glowIcy;
        } else {
            if (glowWarm == null) {
                glowWarm = new LinearGradient(0f, 0f, 0f, 1f,
                        new int[]{0x26ffcf7d, 0x107ee4ba, 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            }
            shader = glowWarm;
        }
        float pulse = timeSec > 0f && !Float.isInfinite(timeSec)
                ? 0.80f + 0.20f * (float) Math.sin(timeSec * 1.15f) : 0.92f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(shader);
        paint.setAlpha(Math.round(255f * pulse));
        int save = canvas.save();
        canvas.scale(1f, height);
        canvas.drawRect(0f, 0f, width, 1f, paint);
        canvas.restoreToCount(save);
        paint.setShader(null);
        paint.setAlpha(255);
    }

    /** Draws a delicate draped fairy-light garland in [0,width] × [0,height], with no opaque pill box. */
    public static void draw(Canvas canvas, float width, float height) {
        draw(canvas, width, height, 0f);
    }

    /** Optional animated phase in seconds for gentle twinkling header garlands. Zero keeps bulbs steady. */
    public static void draw(Canvas canvas, float width, float height, float timeSec) {
        if (canvas == null || !(width >= AndroidUtilities.dpf2(12)) || !(height >= AndroidUtilities.dpf2(3))
                || Float.isInfinite(width) || Float.isInfinite(height)) return;
        final int clip = canvas.save();
        try {
            canvas.clipRect(0, 0, width, height);
            Paint paint = PAINT.get();
            Path wire = WIRE.get();
            boolean icy = isIcy();
            int[] palette = icy ? ICY_BULBS : WARM_BULBS;
            boolean compact = height < AndroidUtilities.dpf2(6.5f) || width < AndroidUtilities.dpf2(46);

            int lights;
            if (width < AndroidUtilities.dpf2(40)) lights = 3;
            else if (width < AndroidUtilities.dpf2(105)) lights = 7;
            else if (width < AndroidUtilities.dpf2(170)) lights = 11;
            else lights = 13;

            float sag = compact ? height * 0.16f : Math.min(height * 0.36f, AndroidUtilities.dpf2(4.2f));
            float baseTop = compact ? height * 0.34f : Math.max(AndroidUtilities.dpf2(1.4f), height * 0.24f);
            float spacing = width / (lights + 1);
            float radius = compact
                    ? Math.min(height * 0.27f, Math.min(spacing * 0.24f, AndroidUtilities.dpf2(1.45f)))
                    : Math.min(height * 0.20f, Math.min(spacing * 0.20f, AndroidUtilities.dpf2(2.15f)));

            // Curved festoon wire across the garland span
            wire.rewind();
            float startX = spacing * 0.4f;
            float endX = width - startX;
            wire.moveTo(startX, baseTop);
            if (compact) {
                wire.quadTo(width * 0.5f, baseTop + sag, endX, baseTop);
            } else {
                float midX = width * 0.5f;
                wire.quadTo((startX + midX) * 0.5f, baseTop + sag, midX, baseTop + sag * 0.22f);
                wire.quadTo((midX + endX) * 0.5f, baseTop + sag, endX, baseTop);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(Math.max(0.75f, AndroidUtilities.dpf2(compact ? 0.55f : 0.85f)));
            paint.setColor(icy ? CORD_ICY : CORD_WARM);
            canvas.drawPath(wire, paint);

            boolean animated = timeSec > 0f && !Float.isInfinite(timeSec);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < lights; i++) {
                float cx = (i + 1) * spacing;
                float t = (cx - startX) / Math.max(1f, endX - startX);
                float cy;
                if (compact) {
                    cy = (1 - t) * (1 - t) * baseTop + 2 * (1 - t) * t * (baseTop + sag) + t * t * baseTop;
                } else {
                    float localT = t < 0.5f ? t * 2f : (t - 0.5f) * 2f;
                    float y0 = t < 0.5f ? baseTop : baseTop + sag * 0.22f;
                    float y2 = t < 0.5f ? baseTop + sag * 0.22f : baseTop;
                    float y1 = baseTop + sag;
                    cy = (1 - localT) * (1 - localT) * y0 + 2 * (1 - localT) * localT * y1 + localT * localT * y2;
                }
                float drop = compact ? 0f : radius * 1.15f;
                float bulbY = Math.min(height - radius * 1.45f, cy + drop);
                int color = palette[i % palette.length];
                float twinkle = animated
                        ? 0.70f + 0.30f * (float) Math.sin(timeSec * (1.8f + (i % 4) * 0.43f) + i * 1.93f)
                        : 1f;

                // Soft outer ambient halo
                paint.setColor(ColorUtils.setAlphaComponent(color, Math.round((compact ? 70 : 68) * twinkle)));
                canvas.drawCircle(cx, bulbY, radius * (compact ? 1.8f : 2.35f + 0.35f * (twinkle - 0.7f)), paint);

                // Inner warm bloom
                paint.setColor(ColorUtils.setAlphaComponent(color, Math.round(136 * twinkle)));
                canvas.drawCircle(cx, bulbY, radius * 1.44f, paint);

                // Socket cap on non-compact garlands
                if (!compact) {
                    paint.setColor(SOCKET);
                    canvas.drawRoundRect(cx - radius * 0.42f, bulbY - radius * 1.38f,
                            cx + radius * 0.42f, bulbY - radius * 0.72f, radius * 0.2f, radius * 0.2f, paint);
                }

                // Lit bulb body
                paint.setColor(ColorUtils.setAlphaComponent(color, Math.round(215 + 40 * twinkle)));
                canvas.drawCircle(cx, bulbY, radius, paint);

                // Crisp specular highlight dot inside bulb
                paint.setColor(ColorUtils.setAlphaComponent(0xffffffff, Math.round(165 + 75 * twinkle)));
                canvas.drawCircle(cx - radius * 0.24f, bulbY - radius * 0.24f, Math.max(0.45f, radius * 0.34f), paint);
            }
        } finally {
            canvas.restoreToCount(clip);
        }
    }
}
