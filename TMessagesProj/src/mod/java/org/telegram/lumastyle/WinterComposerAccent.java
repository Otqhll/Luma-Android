package org.telegram.lumastyle;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LumaWinterLights;

/** Delicate translucent frost rim, ambient glow, and garland trim inside the composer island. */
public final class WinterComposerAccent {
    private static final Paint INK = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path SPARKLE = new Path();
    private static final Path CORD = new Path();
    private static final RectF RECT = new RectF();
    private static final Matrix MATRIX = new Matrix();
    private static final LinearGradient[] GLOW_SHADERS = new LinearGradient[4];
    private static final LinearGradient[] EDGE_SHADERS = new LinearGradient[4];
    private static final LinearGradient[] CAUSTIC_SHADERS = new LinearGradient[4];
    private static final float[] GLOW_STOPS = {0f, 0.22f, 0.48f};
    private static final float[] EDGE_STOPS = {0f, 0.28f, 0.65f, 1f};
    private static final float[] CAUSTIC_STOPS = {0f, 0.36f, 0.78f};
    private static final int[] ICY_COLORS_DARK = {0xff8ce8ff, 0xffeefaff, 0xff98f5df, 0xffeefaff, 0xff8ce8ff};
    private static final int[] ICY_COLORS_LIGHT = {0xff2da3d4, 0xff5ac2ea, 0xff2bb598, 0xff5ac2ea, 0xff2da3d4};
    private static final int[] WARM_COLORS_DARK = {0xffffd27d, 0xff7ef0c4, 0xfffff1d0, 0xffffa987, 0xffffd27d};
    private static final int[] WARM_COLORS_LIGHT = {0xffd99326, 0xff2ab084, 0xffe6a93c, 0xffd97352, 0xffd99326};
    private static final float[] OFFSETS = {-0.76f, -0.38f, 0f, 0.38f, 0.76f};

    private WinterComposerAccent() {}

    public static void draw(Canvas canvas, Rect island) {
        final float density = AndroidUtilities.density;
        if (canvas == null || island == null || !(density > 0f) || Float.isInfinite(density)
                || island.width() < 144f * density || island.height() < 36f * density) {
            return;
        }
        final boolean icy = LumaWinterLights.isIcy();
        final boolean dark = Theme.isCurrentThemeDark();
        final int slot = (icy ? 2 : 0) | (dark ? 1 : 0);
        final float w = island.width();
        final float h = island.height();
        final float rad = Math.min(ConversationIsland.radiusPx(), h * 0.5f);

        RECT.set(island);
        MATRIX.setScale(w, h);
        MATRIX.postTranslate(RECT.left, RECT.top);

        // Soft ambient top wash fading cleanly into the composer glass.
        LinearGradient glow = getGlowShader(slot, icy, dark);
        glow.setLocalMatrix(MATRIX);
        INK.setStyle(Paint.Style.FILL);
        INK.setColor(0xffffffff);
        INK.setShader(glow);
        canvas.drawRoundRect(RECT, rad, rad, INK);

        // Frosty specular perimeter edge inset by half stroke so corners never clip.
        final int rimStrength = CustomUiConfig.isCustomMode() && CustomUiConfig.isBubbleGlassRim()
                ? CustomUiConfig.getBubbleRimStrength() : 2;
        float edgeW = AndroidUtilities.dpf2(dark ? 0.9f : 0.85f);
        float half = edgeW * 0.5f;
        RECT.inset(half, half);
        if (RECT.width() > 0f && RECT.height() > 0f) {
            float innerRad = Math.max(0f, rad - half);
            LinearGradient edge = getEdgeShader(slot, icy, dark);
            edge.setLocalMatrix(MATRIX);
            INK.setStyle(Paint.Style.STROKE);
            INK.setStrokeWidth(edgeW);
            INK.setColor(0xffffffff);
            INK.setAlpha(rimStrength <= 2 ? (dark ? 215 : 205) : 255);
            INK.setShader(edge);
            canvas.drawRoundRect(RECT, innerRad, innerRad, INK);

            // Subtle opposite-corner caustic bounce only at high strength (strength >= 4).
            if (rimStrength >= 4) {
                LinearGradient caustic = getCausticShader(slot, icy, dark);
                caustic.setLocalMatrix(MATRIX);
                INK.setAlpha(rimStrength == 5 ? 255 : 178);
                INK.setShader(caustic);
                canvas.drawRoundRect(RECT, innerRad, innerRad, INK);
            }
        }
        INK.setShader(null);
        INK.setAlpha(255);

        final float cx = island.exactCenterX();
        final float topY = island.top + 2.3f * density;
        final float span = Math.min(34f * density, w * 0.24f);
        final float sag = 2.6f * density;

        // Ultra-fine curved silver/frost wire
        CORD.rewind();
        CORD.moveTo(cx - span, topY);
        CORD.quadTo(cx, topY + sag, cx + span, topY);
        INK.setStyle(Paint.Style.STROKE);
        INK.setStrokeWidth(0.75f * density);
        INK.setStrokeCap(Paint.Cap.ROUND);
        INK.setColor(icy ? (dark ? 0x62a8dcf0 : 0x5c3e9ec4) : (dark ? 0x5ccbd6de : 0x528f9aa3));
        canvas.drawPath(CORD, INK);

        INK.setStyle(Paint.Style.FILL);
        int[] colors = icy ? (dark ? ICY_COLORS_DARK : ICY_COLORS_LIGHT)
                : (dark ? WARM_COLORS_DARK : WARM_COLORS_LIGHT);
        int haloAlpha = dark ? 74 : 52;
        int coreHaloAlpha = dark ? 116 : 86;
        int glintColor = dark ? 0xdcffffff : 0xb8ffffff;
        for (int i = 0; i < OFFSETS.length; i++) {
            float offset = OFFSETS[i];
            float t = (offset + 1f) * 0.5f;
            float x = cx + offset * span;
            float y = (1f - t) * (1f - t) * topY + 2f * (1f - t) * t * (topY + sag) + t * t * topY;
            int col = colors[i];
            if (i == 2) {
                // Center 4-point sparkle star with layered ambient halo.
                float starR = 2.7f * density;
                float sy = y + 0.3f * density;
                INK.setColor(ColorUtils.setAlphaComponent(col, haloAlpha));
                canvas.drawCircle(x, sy, starR * 1.5f, INK);
                INK.setColor(ColorUtils.setAlphaComponent(col, coreHaloAlpha));
                canvas.drawCircle(x, sy, starR * 0.92f, INK);
                drawSparkle(canvas, x, sy, starR, col);
                INK.setColor(glintColor);
                canvas.drawCircle(x, sy, starR * 0.24f, INK);
            } else {
                float r = 1.05f * density;
                float by = y + 0.4f * density;
                INK.setColor(ColorUtils.setAlphaComponent(col, haloAlpha));
                canvas.drawCircle(x, by, r * 2.2f, INK);
                INK.setColor(ColorUtils.setAlphaComponent(col, coreHaloAlpha));
                canvas.drawCircle(x, by, r * 1.45f, INK);
                INK.setColor(col);
                canvas.drawCircle(x, by, r, INK);
                INK.setColor(glintColor);
                canvas.drawCircle(x - r * 0.24f, y + 0.16f * density, r * 0.36f, INK);
            }
        }
        INK.setAlpha(255);
    }

    private static LinearGradient getGlowShader(int slot, boolean icy, boolean dark) {
        LinearGradient shader = GLOW_SHADERS[slot];
        if (shader == null) {
            int[] colors;
            if (icy) {
                colors = dark ? new int[]{0x307adfff, 0x168deedd, 0x00000000}
                        : new int[]{0x2856bfe0, 0x105cd8c8, 0x00000000};
            } else {
                colors = dark ? new int[]{0x2bffcf7d, 0x127ee4ba, 0x00000000}
                        : new int[]{0x24d99b38, 0x0e45b892, 0x00000000};
            }
            shader = new LinearGradient(0f, 0f, 0f, 1f, colors, GLOW_STOPS, Shader.TileMode.CLAMP);
            GLOW_SHADERS[slot] = shader;
        }
        return shader;
    }

    private static LinearGradient getEdgeShader(int slot, boolean icy, boolean dark) {
        LinearGradient shader = EDGE_SHADERS[slot];
        if (shader == null) {
            int[] colors;
            if (icy) {
                colors = dark ? new int[]{0x90d9f6ff, 0x528ae2ff, 0x1c92e8dc, 0x0a92e8dc}
                        : new int[]{0x783faad4, 0x3a58c2e0, 0x125cd0be, 0x065cd0be};
            } else {
                colors = dark ? new int[]{0x84fff2d4, 0x46ffd27d, 0x1688e8c0, 0x0888e8c0}
                        : new int[]{0x68cf9538, 0x30e0aa48, 0x1050b592, 0x0450b592};
            }
            shader = new LinearGradient(0f, 0f, 0f, 1f, colors, EDGE_STOPS, Shader.TileMode.CLAMP);
            EDGE_SHADERS[slot] = shader;
        }
        return shader;
    }

    private static LinearGradient getCausticShader(int slot, boolean icy, boolean dark) {
        LinearGradient shader = CAUSTIC_SHADERS[slot];
        if (shader == null) {
            int[] colors;
            if (icy) {
                colors = dark ? new int[]{0x58dcf8ff, 0x2278deff, 0x0078deff}
                        : new int[]{0x3652b8df, 0x1652b8df, 0x0052b8df};
            } else {
                colors = dark ? new int[]{0x4effeac0, 0x1effcc74, 0x00ffcc74}
                        : new int[]{0x32d89d3e, 0x14d89d3e, 0x00d89d3e};
            }
            shader = new LinearGradient(1f, 1f, 0.46f, 0.56f, colors, CAUSTIC_STOPS, Shader.TileMode.CLAMP);
            CAUSTIC_SHADERS[slot] = shader;
        }
        return shader;
    }

    private static void drawSparkle(Canvas canvas, float x, float y, float r, int color) {
        float waist = r * 0.26f;
        SPARKLE.rewind();
        SPARKLE.moveTo(x, y - r);
        SPARKLE.quadTo(x + waist, y - waist, x + r, y);
        SPARKLE.quadTo(x + waist, y + waist, x, y + r);
        SPARKLE.quadTo(x - waist, y + waist, x - r, y);
        SPARKLE.quadTo(x - waist, y - waist, x, y - r);
        SPARKLE.close();
        INK.setColor(color);
        canvas.drawPath(SPARKLE, INK);
    }
}
