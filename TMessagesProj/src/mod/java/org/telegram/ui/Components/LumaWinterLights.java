package org.telegram.ui.Components;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.forkgram.ModPreferenceKeys;

/** An opt-in local festive garland accent. Does not alter the wallpaper, theme, or any message. */
public final class LumaWinterLights {
    private static final int CORD_WARM = 0x909aa7b0;
    private static final int CORD_ICY = 0x909fc8dc;
    private static final int CORD_SPECULAR = 0x48ffffff;
    private static final int SOCKET = 0xd61a2835;
    private static final int SOCKET_RIM = 0x50d4e2ec;
    private static final int FILAMENT_WARM = 0xfffffdf0;
    private static final int FILAMENT_ICY = 0xfff2fcff;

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
    // Distinct per-bulb frequencies so neighboring lights never twinkle in lockstep.
    private static final float[] TWINKLE_FREQ = {
            1.47f, 1.89f, 2.23f, 1.63f, 2.09f, 1.37f, 2.41f,
            1.73f, 2.17f, 1.53f, 2.33f, 1.81f, 1.97f
    };

    private static final class DrawState {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path wire = new Path();
        final LinearGradient glowWarm = new LinearGradient(0f, 0f, 0f, 1f,
                new int[]{0x2effcf7d, 0x18f7c980, 0x0c7ee4ba, 0x00000000},
                new float[]{0f, 0.28f, 0.58f, 1f}, Shader.TileMode.CLAMP);
        final LinearGradient glowIcy = new LinearGradient(0f, 0f, 0f, 1f,
                new int[]{0x327cd8ff, 0x1b8be4ff, 0x0c8ce8d8, 0x00000000},
                new float[]{0f, 0.28f, 0.58f, 1f}, Shader.TileMode.CLAMP);
        final RadialGradient[] warmHalos = buildHalos(WARM_BULBS);
        final RadialGradient[] icyHalos = buildHalos(ICY_BULBS);

        private static RadialGradient[] buildHalos(int[] palette) {
            RadialGradient[] shaders = new RadialGradient[palette.length];
            for (int i = 0; i < palette.length; i++) {
                int c = palette[i];
                shaders[i] = new RadialGradient(0f, 0f, 1f,
                        new int[]{
                                ColorUtils.setAlphaComponent(c, 190),
                                ColorUtils.setAlphaComponent(c, 102),
                                ColorUtils.setAlphaComponent(c, 34),
                                ColorUtils.setAlphaComponent(c, 0)
                        },
                        new float[]{0f, 0.30f, 0.62f, 1f},
                        Shader.TileMode.CLAMP);
            }
            return shaders;
        }
    }

    private static final ThreadLocal<DrawState> STATE = new ThreadLocal<DrawState>() {
        @Override protected DrawState initialValue() {
            return new DrawState();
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

    /** Subtle ambient glow cast by the header garland onto the glass top edge (zero per-frame allocations). */
    public static void drawHeaderGlow(Canvas canvas, float width, float height, float timeSec) {
        if (canvas == null || !(width > 0f) || !(height > 0f) || Float.isInfinite(width) || Float.isInfinite(height)) return;
        DrawState state = STATE.get();
        Paint paint = state.paint;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(isIcy() ? state.glowIcy : state.glowWarm);
        float pulse = timeSec > 0f && !Float.isInfinite(timeSec)
                ? 0.80f + 0.14f * (float) Math.sin(timeSec * 1.15f) + 0.06f * (float) Math.sin(timeSec * 2.41f + 0.8f)
                : 0.92f;
        paint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * pulse))));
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
            DrawState state = STATE.get();
            Paint paint = state.paint;
            Path wire = state.wire;
            boolean icy = isIcy();
            int[] palette = icy ? ICY_BULBS : WARM_BULBS;
            RadialGradient[] halos = icy ? state.icyHalos : state.warmHalos;
            int filamentColor = icy ? FILAMENT_ICY : FILAMENT_WARM;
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
            paint.setShader(null);
            paint.setAlpha(255);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float wireStroke = Math.max(0.75f, AndroidUtilities.dpf2(compact ? 0.55f : 0.90f));
            paint.setStrokeWidth(wireStroke);
            paint.setColor(icy ? CORD_ICY : CORD_WARM);
            canvas.drawPath(wire, paint);
            if (!compact) {
                paint.setStrokeWidth(Math.max(0.45f, wireStroke * 0.38f));
                paint.setColor(CORD_SPECULAR);
                canvas.drawPath(wire, paint);
            }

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
                int idx = i % palette.length;
                int color = palette[idx];
                float twinkle;
                if (animated) {
                    float freq = TWINKLE_FREQ[i % TWINKLE_FREQ.length];
                    float wave = 0.68f * (float) Math.sin(timeSec * freq + i * 1.93f)
                            + 0.32f * (float) Math.sin(timeSec * (freq * 1.73f) + i * 3.17f);
                    float n = 0.5f + 0.5f * wave;
                    twinkle = 0.62f + 0.38f * n * (0.85f + 0.15f * n);
                } else {
                    twinkle = 0.94f;
                }

                // Smooth radial outer bloom halo (zero per-frame shader allocations).
                float haloR = radius * (compact ? 2.15f : 2.95f + 0.55f * (twinkle - 0.62f));
                paint.setShader(halos[idx]);
                paint.setAlpha(Math.max(0, Math.min(255, Math.round((compact ? 175f : 196f) * twinkle))));
                canvas.save();
                canvas.translate(cx, bulbY);
                canvas.scale(haloR, haloR);
                canvas.drawCircle(0f, 0f, 1f, paint);
                canvas.restore();
                paint.setShader(null);
                paint.setAlpha(255);

                // Lead stem (only when bulb hangs below wire) & socket cap
                if (!compact) {
                    float socketTop = bulbY - radius * 1.38f;
                    if (socketTop > cy + 0.5f) {
                        paint.setColor(icy ? CORD_ICY : CORD_WARM);
                        paint.setStrokeWidth(Math.max(0.65f, radius * 0.24f));
                        canvas.drawLine(cx, cy, cx, socketTop + radius * 0.1f, paint);
                    }

                    paint.setColor(SOCKET);
                    canvas.drawRoundRect(cx - radius * 0.44f, socketTop,
                            cx + radius * 0.44f, bulbY - radius * 0.68f, radius * 0.22f, radius * 0.22f, paint);
                    paint.setColor(SOCKET_RIM);
                    canvas.drawRoundRect(cx - radius * 0.34f, socketTop + radius * 0.10f,
                            cx + radius * 0.34f, socketTop + radius * 0.26f, radius * 0.1f, radius * 0.1f, paint);
                }

                // Colored blown-glass bulb body
                paint.setColor(ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(212 + 43 * twinkle)))));
                canvas.drawCircle(cx, bulbY, radius, paint);

                // Warm incandescent filament core glowing inside the glass
                paint.setColor(ColorUtils.setAlphaComponent(filamentColor, Math.max(0, Math.min(255, Math.round(170 + 85 * twinkle)))));
                canvas.drawCircle(cx, bulbY + radius * 0.08f, Math.max(0.42f, radius * (0.42f + 0.10f * twinkle)), paint);

                // Subtle peak sparkle cross-glint on animated non-compact garlands
                if (animated && !compact && twinkle > 0.88f) {
                    float glint = Math.min(1f, (twinkle - 0.88f) / 0.12f);
                    float arm = radius * (1.25f + 0.90f * glint);
                    paint.setStrokeWidth(Math.max(0.6f, radius * 0.20f));
                    paint.setColor(ColorUtils.setAlphaComponent(filamentColor, Math.round(160f * glint)));
                    canvas.drawLine(cx - arm, bulbY, cx + arm, bulbY, paint);
                    canvas.drawLine(cx, bulbY - arm, cx, bulbY + arm, paint);
                }

                // Crisp top-left glass specular highlight dot
                paint.setColor(ColorUtils.setAlphaComponent(0xffffffff, Math.max(0, Math.min(255, Math.round(170 + 80 * twinkle)))));
                canvas.drawCircle(cx - radius * 0.28f, bulbY - radius * 0.28f, Math.max(0.38f, radius * 0.26f), paint);
            }
        } finally {
            canvas.restoreToCount(clip);
        }
    }
}
