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
    private static final int SOCKET = 0xe0172430;
    private static final int SOCKET_SHADOW = 0x8a09121a;
    private static final int SOCKET_RIM = 0x6cd8e6f0;
    private static final int SOCKET_SPECULAR = 0x96f4fbff;
    private static final int FILAMENT_WARM = 0xfffffdf0;
    private static final int FILAMENT_ICY = 0xfff2fcff;
    private static final int SHIMMER_TUNGSTEN = 0xffffb85e;
    private static final int SHIMMER_PEARL_ICE = 0xffe6f7ff;
    private static final int SHIMMER_GLACIER = 0xffbceeff;
    private static final int SHIMMER_STARLIGHT = 0xffffecd2;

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
                wire.offset(0f, -wireStroke * 0.24f);
                paint.setStrokeWidth(Math.max(0.45f, wireStroke * 0.36f));
                paint.setColor(CORD_SPECULAR);
                canvas.drawPath(wire, paint);
                wire.offset(0f, wireStroke * 0.24f);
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
                int baseColor = palette[idx];
                int color = baseColor;
                int coreColor = filamentColor;
                float twinkle;
                if (animated) {
                    float freq = TWINKLE_FREQ[i % TWINKLE_FREQ.length];
                    float wave = 0.68f * (float) Math.sin(timeSec * freq + i * 1.93f)
                            + 0.32f * (float) Math.sin(timeSec * (freq * 1.73f) + i * 3.17f);
                    float n = 0.5f + 0.5f * wave;
                    twinkle = 0.62f + 0.38f * n * (0.85f + 0.15f * n);
                    if (!compact) {
                        // Subtle harmonic tungsten-to-icy color temperature shimmer on live full garlands.
                        float tempWave = 0.65f * (float) Math.sin(timeSec * (freq * 0.61f) + i * 2.51f)
                                + 0.35f * (float) Math.sin(timeSec * (freq * 1.19f) + i * 0.87f);
                        if (icy) {
                            color = tempWave >= 0f
                                    ? ColorUtils.blendARGB(baseColor, SHIMMER_GLACIER, tempWave * 0.22f)
                                    : ColorUtils.blendARGB(baseColor, SHIMMER_STARLIGHT, -tempWave * 0.18f);
                            coreColor = tempWave >= 0f
                                    ? ColorUtils.blendARGB(FILAMENT_ICY, SHIMMER_GLACIER, tempWave * 0.18f)
                                    : ColorUtils.blendARGB(FILAMENT_ICY, FILAMENT_WARM, -tempWave * 0.28f);
                        } else {
                            color = tempWave >= 0f
                                    ? ColorUtils.blendARGB(baseColor, SHIMMER_PEARL_ICE, tempWave * 0.20f)
                                    : ColorUtils.blendARGB(baseColor, SHIMMER_TUNGSTEN, -tempWave * 0.20f);
                            coreColor = tempWave >= 0f
                                    ? ColorUtils.blendARGB(FILAMENT_WARM, SHIMMER_PEARL_ICE, tempWave * 0.26f)
                                    : ColorUtils.blendARGB(FILAMENT_WARM, SHIMMER_TUNGSTEN, -tempWave * 0.16f);
                        }
                    }
                } else {
                    twinkle = 0.94f;
                }

                // Smooth radial outer bloom halo (zero per-frame shader allocations).
                float haloR = radius * (compact ? 2.15f : 2.90f + 0.92f * (twinkle - 0.62f));
                paint.setShader(halos[idx]);
                paint.setAlpha(Math.max(0, Math.min(255, Math.round((compact ? 175f : 196f) * twinkle))));
                int haloSave = canvas.save();
                canvas.translate(cx, bulbY);
                canvas.scale(haloR, haloR);
                canvas.drawCircle(0f, 0f, 1f, paint);
                canvas.restoreToCount(haloSave);
                paint.setShader(null);
                paint.setAlpha(255);

                // Lead stem (only when bulb hangs below wire), drawn behind bulb & socket cap.
                if (!compact) {
                    float socketTop = bulbY - radius * 1.40f;
                    if (socketTop > cy + 0.5f) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setColor(icy ? CORD_ICY : CORD_WARM);
                        paint.setStrokeWidth(Math.max(0.65f, radius * 0.24f));
                        canvas.drawLine(cx, cy, cx, socketTop + radius * 0.10f, paint);
                        paint.setStyle(Paint.Style.FILL);
                    }
                }

                // Colored blown-glass bulb body
                paint.setColor(ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(212 + 43 * twinkle)))));
                canvas.drawCircle(cx, bulbY, radius, paint);

                // Specular metallic socket cap seated over the bulb crown (full non-compact garlands).
                if (!compact) {
                    float socketTop = bulbY - radius * 1.40f;
                    float socketBottom = bulbY - radius * 0.68f;
                    // Upper crimp collar + wider lower bezel lip for an unmistakable miniature fixture.
                    paint.setColor(SOCKET);
                    canvas.drawRoundRect(cx - radius * 0.34f, socketTop,
                            cx + radius * 0.34f, socketTop + radius * 0.30f, radius * 0.14f, radius * 0.14f, paint);
                    canvas.drawRoundRect(cx - radius * 0.48f, socketTop + radius * 0.16f,
                            cx + radius * 0.48f, socketBottom, radius * 0.20f, radius * 0.20f, paint);
                    // Crisp top bevel rim.
                    paint.setColor(SOCKET_RIM);
                    canvas.drawRoundRect(cx - radius * 0.38f, socketTop + radius * 0.18f,
                            cx + radius * 0.38f, socketTop + radius * 0.31f, radius * 0.08f, radius * 0.08f, paint);
                    // Left-side anodized vertical specular highlight matching top-left key light.
                    paint.setColor(SOCKET_SPECULAR);
                    canvas.drawRoundRect(cx - radius * 0.30f, socketTop + radius * 0.22f,
                            cx - radius * 0.12f, socketBottom - radius * 0.14f, radius * 0.06f, radius * 0.06f, paint);
                    // Shadow crease + subtle bulb-color bounce light reflecting onto bottom bezel lip.
                    paint.setColor(SOCKET_SHADOW);
                    canvas.drawRect(cx - radius * 0.42f, socketBottom - radius * 0.08f,
                            cx + radius * 0.42f, socketBottom, paint);
                    paint.setColor(ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(92f + 56f * twinkle)))));
                    canvas.drawRect(cx - radius * 0.32f, socketBottom - radius * 0.15f,
                            cx + radius * 0.32f, socketBottom - radius * 0.07f, paint);
                }

                // Incandescent filament core glowing inside the glass (shifts with temperature shimmer).
                paint.setColor(ColorUtils.setAlphaComponent(coreColor, Math.max(0, Math.min(255, Math.round(170 + 85 * twinkle)))));
                canvas.drawCircle(cx, bulbY + radius * 0.08f, Math.max(0.42f, radius * (0.42f + 0.10f * twinkle)), paint);

                // Peak diffraction sparkle glint on animated non-compact garlands
                if (animated && !compact && twinkle > 0.83f) {
                    float glint = Math.min(1f, (twinkle - 0.83f) / 0.17f);
                    float smoothGlint = glint * glint * (3f - 2f * glint);
                    float arm = radius * (1.30f + 1.05f * smoothGlint);
                    float glintAngle = i * 0.43f + timeSec * 0.22f * ((i & 1) == 0 ? 1f : -1f);
                    float ca = (float) Math.cos(glintAngle);
                    float sa = (float) Math.sin(glintAngle);
                    float ax = ca * arm;
                    float ay = sa * arm;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(0.6f, radius * 0.20f));
                    paint.setColor(ColorUtils.setAlphaComponent(coreColor, Math.round(176f * smoothGlint)));
                    canvas.drawLine(cx - ax, bulbY - ay, cx + ax, bulbY + ay, paint);
                    canvas.drawLine(cx + ay, bulbY - ax, cx - ay, bulbY + ax, paint);
                    if (smoothGlint > 0.42f) {
                        float diag = arm * 0.46f;
                        float dx = (ca - sa) * 0.7071f * diag;
                        float dy = (sa + ca) * 0.7071f * diag;
                        paint.setStrokeWidth(Math.max(0.5f, radius * 0.13f));
                        paint.setColor(ColorUtils.setAlphaComponent(color, Math.round(126f * smoothGlint)));
                        canvas.drawLine(cx - dx, bulbY - dy, cx + dx, bulbY + dy, paint);
                        canvas.drawLine(cx + dy, bulbY - dx, cx - dy, bulbY + dx, paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }

                // Crisp top-left glass specular highlight dot (+ subtle lower-right caustic bounce on full garlands)
                paint.setColor(ColorUtils.setAlphaComponent(0xffffffff, Math.max(0, Math.min(255, Math.round(170 + 80 * twinkle)))));
                canvas.drawCircle(cx - radius * 0.28f, bulbY - radius * 0.28f, Math.max(0.38f, radius * 0.26f), paint);
                if (!compact) {
                    paint.setColor(ColorUtils.setAlphaComponent(0xffffffff, Math.max(0, Math.min(255, Math.round(58 + 38 * twinkle)))));
                    canvas.drawCircle(cx + radius * 0.46f, bulbY + radius * 0.42f, Math.max(0.32f, radius * 0.17f), paint);
                }
            }
        } finally {
            canvas.restoreToCount(clip);
        }
    }
}
