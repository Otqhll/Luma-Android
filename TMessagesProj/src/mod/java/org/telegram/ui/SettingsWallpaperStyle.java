package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.UniversalRecyclerView;

/** Visual fixes specific to the Settings tab over a Luma wallpaper. */
final class SettingsWallpaperStyle implements RecyclerView.OnChildAttachStateChangeListener {
    static final Typeface SECONDARY_WEIGHT = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final UniversalRecyclerView list;
    private final TextView subtitle;
    private final Drawable stockBackground;
    private final Typeface stockTypeface;
    private final int stockWidth, stockLeft, stockRight;
    private final int paddingLeft, paddingTop, paddingRight, paddingBottom;
    private final GradientDrawable capsule = new GradientDrawable();
    private final Utilities.Callback5<android.graphics.Canvas, android.graphics.RectF, Float, Float, Float> sectionDrawer;
    private boolean active;
    private int transparency;

    SettingsWallpaperStyle(UniversalRecyclerView list, TextView subtitle) {
        this.list = list;
        this.subtitle = subtitle;
        stockBackground = subtitle.getBackground();
        stockTypeface = subtitle.getTypeface();
        final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) subtitle.getLayoutParams();
        stockWidth = params.width;
        stockLeft = params.leftMargin;
        stockRight = params.rightMargin;
        paddingLeft = subtitle.getPaddingLeft();
        paddingTop = subtitle.getPaddingTop();
        paddingRight = subtitle.getPaddingRight();
        paddingBottom = subtitle.getPaddingBottom();
        capsule.setCornerRadius(dp(12));
        sectionDrawer = (canvas, rect, top, bottom, alpha) -> list.drawBackgroundRect(canvas, rect,
                top, bottom, alpha * SettingsCardTransparency.opacity(transparency));
        list.addOnChildAttachStateChangeListener(this);
    }

    boolean setActive(boolean enabled) {
        if (active == enabled) return false;
        active = enabled;
        // The default bitmap decoration backfills inverse corners with the opaque page color.
        // Draw the same section color into real rounded shapes instead.
        list.setSectionsBackgroundDrawer(active ? sectionDrawer : null);
        for (int i = 0; i < list.getChildCount(); i++) {
            styleRow(list.getChildAt(i), active);
        }

        final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) subtitle.getLayoutParams();
        params.width = active ? ViewGroup.LayoutParams.WRAP_CONTENT : stockWidth;
        params.leftMargin = active ? dp(16) : stockLeft;
        params.rightMargin = active ? dp(16) : stockRight;
        subtitle.setLayoutParams(params);
        subtitle.setBackground(active ? capsule : stockBackground);
        subtitle.setPadding(active ? dp(10) : paddingLeft, paddingTop,
                active ? dp(10) : paddingRight, paddingBottom);
        subtitle.setTypeface(active ? SECONDARY_WEIGHT : stockTypeface);
        refreshSubtitleVisibility();
        return true;
    }

    boolean isActive() { return active; }

    boolean setTransparency(int percent) {
        if (transparency == percent) return false;
        transparency = percent;
        if (active) {
            for (int i = 0; i < list.getChildCount(); i++) styleRow(list.getChildAt(i), true);
            list.invalidate();
        }
        return true;
    }

    void updateSubtitleColor(int stockColor, Theme.ResourcesProvider provider) {
        final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider) | 0xff000000;
        capsule.setColor(SettingsCardTransparency.color(surface, active ? transparency : 0));
        subtitle.setTextColor(active ? readableSecondary(stockColor, surface, transparency) : stockColor);
    }

    void refreshSubtitleVisibility() {
        subtitle.setVisibility(active && subtitle.length() == 0 ? View.INVISIBLE : View.VISIBLE);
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
        if (view instanceof SettingsActivity.SettingCell row) row.setWallpaperVisuals(active, active ? transparency : 0);
    }
}
