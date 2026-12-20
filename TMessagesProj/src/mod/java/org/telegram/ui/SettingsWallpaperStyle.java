package org.telegram.ui;


import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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

/** Visual fixes specific to the Settings tab over a Luma wallpaper. */
final class SettingsWallpaperStyle implements RecyclerView.OnChildAttachStateChangeListener {
    static final Typeface SECONDARY_WEIGHT = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final UniversalRecyclerView list;
    private final Utilities.Callback5<android.graphics.Canvas, android.graphics.RectF, Float, Float, Float> sectionDrawer;
    private boolean active;
    private int transparency;

    private final Theme.ResourcesProvider resources;
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rimRect = new RectF();
    private final Path rimPath = new Path();
    private final float[] rimRadii = new float[8];
    private SettingsActionInk.Section colors;

    SettingsWallpaperStyle(UniversalRecyclerView list, Theme.ResourcesProvider resources) {
        this.list = list;
        this.resources = resources;
        rimPaint.setStyle(Paint.Style.STROKE);
        // The original drawer owns clipping and corners. Only its section color changes;
        // the gray gutters stay clear, and native transition alpha is applied exactly once.
        final Theme.ResourcesProvider paint = new Theme.ResourcesProvider() {
            @Override public int getColor(int key) {
                return key == Theme.key_windowBackgroundWhite && colors != null ? colors.fill() : Theme.getColor(key, resources);
            }
            // The input colors already went through the screen's provider (including compact mode).
            @Override public boolean isCompactMode() { return false; }
        };
        sectionDrawer = (canvas, rect, top, bottom, alpha) -> {
            RecyclerListView.drawBackgroundRect(canvas, rect, top, bottom, alpha, paint);
            if (colors != null && rect.width() > 0 && rect.height() > 0 && alpha > 0.02f) {
                boolean dark = resources != null ? resources.isDark() : Theme.isCurrentThemeDark();
                float sw = AndroidUtilities.dpf2(0.60f);
                rimPaint.setStrokeWidth(sw);
                rimPaint.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK,
                        Math.round((dark ? 32 : 20) * alpha)));
                rimRect.set(rect);
                rimRect.inset(sw * 0.5f, sw * 0.5f);
                if (top <= 0 && bottom <= 0) {
                    canvas.drawRect(rimRect, rimPaint);
                } else if (top == bottom) {
                    canvas.drawRoundRect(rimRect, top, top, rimPaint);
                } else {
                    rimPath.rewind();
                    rimRadii[0] = rimRadii[1] = rimRadii[2] = rimRadii[3] = Math.max(0f, top - sw * 0.5f);
                    rimRadii[4] = rimRadii[5] = rimRadii[6] = rimRadii[7] = Math.max(0f, bottom - sw * 0.5f);
                    rimPath.addRoundRect(rimRect, rimRadii, Path.Direction.CW);
                    canvas.drawPath(rimPath, rimPaint);
                }
            }
        };
        list.addOnChildAttachStateChangeListener(this);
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
        final SettingsActionInk.Section next = !active ? null : SettingsActionInk.section(
                Theme.getColor(Theme.key_windowBackgroundWhite, resources),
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
}
