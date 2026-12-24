package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.DialogsActivity.MAIN_TABS_MARGIN;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.MainTabsLayout;

/** Style and shader cache local to a single tab bar. */
public final class DockDecoration {
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflection = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int width, height, style, accent, strength, inset;
    private boolean dark, glossy, prism;

    public DockDecoration() {
        rim.setStyle(Paint.Style.STROKE);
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
        int strength = CustomUiConfig.getDockBorderStrength();
        if (this.width != width || this.height != height || this.inset != inset || this.style != style
                || this.dark != dark || this.glossy != glossy || this.prism != prism
                || this.accent != accent || this.strength != strength) {
            this.width = width;
            this.height = height;
            this.inset = inset;
            this.style = style;
            this.dark = dark;
            this.glossy = glossy;
            this.prism = prism;
            this.accent = accent;
            this.strength = strength;
            rect.set(inset + .5f, inset + .5f, width - inset - .5f, height - inset - .5f);
            updateShaders();
        }
        float r = radius(style);
        if (glossy) {
            canvas.drawRoundRect(rect, r, r, sheen);
            if (prism) canvas.drawRoundRect(rect, r, r, reflection);
        }
        if (strength > 0) canvas.drawRoundRect(rect, r, r, rim);
    }

    private void updateShaders() {
        if (glossy) {
            sheen.setShader(new LinearGradient(0, rect.top, 0, rect.top + rect.height() * .40f,
                    new int[]{dark ? 0x1effffff : 0x36ffffff, dark ? 0x07ffffff : 0x0effffff, 0x00ffffff},
                    new float[]{0f, .44f, 1f}, Shader.TileMode.CLAMP));
            if (prism) {
                reflection.setShader(new LinearGradient(0, rect.bottom - rect.height() * .28f, 0, rect.bottom,
                        0, Theme.multAlpha(accent, dark ? .10f : .06f), Shader.TileMode.CLAMP));
            } else {
                reflection.setShader(null);
            }
        } else {
            sheen.setShader(null);
            reflection.setShader(null);
        }
        if (strength <= 0) {
            rim.setShader(null);
            return;
        }
        rim.setStrokeWidth(AndroidUtilities.dpf2(.50f + strength * .18f));
        int secondary = CustomUiDrawHelper.shiftHue(accent, 52f);
        if (style == CustomUiConfig.DOCK_STYLE_CONTOUR_GLASS) {
            rim.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    new int[]{Theme.multAlpha(accent, .62f), Theme.multAlpha(secondary, .46f), Theme.multAlpha(accent, .26f)},
                    new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP));
        } else if (prism) {
            int alpha = Math.min(150, (dark ? 36 : 52) + strength * 16);
            rim.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    new int[]{(alpha << 24) | 0xffffff,
                            Theme.multAlpha(accent, Math.min(.48f, .14f + strength * .06f)),
                            Theme.multAlpha(secondary, Math.min(.40f, .10f + strength * .05f))},
                    new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP));
        } else {
            int top = Math.min(132, (dark ? 22 : 34) + strength * 14);
            int bottom = Math.min(72, (dark ? 8 : 14) + strength * 6);
            rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    (top << 24) | 0xffffff, (bottom << 24) | (dark ? 0xffffff : 0), Shader.TileMode.CLAMP));
        }
    }
}
