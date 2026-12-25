package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SettingsActionInk;
import org.telegram.ui.Components.UniversalRecyclerView;

/** Visual fixes and shared zero-allocation frosted card chrome for Settings over plain or wallpaper backdrops. */
final class SettingsWallpaperStyle implements RecyclerView.OnChildAttachStateChangeListener {
    static final Typeface SECONDARY_WEIGHT = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final float[] SHEEN_STOPS = {0f, 0.38f, 1f};
    private static final float[] RIM_STOPS = {0f, 0.42f, 1f};

    private final UniversalRecyclerView list;
    private final Utilities.Callback5<Canvas, RectF, Float, Float, Float> sectionDrawer;
    private final Theme.ResourcesProvider resources;
    private final CardChrome chrome = new CardChrome();
    private boolean active;
    private boolean darkSurface;
    private int transparency;
    private SettingsActionInk.Section colors;

    SettingsWallpaperStyle(UniversalRecyclerView list, Theme.ResourcesProvider resources) {
        this.list = list;
        this.resources = resources;
        // The original drawer owns clipping and corners. Only its harmonized section color changes;
        // the gray gutters stay clear, and native transition alpha is applied exactly once.
        final Theme.ResourcesProvider paint = new Theme.ResourcesProvider() {
            @Override public int getColor(int key) {
                return key == Theme.key_windowBackgroundWhite && colors != null ? colors.fill() : Theme.getColor(key, resources);
            }
            // The input colors already went through the screen's provider (including compact mode).
            @Override public boolean isCompactMode() { return false; }
        };
        sectionDrawer = (canvas, rect, top, bottom, alpha) -> {
            if (rect == null || Float.isNaN(alpha) || Float.isInfinite(alpha) || alpha <= 0f) return;
            final float safeAlpha = Math.min(1f, alpha);
            final boolean hasFill = colors != null && rect.width() > 0f && rect.height() > 0f && safeAlpha > 0.02f;
            if (hasFill && (colors.fill() >>> 24) >= 235) {
                chrome.drawDropShadow(canvas, rect, top, bottom, darkSurface, transparency, safeAlpha);
            }
            RecyclerListView.drawBackgroundRect(canvas, rect, top, bottom, safeAlpha, paint);
            if (hasFill) {
                chrome.drawOverlay(canvas, rect, top, bottom, darkSurface, transparency, safeAlpha);
            }
        };
        list.addOnChildAttachStateChangeListener(this);
    }

    static boolean isDarkSurface(int surface) {
        return ColorUtils.calculateLuminance(surface | 0xff000000) <= 0.18;
    }

    static int resolveCardSurface(int surface, int transparency) {
        return SettingsCardTransparency.elevatedSurface(surface, isDarkSurface(surface), transparency);
    }

    /** Apply source and slider together so a newly loaded photo never briefly uses opaque stock cells. */
    boolean setWallpaper(boolean enabled, int percent) {
        final int next = enabled ? SettingsCardTransparency.clamp(percent) : 0;
        final boolean sourceChanged = active != enabled;
        if (!sourceChanged && transparency == next) return false;
        active = enabled;
        transparency = next;
        if (sourceChanged) list.setSectionsBackgroundDrawer(active ? sectionDrawer : null);
        refreshColors();
        return true;
    }

    boolean isActive() { return active; }

    int getTransparency() { return transparency; }

    void refreshColors() {
        final int rawSurface = Theme.getColor(Theme.key_windowBackgroundWhite, resources);
        darkSurface = isDarkSurface(rawSurface);
        final int harmonizedSurface = SettingsCardTransparency.elevatedSurface(rawSurface, darkSurface, transparency);
        final SettingsActionInk.Section next = !active ? null : SettingsActionInk.section(
                harmonizedSurface,
                Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources),
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resources),
                Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resources), transparency);
        if (java.util.Objects.equals(colors, next)) return;
        colors = next;
        for (int i = 0; i < list.getChildCount(); i++) styleRow(list.getChildAt(i), active);
        list.invalidate();
    }

    static int readableSecondary(int color, int surface, int transparency) {
        final int opaqueSurface = surface | 0xff000000;
        if (transparency <= 0) return CustomUiDrawHelper.readableText(color, opaqueSurface);
        final int card = SettingsCardTransparency.color(opaqueSurface, transparency);
        // Any underlying image/scrim produces a color between these two extremes.
        final int darkest = ColorUtils.compositeColors(card, Color.BLACK);
        final int lightest = ColorUtils.compositeColors(card, Color.WHITE);
        final int original = ColorUtils.compositeColors(color, opaqueSurface);
        // Very transparent cards can span both extremes. Follow the theme then, so
        // a dark wallpaper in night mode does not suddenly get black labels at 100%.
        double darkContrast = ColorUtils.calculateContrast(Color.BLACK, darkest);
        double lightContrast = ColorUtils.calculateContrast(Color.WHITE, lightest);
        final boolean darkInk = Math.max(darkContrast, lightContrast) < 3
                ? ColorUtils.calculateLuminance(opaqueSurface) > 0.18 : darkContrast >= lightContrast;
        final int target = darkInk ? Color.BLACK : Color.WHITE;
        final int worst = darkInk ? darkest : lightest;
        final double limit = Math.min(4.5, ColorUtils.calculateContrast(target, worst));
        if (darkInk == (ColorUtils.calculateLuminance(original) <= ColorUtils.calculateLuminance(worst))
                && ColorUtils.calculateContrast(original, worst) >= limit) return original;
        float low = 0, high = 1;
        for (int i = 0; i < 8; i++) {
            float mid = (low + high) / 2f;
            final int candidate = ColorUtils.blendARGB(original, target, mid);
            if (darkInk == (ColorUtils.calculateLuminance(candidate) <= ColorUtils.calculateLuminance(worst))
                    && ColorUtils.calculateContrast(candidate, worst) >= limit) high = mid;
            else low = mid;
        }
        return ColorUtils.blendARGB(original, target, high);
    }

    @Override public void onChildViewAttachedToWindow(View view) {
        styleRow(view, active);
    }

    @Override public void onChildViewDetachedFromWindow(View view) {
        // A recycled holder must not carry this appearance into a stock screen.
        styleRow(view, false);
    }

    private void styleRow(View view, boolean active) {
        if (view instanceof SettingsActivity.SettingCell row) row.setWallpaperVisuals(active ? colors : null);
    }

    /** Reusable zero-allocation renderer for top sheen, directional hairline rim, drop shadow, and dividers. */
    static final class CardChrome {
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF workRect = new RectF();
        private final Path workPath = new Path();
        private final float[] radii = new float[8];
        private final Matrix shaderMatrix = new Matrix();
        private final int[] shaderColors = new int[3];
        private LinearGradient sheenShader;
        private LinearGradient rimShader;
        private boolean cachedDark;
        private int cachedTransparency = -1;

        CardChrome() {
            rimPaint.setStyle(Paint.Style.STROKE);
        }

        private void ensureShaders(boolean dark, int transparency) {
            final int clamped = SettingsCardTransparency.clamp(transparency);
            if (sheenShader != null && rimShader != null && cachedDark == dark && cachedTransparency == clamped) {
                return;
            }
            cachedDark = dark;
            cachedTransparency = clamped;
            shaderColors[0] = SettingsCardTransparency.topSheenTopColor(dark, clamped);
            shaderColors[1] = SettingsCardTransparency.topSheenMidColor(dark, clamped);
            shaderColors[2] = 0x00ffffff;
            sheenShader = new LinearGradient(0f, 0f, 0f, 0.34f, shaderColors, SHEEN_STOPS, Shader.TileMode.CLAMP);

            shaderColors[0] = SettingsCardTransparency.rimTopColor(dark, clamped);
            shaderColors[1] = SettingsCardTransparency.rimMidColor(dark, clamped);
            shaderColors[2] = SettingsCardTransparency.rimBottomColor(dark, clamped);
            rimShader = new LinearGradient(0f, 0f, 0f, 1f, shaderColors, RIM_STOPS, Shader.TileMode.CLAMP);
        }

        void drawDropShadow(Canvas canvas, RectF rect, float top, float bottom, boolean dark, int transparency, float alpha) {
            final int shadow = SettingsCardTransparency.dropShadowColor(dark, transparency);
            final int scaledAlpha = Math.round((shadow >>> 24) * alpha);
            if (scaledAlpha <= 0 || rect.width() <= 0f || rect.height() <= 0f) return;
            shadowPaint.setColor(scaledAlpha << 24);
            final float dy = AndroidUtilities.dpf2(1f);
            workRect.set(rect.left, rect.top + dy, rect.right, rect.bottom + dy);
            drawShape(canvas, workRect, top, bottom, shadowPaint);
        }

        void drawOverlay(Canvas canvas, RectF rect, float top, float bottom, boolean dark, int transparency, float alpha) {
            if (rect.width() <= 0f || rect.height() <= 0f || alpha <= 0.02f) return;
            ensureShaders(dark, transparency);
            final int paintAlpha = Math.round(255f * Math.min(1f, alpha));
            shaderMatrix.setScale(1f, Math.max(1f, rect.height()));
            shaderMatrix.postTranslate(0f, rect.top);

            sheenShader.setLocalMatrix(shaderMatrix);
            sheenPaint.setShader(sheenShader);
            sheenPaint.setColor(Color.WHITE);
            sheenPaint.setAlpha(paintAlpha);
            drawShape(canvas, rect, top, bottom, sheenPaint);

            final float sw = Math.max(1f, AndroidUtilities.dpf2(SettingsCardTransparency.CARD_RIM_DP));
            final float inset = sw * 0.5f;
            workRect.set(rect);
            workRect.inset(inset, inset);
            if (workRect.width() <= 0f || workRect.height() <= 0f) return;
            rimShader.setLocalMatrix(shaderMatrix);
            rimPaint.setStrokeWidth(sw);
            rimPaint.setShader(rimShader);
            rimPaint.setColor(Color.WHITE);
            rimPaint.setAlpha(paintAlpha);
            drawShape(canvas, workRect, Math.max(0f, top - inset), Math.max(0f, bottom - inset), rimPaint);
        }

        void drawRowDivider(Canvas canvas, int width, float y, float startInset, float endInset,
                            boolean rtl, boolean dark, int transparency) {
            final float left = rtl ? endInset : startInset;
            final float right = width - (rtl ? startInset : endInset);
            if (right <= left) return;
            final float thickness = Math.max(1f, AndroidUtilities.dpf2(SettingsCardTransparency.DIVIDER_DP));
            dividerPaint.setColor(SettingsCardTransparency.dividerColor(dark, transparency));
            canvas.drawRect(left, y - thickness * 0.5f, right, y + thickness * 0.5f, dividerPaint);
        }

        private void drawShape(Canvas canvas, RectF r, float top, float bottom, Paint paint) {
            if (top <= 0f && bottom <= 0f) {
                canvas.drawRect(r, paint);
            } else if (top == bottom) {
                canvas.drawRoundRect(r, top, top, paint);
            } else {
                workPath.rewind();
                radii[0] = radii[1] = radii[2] = radii[3] = Math.max(0f, top);
                radii[4] = radii[5] = radii[6] = radii[7] = Math.max(0f, bottom);
                workPath.addRoundRect(r, radii, Path.Direction.CW);
                canvas.drawPath(workPath, paint);
            }
        }
    }
}
