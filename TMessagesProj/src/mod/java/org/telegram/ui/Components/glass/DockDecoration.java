package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.DialogsActivity.MAIN_TABS_MARGIN;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.MainTabsLayout;

/** Style and shader cache local to a single tab bar. */
public final class DockDecoration {
    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_BLACK = 0xFF000000;
    private static final float[] SHEEN_STOPS = {0f, .22f, .58f, 1f};
    private static final float[] REFL_STOPS = {0f, .55f, 1f};
    private static final float[] LIP_STOPS = {0f, .38f, 1f};
    private static final float[] CAUSTIC_STOPS = {0f, .52f, 1f};
    private static final float[] RIM_STOPS = {0f, .28f, .68f, 1f};

    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeBaseRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerLip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lowerCaustic = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflection = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final RectF rimRect = new RectF();
    private final RectF innerLipRect = new RectF();
    private final RectF shadowWideRect = new RectF();
    private final RectF shadowMidRect = new RectF();
    private final RectF shadowNearRect = new RectF();
    private final RectF shadowAccentRect = new RectF();
    private final RectF arcRect = new RectF();
    private final Path clipPath = new Path();
    private final Path edgeCrownPath = new Path();
    private final Path edgeLipPath = new Path();
    private final Path edgeBasePath = new Path();

    private final int[] sheenColors = new int[4];
    private final int[] reflColors = new int[3];
    private final int[] lipColors = new int[3];
    private final int[] causticColors = new int[3];
    private final int[] rimColors = new int[4];
    private final int[] edgeCrownColors = new int[7];
    private final float[] edgeCrownStops = new float[7];
    private final int[] edgeLipColors = new int[7];
    private final float[] edgeLipStops = new float[7];
    private final int[] edgeBaseColors = new int[7];

    private int width, height, style, accent, strength, inset;
    private float cornerRadius, rimRadius, lipRadius;
    private float shadowWideR, shadowMidR, shadowNearR;
    private int shadowWideCol, shadowMidCol, shadowNearCol, shadowAccentCol;
    private boolean dark, glossy, prism, hasInnerLip, hasLowerCaustic, edgeTaperedRim;

    public DockDecoration() {
        rim.setStyle(Paint.Style.STROKE);
        edgeBaseRim.setStyle(Paint.Style.STROKE);
        innerLip.setStyle(Paint.Style.STROKE);
        lowerCaustic.setStyle(Paint.Style.STROKE);
    }

    private static int padding(int style) {
        return style == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE ? dp(4) : dp(MAIN_TABS_MARGIN - .334f);
    }

    private static float radius(int style) {
        float max = style == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE ? dp(16) : dp(ModTabs.heightDp() / 2f);
        return Math.max(0f, Math.min(max, CustomUiConfig.scaleRadiusPx(CustomUiConfig.getDockCornerRadiusDp())));
    }

    public static void apply(MainTabsLayout view, BlurredBackgroundDrawable background) {
        if (view == null || background == null) return;
        boolean custom = CustomUiConfig.isCustomMode();
        int style = custom ? CustomUiConfig.getDockStyle() : CustomUiConfig.DOCK_STYLE_GLASS_PILL;
        int maxWidth = !custom ? 328 : style == CustomUiConfig.DOCK_STYLE_MINIMAL_COMPACT ? 286 : 336;
        view.setMaxWidth(style == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE
                ? Integer.MAX_VALUE : dp(maxWidth + MAIN_TABS_MARGIN * 2));
        background.setPadding(padding(style));
        background.setRadius(custom ? radius(style) : dp(ModTabs.heightDp() / 2f));
        int totalHeight = dp(ModTabs.heightDp() + MAIN_TABS_MARGIN * 2);
        if (view.getLayoutParams() != null && view.getLayoutParams().height != totalHeight) {
            view.getLayoutParams().height = totalHeight;
            view.syncChildHeightsImmediate();
        }
        for (int i = 0; i < view.getChildCount(); i++) {
            if (view.getChildAt(i) instanceof GlassTabView tab) tab.updateCustomDockStyle();
        }
        background.updateColors();
        view.invalidate();
    }

    public void draw(Canvas canvas, int width, int height, Theme.ResourcesProvider colors) {
        if (canvas == null || !CustomUiConfig.isCustomMode()) return;
        int style = CustomUiConfig.getDockStyle();
        int inset = padding(style);
        if (width <= 2 * inset + 1 || height <= 2 * inset + 1) return;
        boolean dark = colors != null ? colors.isDark() : Theme.isCurrentThemeDark();
        int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, colors));
        boolean glossy = CustomUiConfig.isEffectiveGlassSheen() && style != CustomUiConfig.DOCK_STYLE_MINIMAL_COMPACT;
        boolean prism = CustomUiConfig.isEffectiveGlassPrismRim();
        int strength = Math.max(0, CustomUiConfig.getDockBorderStrength());
        float maxHalf = Math.min(width - 2 * inset, height - 2 * inset) * 0.5f;
        float r = Math.min(radius(style), Math.max(0f, maxHalf));
        if (this.width != width || this.height != height || this.inset != inset || this.style != style
                || this.dark != dark || this.glossy != glossy || this.prism != prism
                || this.accent != accent || this.strength != strength
                || Float.compare(this.cornerRadius, r) != 0) {
            this.width = width;
            this.height = height;
            this.inset = inset;
            this.style = style;
            this.dark = dark;
            this.glossy = glossy;
            this.prism = prism;
            this.accent = accent;
            this.strength = strength;
            this.cornerRadius = r;
            rect.set(inset + .5f, inset + .5f, width - inset - .5f, height - inset - .5f);
            updateShaders();
        }

        // Multi-pass ambient contact shadow clipped strictly outside the translucent glass pill.
        if (shadowWideCol != 0 || shadowMidCol != 0 || shadowAccentCol != 0 || shadowNearCol != 0) {
            canvas.save();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                canvas.clipOutPath(clipPath);
            } else {
                canvas.clipPath(clipPath, Region.Op.DIFFERENCE);
            }
            if (shadowWideCol != 0) {
                shadowPaint.setColor(shadowWideCol);
                canvas.drawRoundRect(shadowWideRect, shadowWideR, shadowWideR, shadowPaint);
            }
            if (shadowMidCol != 0) {
                shadowPaint.setColor(shadowMidCol);
                canvas.drawRoundRect(shadowMidRect, shadowMidR, shadowMidR, shadowPaint);
            }
            if (shadowAccentCol != 0) {
                shadowPaint.setColor(shadowAccentCol);
                canvas.drawRoundRect(shadowAccentRect, shadowMidR, shadowMidR, shadowPaint);
            }
            if (shadowNearCol != 0) {
                shadowPaint.setColor(shadowNearCol);
                canvas.drawRoundRect(shadowNearRect, shadowNearR, shadowNearR, shadowPaint);
            }
            canvas.restore();
        }

        if (glossy) {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, sheen);
            if (prism) canvas.drawRoundRect(rect, cornerRadius, cornerRadius, reflection);
            if (hasInnerLip) {
                if (edgeTaperedRim) {
                    canvas.drawPath(edgeLipPath, innerLip);
                } else {
                    canvas.drawRoundRect(innerLipRect, lipRadius, lipRadius, innerLip);
                    if (hasLowerCaustic) canvas.drawRoundRect(innerLipRect, lipRadius, lipRadius, lowerCaustic);
                }
            }
        }
        if (strength > 0) {
            if (edgeTaperedRim) {
                canvas.drawPath(edgeBasePath, edgeBaseRim);
                canvas.drawPath(edgeCrownPath, rim);
            } else {
                canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rim);
            }
        }
    }

    private void buildCrownPath(Path out, RectF r, float radius) {
        out.rewind();
        float rad = Math.max(0f, Math.min(radius, Math.min(r.width(), r.height()) * 0.5f));
        if (rad <= 0.5f) {
            out.moveTo(r.left, r.top);
            out.lineTo(r.right, r.top);
            return;
        }
        out.moveTo(r.left, r.top + rad);
        arcRect.set(r.left, r.top, r.left + rad * 2f, r.top + rad * 2f);
        out.arcTo(arcRect, 180f, 90f, false);
        out.lineTo(r.right - rad, r.top);
        arcRect.set(r.right - rad * 2f, r.top, r.right, r.top + rad * 2f);
        out.arcTo(arcRect, 270f, 90f, false);
    }

    private void buildBasePath(Path out, RectF r, float radius) {
        out.rewind();
        float rad = Math.max(0f, Math.min(radius, Math.min(r.width(), r.height()) * 0.5f));
        if (rad <= 0.5f) {
            out.moveTo(r.left, r.bottom);
            out.lineTo(r.right, r.bottom);
            return;
        }
        out.moveTo(r.right, r.bottom - rad);
        arcRect.set(r.right - rad * 2f, r.bottom - rad * 2f, r.right, r.bottom);
        out.arcTo(arcRect, 0f, 90f, false);
        out.lineTo(r.left + rad, r.bottom);
        arcRect.set(r.left, r.bottom - rad * 2f, r.left + rad * 2f, r.bottom);
        out.arcTo(arcRect, 90f, 90f, false);
    }

    private static void fillEdgeTaperStops(float[] stops, RectF r, float radius) {
        float w = Math.max(1f, r.width());
        float taper = Math.min(0.32f, Math.max(0.08f, (radius * 1.45f + AndroidUtilities.dpf2(10f)) / w));
        stops[0] = 0f;
        stops[1] = taper * 0.44f;
        stops[2] = taper;
        stops[3] = 0.5f;
        stops[4] = 1f - taper;
        stops[5] = 1f - taper * 0.44f;
        stops[6] = 1f;
    }

    private void updateShaders() {
        final int opaqueAccent = ColorUtils.setAlphaComponent(accent, 255);
        final boolean contour = style == CustomUiConfig.DOCK_STYLE_CONTOUR_GLASS;
        final boolean crystal = style == CustomUiConfig.DOCK_STYLE_CRYSTAL_FLOATING;
        final boolean edge = style == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE;
        final boolean minimal = style == CustomUiConfig.DOCK_STYLE_MINIMAL_COMPACT;
        final int secondary = ColorUtils.setAlphaComponent(CustomUiDrawHelper.shiftHue(opaqueAccent, 48f), 255);
        edgeTaperedRim = edge;

        clipPath.rewind();
        clipPath.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW);

        // Keep every shadow pass inside the drawable padding so it never clips abruptly at view edges.
        final float room = Math.max(0f, inset - AndroidUtilities.dpf2(.35f));
        if (room <= 0.5f) {
            shadowWideCol = 0;
            shadowMidCol = 0;
            shadowNearCol = 0;
            shadowAccentCol = 0;
        } else {
            final float wDx = Math.min(room, AndroidUtilities.dpf2(edge ? 1.8f : minimal ? 2.6f : crystal ? 4.4f : 3.8f));
            final float wTop = -Math.min(room, AndroidUtilities.dpf2(edge ? .2f : minimal ? .3f : crystal ? .6f : .4f));
            final float wBot = Math.min(room, AndroidUtilities.dpf2(edge ? 3.4f : minimal ? 4.0f : crystal ? 6.2f : 5.4f));
            shadowWideRect.set(rect.left - wDx, rect.top + wTop, rect.right + wDx, rect.bottom + wBot);
            shadowWideR = cornerRadius + wDx * .88f;

            final float mDx = Math.min(room, AndroidUtilities.dpf2(edge ? 1.0f : minimal ? 1.3f : crystal ? 2.4f : 2.0f));
            final float mTop = -Math.min(room, AndroidUtilities.dpf2(edge || minimal ? 0f : .1f));
            final float mBot = Math.min(room, AndroidUtilities.dpf2(edge ? 2.2f : minimal ? 2.4f : crystal ? 3.8f : 3.4f));
            shadowMidRect.set(rect.left - mDx, rect.top + mTop, rect.right + mDx, rect.bottom + mBot);
            shadowMidR = cornerRadius + mDx * .92f;

            final float nDx = Math.min(room, AndroidUtilities.dpf2(edge ? .35f : minimal ? .45f : .75f));
            final float nTop = AndroidUtilities.dpf2(.25f);
            final float nBot = Math.min(room, AndroidUtilities.dpf2(edge ? 1.1f : minimal ? 1.2f : 1.8f));
            shadowNearRect.set(rect.left - nDx, rect.top + nTop, rect.right + nDx, rect.bottom + nBot);
            shadowNearR = cornerRadius + nDx;

            if (dark) {
                shadowWideCol = (minimal ? 0x0C : edge ? 0x0E : crystal || contour ? 0x15 : 0x12) << 24;
                shadowMidCol = (minimal ? 0x12 : edge ? 0x16 : crystal || contour ? 0x1E : 0x1A) << 24;
                shadowNearCol = (minimal ? 0x1A : edge ? 0x20 : crystal || contour ? 0x28 : 0x24) << 24;
            } else {
                // Light mode already has BlurredBackgroundDrawable's base shadow on API 28+; skip sub-visible wide pass.
                shadowWideCol = 0;
                shadowMidCol = (minimal ? 0x06 : edge ? 0x07 : crystal || contour ? 0x09 : 0x08) << 24;
                shadowNearCol = (minimal ? 0x08 : edge ? 0x0A : crystal || contour ? 0x0D : 0x0B) << 24;
            }
            if (contour) {
                float accentBot = Math.min(room, mBot + AndroidUtilities.dpf2(.4f));
                shadowAccentRect.set(shadowMidRect.left, shadowMidRect.top + AndroidUtilities.dpf2(.35f),
                        shadowMidRect.right, rect.bottom + accentBot);
                shadowAccentCol = ColorUtils.setAlphaComponent(opaqueAccent, dark ? 28 : 14);
            } else {
                shadowAccentCol = 0;
            }
        }

        float rimStroke = 0f;
        if (strength > 0) {
            rimStroke = AndroidUtilities.dpf2(contour ? .55f + strength * .19f
                    : minimal ? .40f + strength * .12f
                    : .50f + strength * .17f);
            rim.setStrokeWidth(rimStroke);
            float rimInset = Math.max(0f, rimStroke * .5f - .5f);
            rimRect.set(rect.left + rimInset, rect.top + rimInset, rect.right - rimInset, rect.bottom - rimInset);
            rimRadius = Math.max(0f, cornerRadius - rimInset);
        } else {
            rim.setShader(null);
            rimRect.set(rect);
            rimRadius = cornerRadius;
        }

        if (glossy) {
            int crest = dark ? (crystal ? 0x26 : contour ? 0x1E : edge ? 0x12 : 0x18)
                    : (crystal ? 0x46 : contour ? 0x36 : edge ? 0x22 : 0x30);
            sheenColors[0] = (crest << 24) | 0x00FFFFFF;
            sheenColors[1] = (Math.round(crest * .42f) << 24) | 0x00FFFFFF;
            sheenColors[2] = (Math.round(crest * .11f) << 24) | 0x00FFFFFF;
            sheenColors[3] = 0x00FFFFFF;
            sheen.setShader(new LinearGradient(0f, rect.top, 0f, rect.top + rect.height() * .46f,
                    sheenColors, SHEEN_STOPS, Shader.TileMode.CLAMP));

            if (prism) {
                reflColors[0] = 0x00FFFFFF & opaqueAccent;
                reflColors[1] = ColorUtils.setAlphaComponent(opaqueAccent,
                        dark ? (crystal || contour ? 14 : 11) : (crystal || contour ? 10 : 8));
                reflColors[2] = ColorUtils.setAlphaComponent(opaqueAccent,
                        dark ? (crystal || contour ? 34 : 28) : (crystal || contour ? 20 : 16));
                reflection.setShader(new LinearGradient(0f, rect.bottom - rect.height() * .30f, 0f, rect.bottom,
                        reflColors, REFL_STOPS, Shader.TileMode.CLAMP));
            } else {
                reflection.setShader(null);
            }

            // Inner optical top specular lip tracing the crown and curving into the upper shoulders.
            float lipStroke = AndroidUtilities.dpf2(crystal ? .85f : contour ? .78f : .70f);
            innerLip.setStrokeWidth(lipStroke);
            float lipInset = strength > 0
                    ? rimStroke + lipStroke * .5f + AndroidUtilities.dpf2(.35f)
                    : lipStroke * .5f + AndroidUtilities.dpf2(.75f);
            innerLipRect.set(rect.left + lipInset, rect.top + lipInset, rect.right - lipInset, rect.bottom - lipInset);
            lipRadius = Math.max(0f, cornerRadius - lipInset);
            hasInnerLip = innerLipRect.width() > 2f && innerLipRect.height() > 2f;
            if (hasInnerLip) {
                int lipTop = dark ? (crystal ? 0x46 : contour ? 0x38 : edge ? 0x2C : 0x32)
                        : (crystal ? 0x90 : contour ? 0x78 : edge ? 0x62 : 0x6E);
                if (edge) {
                    buildCrownPath(edgeLipPath, innerLipRect, lipRadius);
                    fillEdgeTaperStops(edgeLipStops, innerLipRect, lipRadius);
                    edgeLipColors[0] = 0x00FFFFFF;
                    edgeLipColors[1] = (Math.round(lipTop * .28f) << 24) | 0x00FFFFFF;
                    edgeLipColors[2] = (Math.round(lipTop * .88f) << 24) | 0x00FFFFFF;
                    edgeLipColors[3] = (lipTop << 24) | 0x00FFFFFF;
                    edgeLipColors[4] = edgeLipColors[2];
                    edgeLipColors[5] = edgeLipColors[1];
                    edgeLipColors[6] = 0x00FFFFFF;
                    innerLip.setShader(new LinearGradient(innerLipRect.left, 0f, innerLipRect.right, 0f,
                            edgeLipColors, edgeLipStops, Shader.TileMode.CLAMP));
                    lowerCaustic.setShader(null);
                    hasLowerCaustic = false;
                } else {
                    lipColors[0] = (lipTop << 24) | 0x00FFFFFF;
                    lipColors[1] = (Math.round(lipTop * .24f) << 24) | 0x00FFFFFF;
                    lipColors[2] = 0x00FFFFFF;
                    innerLip.setShader(new LinearGradient(0f, innerLipRect.top,
                            0f, innerLipRect.top + innerLipRect.height() * .42f,
                            lipColors, LIP_STOPS, Shader.TileMode.CLAMP));

                    // Micro-caustic lower inner rim reflection completing the optical bevel on crystal & contour docks.
                    hasLowerCaustic = crystal || contour;
                    if (hasLowerCaustic) {
                        int causticHue = contour
                                ? ColorUtils.blendARGB(secondary, COLOR_WHITE, dark ? .46f : .54f)
                                : ColorUtils.blendARGB(opaqueAccent, COLOR_WHITE, dark ? .58f : .74f);
                        int causticPeak = contour ? (dark ? 0x4C : 0x74) : (dark ? 0x40 : 0x7C);
                        int causticMid = Math.max(8, Math.round(causticPeak * .30f));
                        causticColors[0] = causticHue & 0x00FFFFFF;
                        causticColors[1] = ColorUtils.setAlphaComponent(causticHue, causticMid);
                        causticColors[2] = ColorUtils.setAlphaComponent(causticHue, causticPeak);
                        lowerCaustic.setStrokeWidth(lipStroke);
                        lowerCaustic.setShader(new LinearGradient(0f, innerLipRect.bottom - innerLipRect.height() * .34f,
                                0f, innerLipRect.bottom, causticColors, CAUSTIC_STOPS, Shader.TileMode.CLAMP));
                    } else {
                        lowerCaustic.setShader(null);
                    }
                }
            } else {
                innerLip.setShader(null);
                lowerCaustic.setShader(null);
                hasLowerCaustic = false;
            }
        } else {
            sheen.setShader(null);
            reflection.setShader(null);
            innerLip.setShader(null);
            lowerCaustic.setShader(null);
            hasInnerLip = false;
            hasLowerCaustic = false;
        }

        if (strength <= 0) {
            edgeBaseRim.setShader(null);
            return;
        }

        if (edge) {
            // Flush bezel taper: keep top crown crisp while easing vertical side strokes cleanly to zero.
            buildCrownPath(edgeCrownPath, rimRect, rimRadius);
            buildBasePath(edgeBasePath, rimRect, rimRadius);
            fillEdgeTaperStops(edgeCrownStops, rimRect, rimRadius);
            int crownAlpha = Math.min(206, (dark ? (prism ? 74 : 62) : (prism ? 114 : 98)) + strength * 18);
            int shoulderAlpha = Math.round(crownAlpha * 0.28f);
            int nearCrownAlpha = Math.round(crownAlpha * 0.90f);
            if (prism) {
                int leftTint = ColorUtils.blendARGB(COLOR_WHITE, opaqueAccent, dark ? 0.24f : 0.18f);
                int centerTint = ColorUtils.blendARGB(COLOR_WHITE, opaqueAccent, dark ? 0.34f : 0.26f);
                int rightTint = ColorUtils.blendARGB(COLOR_WHITE, secondary, dark ? 0.30f : 0.24f);
                edgeCrownColors[0] = leftTint & 0x00FFFFFF;
                edgeCrownColors[1] = ColorUtils.setAlphaComponent(leftTint, shoulderAlpha);
                edgeCrownColors[2] = ColorUtils.setAlphaComponent(leftTint, nearCrownAlpha);
                edgeCrownColors[3] = ColorUtils.setAlphaComponent(centerTint, crownAlpha);
                edgeCrownColors[4] = ColorUtils.setAlphaComponent(rightTint, nearCrownAlpha);
                edgeCrownColors[5] = ColorUtils.setAlphaComponent(rightTint, shoulderAlpha);
                edgeCrownColors[6] = rightTint & 0x00FFFFFF;
            } else {
                edgeCrownColors[0] = 0x00FFFFFF;
                edgeCrownColors[1] = (shoulderAlpha << 24) | 0x00FFFFFF;
                edgeCrownColors[2] = (nearCrownAlpha << 24) | 0x00FFFFFF;
                edgeCrownColors[3] = (crownAlpha << 24) | 0x00FFFFFF;
                edgeCrownColors[4] = edgeCrownColors[2];
                edgeCrownColors[5] = edgeCrownColors[1];
                edgeCrownColors[6] = 0x00FFFFFF;
            }
            rim.setShader(new LinearGradient(rimRect.left, 0f, rimRect.right, 0f,
                    edgeCrownColors, edgeCrownStops, Shader.TileMode.CLAMP));

            int baseTint = prism
                    ? (dark ? opaqueAccent : ColorUtils.blendARGB(opaqueAccent, COLOR_BLACK, 0.35f))
                    : (dark ? COLOR_WHITE : COLOR_BLACK);
            int baseAlpha = prism
                    ? Math.min(64, (dark ? 22 : 24) + strength * 6)
                    : Math.min(54, (dark ? 14 : 18) + strength * 5);
            int baseShoulder = Math.round(baseAlpha * 0.28f);
            edgeBaseRim.setStrokeWidth(rimStroke);
            edgeBaseColors[0] = baseTint & 0x00FFFFFF;
            edgeBaseColors[1] = ColorUtils.setAlphaComponent(baseTint, baseShoulder);
            edgeBaseColors[2] = ColorUtils.setAlphaComponent(baseTint, Math.round(baseAlpha * 0.88f));
            edgeBaseColors[3] = ColorUtils.setAlphaComponent(baseTint, baseAlpha);
            edgeBaseColors[4] = edgeBaseColors[2];
            edgeBaseColors[5] = edgeBaseColors[1];
            edgeBaseColors[6] = baseTint & 0x00FFFFFF;
            edgeBaseRim.setShader(new LinearGradient(rimRect.left, 0f, rimRect.right, 0f,
                    edgeBaseColors, edgeCrownStops, Shader.TileMode.CLAMP));
        } else if (contour) {
            edgeBaseRim.setShader(null);
            int crown = ColorUtils.blendARGB(opaqueAccent, COLOR_WHITE, dark ? .46f : .60f);
            rimColors[0] = ColorUtils.setAlphaComponent(crown, Math.min(220, (dark ? 116 : 156) + strength * 14));
            rimColors[1] = ColorUtils.setAlphaComponent(opaqueAccent, Math.min(190, (dark ? 96 : 122) + strength * 14));
            rimColors[2] = ColorUtils.setAlphaComponent(secondary, Math.min(156, (dark ? 70 : 90) + strength * 12));
            rimColors[3] = ColorUtils.setAlphaComponent(opaqueAccent, Math.min(110, (dark ? 44 : 58) + strength * 8));
            rim.setShader(new LinearGradient(rimRect.left, rimRect.top, rimRect.right, rimRect.bottom,
                    rimColors, RIM_STOPS, Shader.TileMode.CLAMP));
        } else if (prism) {
            edgeBaseRim.setShader(null);
            rimColors[0] = ColorUtils.setAlphaComponent(COLOR_WHITE, Math.min(196, (dark ? 68 : 108) + strength * 18));
            rimColors[1] = ColorUtils.setAlphaComponent(opaqueAccent, Math.min(132, (dark ? 38 : 48) + strength * 15));
            rimColors[2] = ColorUtils.setAlphaComponent(secondary, Math.min(108, (dark ? 28 : 34) + strength * 12));
            rimColors[3] = ColorUtils.setAlphaComponent(dark ? COLOR_WHITE : COLOR_BLACK,
                    Math.min(64, (dark ? 14 : 18) + strength * 6));
            rim.setShader(new LinearGradient(
                    rimRect.left + rimRect.width() * .16f, rimRect.top,
                    rimRect.right - rimRect.width() * .12f, rimRect.bottom,
                    rimColors, RIM_STOPS, Shader.TileMode.CLAMP));
        } else {
            edgeBaseRim.setShader(null);
            int topBase = dark
                    ? (crystal ? 74 : minimal ? 28 : 58)
                    : (crystal ? 118 : minimal ? 44 : 96);
            int topAlpha = Math.min(minimal ? 104 : 206, topBase + strength * (minimal ? 10 : 18));
            int anchor = dark ? COLOR_WHITE : COLOR_BLACK;
            rimColors[0] = ColorUtils.setAlphaComponent(COLOR_WHITE, topAlpha);
            rimColors[1] = ColorUtils.setAlphaComponent(COLOR_WHITE, Math.round(topAlpha * .38f));
            rimColors[2] = ColorUtils.setAlphaComponent(anchor, Math.min(48, (dark ? 10 : 12) + strength * 4));
            rimColors[3] = ColorUtils.setAlphaComponent(anchor, Math.min(minimal ? 42 : 70, (dark ? 16 : 20) + strength * 6));
            rim.setShader(new LinearGradient(0f, rimRect.top, 0f, rimRect.bottom,
                    rimColors, RIM_STOPS, Shader.TileMode.CLAMP));
        }
    }
}
