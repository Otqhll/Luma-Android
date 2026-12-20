package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SettingsActionInk;

/** The Settings identity only presents the text already masked by SettingsActivity. */
final class SettingsIdentityHeader extends LinearLayout {
    final TextView name;
    final TextView detail;
    private final GradientDrawable capsule = new GradientDrawable();
    private final int insetHorizontal;
    private final int insetVertical;
    private final Typeface detailTypeface;
    private boolean wallpaper;

    SettingsIdentityHeader(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        insetHorizontal = dp(16);
        insetVertical = dp(6);
        setPadding(insetHorizontal, insetVertical, insetHorizontal, insetVertical);

        name = createLabel(context, 22);
        name.setTypeface(AndroidUtilities.bold());
        addView(name, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        detail = createLabel(context, 13);
        detailTypeface = detail.getTypeface();
        addView(detail, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        detail.setVisibility(View.GONE);
        capsule.setCornerRadius(dp(18));
    }

    private static TextView createLabel(Context context, int fontSize) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    void updateDetailVisibility() {
        detail.setVisibility(detail.length() == 0 ? View.GONE : View.VISIBLE);
    }

    void updateColors(boolean withWallpaper, int percent, int surface, int primary, int secondary) {
        if (wallpaper != withWallpaper) {
            wallpaper = withWallpaper;
            setBackground(wallpaper ? capsule : null);
            detail.setTypeface(wallpaper ? SettingsWallpaperStyle.SECONDARY_WEIGHT : detailTypeface);
            // Drawables can supply padding; reserve the same insets in every mode.
            setPadding(insetHorizontal, insetVertical, insetHorizontal, insetVertical);
        }
        if (withWallpaper) {
            SettingsActionInk.Colors colors = SettingsActionInk.resolve(surface, primary, secondary, percent);
            capsule.setColor(colors.fill());
            boolean dark = ColorUtils.calculateLuminance(surface | 0xff000000) <= 0.18;
            capsule.setStroke(Math.max(1, AndroidUtilities.dp(0.6f)),
                    ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 26 : 16));
            name.setTextColor(colors.ink());
            detail.setTextColor(colors.accent());
        } else {
            name.setTextColor(primary);
            detail.setTextColor(secondary);
        }
    }
}
