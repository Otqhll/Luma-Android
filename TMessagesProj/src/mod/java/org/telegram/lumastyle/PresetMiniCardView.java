package org.telegram.lumastyle;

import static org.telegram.messenger.forkgram.CustomUiConfig.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** Show the change in shape against the current theme, without applying the preset. */
public final class PresetMiniCardView extends View {
    private static final float[] THREE_STOPS = {0f, 0.5f, 1f};
    private static final float[] HALO_STOPS = {0f, 0.55f, 1f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PresetLayout layout;
    private final int preset;
    private final boolean centeredHeader;
    private final boolean avatarRing;
    private final boolean prismRim;
    private final Matrix shaderMatrix = new Matrix();
    private final float[] hsv = new float[3];
    private final int[] prismColors = new int[3];
    private final int[] specColors = new int[3];
    private final int[] haloColors = new int[3];
    private final LinearGradient[] prismShaders = new LinearGradient[2];
    private final LinearGradient[] specShaders = new LinearGradient[4];
    private final RadialGradient[] haloShaders = new RadialGradient[2];
    private final int[] prismKeys = new int[6];
    private final int[] specKeys = new int[4];
    private final int[] haloKeys = new int[2];

    public PresetMiniCardView(Context context, int preset) {
        super(context);
        this.preset = preset;
        layout = PresetLayout.forPreset(preset);
        centeredHeader = preset == PRESET_NEO_CARDS
                || preset == PRESET_HYPER_MINIMAL
                || preset == PRESET_SOFT_CAPSULE
                || preset == PRESET_APPLE_FROST
                || preset == PRESET_DAYLIGHT_SILK
                || preset == PRESET_SILK_EDITORIAL
                || preset == PRESET_CRYSTAL_HALO;
        avatarRing = preset == PRESET_LIQUID_GLASS
                || preset == PRESET_CONTOUR_GLASS
                || preset == PRESET_SOFT_CAPSULE
                || preset == PRESET_AMOLED_STEALTH
                || preset == PRESET_PRISM_NOIR
                || preset == PRESET_CRYSTAL_HALO;
        prismRim = preset == PRESET_LIQUID_GLASS
                || preset == PRESET_CONTOUR_GLASS
                || preset == PRESET_SOFT_CAPSULE
                || preset == PRESET_APPLE_FROST
                || preset == PRESET_AMOLED_STEALTH
                || preset == PRESET_DAYLIGHT_SILK
                || preset == PRESET_PRISM_NOIR
                || preset == PRESET_CRYSTAL_HALO;
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (!(w > 0f && h > 0f)) return;
        boolean dark = Theme.isCurrentThemeDark();
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int page = Theme.getColor(Theme.key_windowBackgroundGray);
        int rawAccent = getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
        int accent = CustomUiDrawHelper.ensureContrast(rawAccent, page, 3);
        int rowStyle = layout.chatRowStyle();
        int dockStyle = layout.dockStyle();
        int avatarShape = layout.chatAvatarShape();
        int fill = rowStyle == ROW_STYLE_SOFT_CARDS
                ? ColorUtils.blendARGB(surface, accent, dark ? .145f : .10f) : surface;
        int rowAccent = CustomUiDrawHelper.ensureContrast(rawAccent, fill, 3);
        int dockAccent = CustomUiDrawHelper.ensureContrast(rawAccent, surface, 3);
        float scale = layout.cornerScalePct() / 100f;
        float corner = Math.min(10f, layout.chatRowRadiusDp() * .28f * scale);
        float avatar = switch (avatarShape) {
            case AVATAR_SQUIRCLE -> 4.1f;
            case AVATAR_ROUNDED_SQUARE -> 2.9f;
            case AVATAR_SOFT_SQUARE -> 1.7f;
            default -> 6f;
        };
        float fit = Math.min(w / 100f, h / 82f);
        float offsetX = (w - 100f * fit) * 0.5f;
        float offsetY = (h - 82f * fit) * 0.5f;
        float side = switch (dockStyle) {
            case DOCK_STYLE_EDGE_TO_EDGE -> 0f;
            case DOCK_STYLE_MINIMAL_COMPACT -> 21f;
            default -> 9f;
        };
        float step = (100f - side * 2f) / 4f;
        float radius = layout.dockCornerRadiusDp() * .24f * scale;
        float clampedDockR = Math.min(radius, 7f);
        float indRadius = Math.max(0f, Math.min(5f, radius - 2f));
        int hairline = ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : ink, dark ? 32 : 24);
        boolean crystalHalo = preset == PRESET_CRYSTAL_HALO;
        boolean prismNoir = preset == PRESET_PRISM_NOIR;
        boolean silkEditorial = preset == PRESET_SILK_EDITORIAL;

        canvas.drawColor(page);
        if (dockStyle == DOCK_STYLE_EDGE_TO_EDGE) {
            float barTop = offsetY + 64f * fit;
            float barBot = offsetY + 78f * fit;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(surface);
            canvas.drawRect(0, barTop, w, Math.max(barBot, h), paint);
            paint.setColor(hairline);
            canvas.drawRect(0, barTop, w, barTop + Math.max(1f, .7f * fit), paint);
        }

        canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(fit, fit);
        if (LocaleController.isRTL) canvas.scale(-1f, 1f, 50f, 41f);

        // Crystal Halo gets a delicate luminous radial bloom behind the active header/row & dock.
        if (crystalHalo) {
            drawHalo(canvas, 0, accent, 18f, 28f, 24f, 18f, dark ? 52 : 34);
            drawHalo(canvas, 1, dockAccent, 50f, 71f, 36f, 11f, dark ? 44 : 26);
        }

        // Authentic header title alignment from CustomUiConfig.
        if (centeredHeader) {
            block(canvas, 35f, 8f, 65f, 12f, 2f, ColorUtils.setAlphaComponent(ink, silkEditorial ? 185 : 200));
        } else {
            block(canvas, 9f, 8f, 39f, 12f, 2f, ColorUtils.setAlphaComponent(ink, 200));
        }

        for (int i = 0; i < 2; i++) {
            float y = 18f + i * 22f;
            if (rowStyle != ROW_STYLE_AIRY_MINIMAL) {
                if (rowStyle == ROW_STYLE_FLOATING_GLASS) {
                    block(canvas, 6f, y + .7f, 94f, y + 20.7f, corner,
                            ColorUtils.setAlphaComponent(dark ? Color.BLACK : ink, dark ? 42 : 16));
                }
                int rowAlpha = Math.round(layout.chatRowOpacityPct() * 2.55f);
                block(canvas, 6f, y, 94f, y + 20f, corner, ColorUtils.setAlphaComponent(fill, rowAlpha));
                if (rowStyle == ROW_STYLE_OUTLINED_CARDS) {
                    if (prismNoir) {
                        strokePrismBlock(canvas, 0, 6f, y, 94f, y + 20f, corner, .95f, rowAccent, dark);
                    } else if (silkEditorial) {
                        strokeBlock(canvas, 6f, y, 94f, y + 20f, corner, .7f,
                                ColorUtils.setAlphaComponent(ink, dark ? 84 : 68));
                    } else {
                        strokeBlock(canvas, 6f, y, 94f, y + 20f, corner, .9f,
                                ColorUtils.setAlphaComponent(ink, dark ? 96 : 74));
                    }
                } else if (rowStyle == ROW_STYLE_SOFT_CARDS) {
                    strokeBlock(canvas, 6f, y, 94f, y + 20f, corner, .65f,
                            ColorUtils.setAlphaComponent(rowAccent, dark ? 46 : 32));
                } else {
                    strokeBlock(canvas, 6f, y, 94f, y + 20f, corner, .7f, hairline);
                }
                if ((rowStyle == ROW_STYLE_FLOATING_GLASS || (rowStyle == ROW_STYLE_SOFT_CARDS && prismRim) || prismNoir)
                        && corner < 10f) {
                    float sheenInset = Math.max(corner * 0.72f, 2f);
                    drawSpecularLine(canvas, 0, 6f + sheenInset, 94f - sheenInset, y + 1.05f, .55f,
                            prismNoir ? shiftedHue(rowAccent, -28f, dark) : Color.WHITE,
                            prismNoir ? (dark ? 112 : 96) : (dark ? 62 : 94));
                }
            }
            int avatarFill = i == 0 ? rowAccent : ColorUtils.blendARGB(rowAccent, ink, .45f);
            if (avatarRing) {
                strokeBlock(canvas, 8.9f, y + 2.9f, 23.1f, y + 17.1f, avatar + 1.1f, .65f,
                        ColorUtils.setAlphaComponent(rowAccent, i == 0 ? (dark ? 172 : 148) : (dark ? 98 : 82)));
            }
            block(canvas, 10f, y + 4f, 22f, y + 16f, avatar, avatarFill);
            if (avatarShape == AVATAR_SQUIRCLE) {
                int microTint = ColorUtils.blendARGB(Color.WHITE, rowAccent, dark ? .28f : .18f);
                strokeBlock(canvas, 10.6f, y + 4.6f, 21.4f, y + 15.4f, Math.max(0f, avatar - .6f), .55f,
                        ColorUtils.setAlphaComponent(microTint, i == 0 ? (dark ? 108 : 132) : (dark ? 64 : 82)));
                drawSpecularLine(canvas, 1, 13.0f, 19.0f, y + 5.15f, .55f, microTint,
                        i == 0 ? (dark ? 148 : 168) : (dark ? 90 : 108));
            }
            block(canvas, 27f, y + 5f, i == 0 ? 58f : 49f, y + 8f, 1.5f, ink);
            block(canvas, 27f, y + 11f, i == 0 ? 74f : 66f, y + 13.5f, 1.25f, ColorUtils.setAlphaComponent(ink, 110));
            if (i == 0) block(canvas, 82f, y + 7f, 88f, y + 13f, 3f, rowAccent);
        }

        if (dockStyle != DOCK_STYLE_EDGE_TO_EDGE) {
            block(canvas, side, 64.9f, 100f - side, 78.9f, radius,
                    ColorUtils.setAlphaComponent(dark ? Color.BLACK : ink, dark ? 52 : 18));
            block(canvas, side, 64f, 100f - side, 78f, radius, surface);
            if (dockStyle == DOCK_STYLE_CONTOUR_GLASS) {
                strokeBlock(canvas, side, 64f, 100f - side, 78f, radius, .9f,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 114 : 92));
            } else if (prismNoir) {
                strokePrismBlock(canvas, 1, side, 64f, 100f - side, 78f, radius, .9f, dockAccent, dark);
            } else {
                strokeBlock(canvas, side, 64f, 100f - side, 78f, radius, .7f, hairline);
            }
            if (dockStyle == DOCK_STYLE_CRYSTAL_FLOATING) {
                float inset = Math.max(clampedDockR * 0.85f, 2f) + 1.2f;
                drawSpecularLine(canvas, 2, side + inset, 100f - side - inset, 65.05f, .65f,
                        Color.WHITE, dark ? 96 : 132);
            } else if (dockStyle == DOCK_STYLE_GLASS_PILL && prismRim) {
                float inset = Math.max(clampedDockR * 0.85f, 2f) + 1.6f;
                drawSpecularLine(canvas, 2, side + inset, 100f - side - inset, 65.05f, .55f,
                        shiftedHue(dockAccent, -24f, dark), dark ? 86 : 74);
            }
        }

        float x = side + step * 0.5f;
        switch (layout.dockIndicatorStyle()) {
            case TAB_IND_GLOW_DOT -> {
                drawHalo(canvas, 1, dockAccent, x, 74.8f, 4.4f, 3.2f, dark ? 124 : 88);
                block(canvas, x - 1.15f, 73.85f, x + 1.15f, 76.15f, 1.15f, dockAccent);
            }
            case TAB_IND_UNDERLINE -> block(canvas, x - 4f, 74f, x + 4f, 75.5f, 1f, dockAccent);
            case TAB_IND_OUTLINED_RING -> {
                block(canvas, side + 2f, 66f, side + step - 2f, 76f, indRadius,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 24 : 18));
                strokeBlock(canvas, side + 2f, 66f, side + step - 2f, 76f, indRadius, 1f, dockAccent);
            }
            case TAB_IND_ACCENT_GLOW -> {
                float pillL = side + 2f;
                float pillR = side + step - 2f;
                block(canvas, pillL, 66f, pillR, 76f, indRadius,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 76 : 58));
                drawHalo(canvas, 1, dockAccent, x, 71f, (pillR - pillL) * 0.48f, 4.8f, dark ? 112 : 82);
                strokeBlock(canvas, pillL, 66f, pillR, 76f, indRadius, .65f,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 118 : 88));
                float glintInset = Math.max(indRadius * 0.72f, 1.4f);
                drawSpecularLine(canvas, 3, pillL + glintInset, pillR - glintInset, 67.1f, .5f,
                        ColorUtils.blendARGB(Color.WHITE, dockAccent, .25f), dark ? 104 : 118);
            }
            case TAB_IND_NONE -> {}
            default -> {
                float pillL = side + 2f;
                float pillR = side + step - 2f;
                block(canvas, pillL, 66f, pillR, 76f, indRadius,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 62 : 48));
                strokeBlock(canvas, pillL, 66f, pillR, 76f, indRadius, .55f,
                        ColorUtils.setAlphaComponent(dockAccent, dark ? 86 : 62));
            }
        }
        for (int i = 0; i < 4; i++) {
            paint.setColor(i == 0 ? dockAccent : ColorUtils.setAlphaComponent(ink, 150));
            canvas.drawCircle(x + i * step, 71f, 2f, paint);
        }
        canvas.restore();
    }

    private void block(Canvas canvas, float l, float t, float r, float b, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint);
    }

    private void strokeBlock(Canvas canvas, float l, float t, float r, float b, float radius, float width, int color) {
        float inset = width * 0.5f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawRoundRect(l + inset, t + inset, r - inset, b - inset,
                Math.max(0f, radius - inset), Math.max(0f, radius - inset), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void strokePrismBlock(Canvas canvas, int slot, float l, float t, float r, float b, float radius,
                                  float width, int accent, boolean dark) {
        int c0 = ColorUtils.setAlphaComponent(shiftedHue(accent, -26f, dark), dark ? 148 : 114);
        int c1 = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, accent, .32f), dark ? 124 : 96);
        int c2 = ColorUtils.setAlphaComponent(shiftedHue(accent, 44f, dark), dark ? 132 : 98);
        int k = slot * 3;
        LinearGradient shader = prismShaders[slot];
        if (shader == null || prismKeys[k] != c0 || prismKeys[k + 1] != c1 || prismKeys[k + 2] != c2) {
            prismKeys[k] = c0;
            prismKeys[k + 1] = c1;
            prismKeys[k + 2] = c2;
            prismColors[0] = c0;
            prismColors[1] = c1;
            prismColors[2] = c2;
            shader = new LinearGradient(0f, 0f, 1f, 1f, prismColors, THREE_STOPS, Shader.TileMode.CLAMP);
            prismShaders[slot] = shader;
        }
        float inset = width * 0.5f;
        shaderMatrix.setScale(r - l, b - t);
        shaderMatrix.postTranslate(l, t);
        shader.setLocalMatrix(shaderMatrix);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(Color.WHITE);
        paint.setShader(shader);
        canvas.drawRoundRect(l + inset, t + inset, r - inset, b - inset,
                Math.max(0f, radius - inset), Math.max(0f, radius - inset), paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawSpecularLine(Canvas canvas, int slot, float l, float r, float y, float width, int color, int alpha) {
        if (!(r > l)) return;
        int solid = color | 0xFF000000;
        LinearGradient shader = specShaders[slot];
        if (shader == null || specKeys[slot] != solid) {
            specKeys[slot] = solid;
            specColors[0] = solid & 0x00FFFFFF;
            specColors[1] = solid;
            specColors[2] = solid & 0x00FFFFFF;
            shader = new LinearGradient(0f, 0f, 1f, 0f, specColors, THREE_STOPS, Shader.TileMode.CLAMP);
            specShaders[slot] = shader;
        }
        shaderMatrix.setScale(r - l, 1f);
        shaderMatrix.postTranslate(l, y);
        shader.setLocalMatrix(shaderMatrix);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(shader);
        canvas.drawLine(l, y, r, y, paint);
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawHalo(Canvas canvas, int slot, int color, float cx, float cy, float rx, float ry, int alpha) {
        int solid = color | 0xFF000000;
        RadialGradient shader = haloShaders[slot];
        if (shader == null || haloKeys[slot] != solid) {
            haloKeys[slot] = solid;
            haloColors[0] = solid;
            haloColors[1] = ColorUtils.setAlphaComponent(solid, 108);
            haloColors[2] = solid & 0x00FFFFFF;
            shader = new RadialGradient(0f, 0f, 1f, haloColors, HALO_STOPS, Shader.TileMode.CLAMP);
            haloShaders[slot] = shader;
        }
        shaderMatrix.setScale(rx, ry);
        shaderMatrix.postTranslate(cx, cy);
        shader.setLocalMatrix(shaderMatrix);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(shader);
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint);
        paint.setShader(null);
        paint.setAlpha(255);
    }

    private int shiftedHue(int color, float delta, boolean dark) {
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + delta + 360f) % 360f;
        hsv[1] = Math.min(0.68f, Math.max(0.32f, hsv[1]));
        hsv[2] = dark ? Math.max(0.88f, hsv[2]) : Math.min(0.84f, Math.max(0.56f, hsv[2]));
        return Color.HSVToColor(hsv);
    }
}
