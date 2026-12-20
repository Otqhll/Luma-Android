package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** Shortcuts under the Settings identity header. No account data is duplicated here. */
public final class PersonalSettingsShortcuts extends ViewGroup {
    private final Drawable[] icons = new Drawable[4];
    private int columns;
    private boolean sideIcons;
    private boolean rtl;
    private int transparency;
    private SettingsActionInk.Colors colors;

    public PersonalSettingsShortcuts(Context context, Runnable profiles, Runnable preview, Runnable wallpapers, Runnable controls) {
        super(context);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(10), dp(4), dp(10), dp(12));
        addTile(R.drawable.msg_limit_accounts, R.string.AccountGalleryTitle, profiles);
        addTile(R.drawable.msg_gift_premium, R.string.ModTryShortcut, preview);
        addTile(R.drawable.msg_gallery, R.string.ModShortcutWallpapers, wallpapers);
        addTile(R.drawable.msg_customize, R.string.ModShortcutControls, controls);
    }

    private void addTile(int icon, int title, Runnable action) {
        int index = getChildCount();
        icons[index] = getContext().getDrawable(icon).mutate();
        TextView tile = new TextView(getContext()) {
            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        tile.setId(View.generateViewId());
        if (index > 0) {
            View previous = getChildAt(index - 1);
            previous.setNextFocusForwardId(tile.getId());
            tile.setAccessibilityTraversalAfter(previous.getId());
        }
        tile.setText(getString(title));
        tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tile.setTypeface(AndroidUtilities.bold());
        tile.setMaxLines(1);
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setMinHeight(dp(52));
        tile.setCompoundDrawablePadding(dp(5));
        tile.setFocusable(true);
        tile.setOnClickListener(v -> action.run());
        addView(tile, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    private void arrange(int count, boolean side) {
        if (columns == count && sideIcons == side && rtl == LocaleController.isRTL) return;
        columns = count;
        sideIcons = side;
        rtl = LocaleController.isRTL;
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            Drawable icon = icons[i];
            tile.setGravity(side ? LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL : Gravity.CENTER);
            tile.setCompoundDrawablesWithIntrinsicBounds(side && !rtl ? icon : null, side ? null : icon,
                    side && rtl ? icon : null, null);
            int x = dp(side ? 12 : 3);
            int y = dp(side ? 8 : 9);
            tile.setPadding(x, y, x, y);
        }
        paintTiles();
    }

    // Reflow the existing buttons, preserving their IDs, focus and callbacks across split-screen changes.
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int widest = 0;
        int iconWidth = 0;
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            widest = Math.max(widest, (int) Math.ceil(Layout.getDesiredWidth(tile.getText(), tile.getPaint())));
            iconWidth = Math.max(iconWidth, icons[i].getIntrinsicWidth());
        }
        int gutter = 2 * dp(2);
        int padding = getPaddingLeft() + getPaddingRight();
        int cell = Math.max(dp(48), Math.max(widest, iconWidth) + 2 * dp(4)) + gutter;
        int width = resolveSize(padding + cell * 4, widthSpec);
        int space = Math.max(0, width - padding);
        int count = space >= 4 * cell ? 4 : space >= 2 * cell ? 2 : 1;
        // Slightly shrink text on compact 4-column tiles so labels like "Управление" fit cleanly.
        float targetSp = (count == 4 && widest + 2 * dp(5) > space / 4f - gutter) ? 11.5f : 12.5f;
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            float currentPx = tile.getTextSize();
            float wantedPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, targetSp, getResources().getDisplayMetrics());
            if (Math.abs(currentPx - wantedPx) > 0.25f) {
                tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp);
            }
        }
        // Side-by-side icons make the two-row layout less tall; never squeeze the label.
        arrange(count, count < 4 && space / count >= widest + iconWidth + dp(5) + 2 * dp(12) + gutter);
        int height = getPaddingTop() + getPaddingBottom();
        for (int start = 0; start < getChildCount(); start += columns) {
            int rowHeight = 0;
            for (int i = start; i < start + columns; i++) {
                View tile = getChildAt(i);
                int column = rtl ? columns - 1 - i % columns : i % columns;
                int tileWidth = (column + 1) * space / columns - column * space / columns - gutter;
                tile.measure(MeasureSpec.makeMeasureSpec(Math.max(0, tileWidth), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                rowHeight = Math.max(rowHeight, tile.getMeasuredHeight());
            }
            for (int i = start; i < start + columns; i++) {
                View tile = getChildAt(i);
                if (tile.getMeasuredHeight() != rowHeight) {
                    tile.measure(MeasureSpec.makeMeasureSpec(tile.getMeasuredWidth(), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                }
            }
            height += rowHeight + (start == 0 ? 0 : gutter);
        }
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int space = getWidth() - getPaddingLeft() - getPaddingRight();
        int y = getPaddingTop();
        for (int i = 0; i < getChildCount(); i++) {
            View tile = getChildAt(i);
            int column = rtl ? columns - 1 - i % columns : i % columns;
            int x = getPaddingLeft() + column * space / columns + dp(2);
            tile.layout(x, y, x + tile.getMeasuredWidth(), y + tile.getMeasuredHeight());
            if ((i + 1) % columns == 0) y += tile.getMeasuredHeight() + 2 * dp(2);
        }
    }

    public void setWallpaperTransparency(int percent, Theme.ResourcesProvider resources) {
        if (transparency == percent) return;
        transparency = percent;
        updateColors(resources);
    }

    public void updateColors(Theme.ResourcesProvider resources) {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resources);
        int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, resources));
        int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources);
        SettingsActionInk.Colors next = SettingsActionInk.resolve(surface, text, accent, transparency);
        if (next.equals(colors)) return;
        colors = next;
        paintTiles();
    }

    private void paintTiles() {
        if (colors == null || columns == 0) return;
        int outer = dp(18), inner = dp(5);
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            tile.setTextColor(colors.ink());
            icons[i].setTint(colors.accent());
            int col = rtl ? columns - 1 - i % columns : i % columns;
            boolean firstRow = i < columns, lastRow = i + columns >= getChildCount();
            int tl = firstRow && col == 0 ? outer : inner, tr = firstRow && col == columns - 1 ? outer : inner;
            int br = lastRow && col == columns - 1 ? outer : inner, bl = lastRow && col == 0 ? outer : inner;
            GradientDrawable ring = new GradientDrawable();
            ring.setColor(Color.TRANSPARENT);
            ring.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
            ring.setStroke(dp(2), colors.accent());
            StateListDrawable outline = new StateListDrawable();
            outline.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                    new InsetDrawable(ring, dp(2)));
            tile.setForeground(outline);
            Drawable base = Theme.createSimpleSelectorRoundRectDrawable(tl, tr, br, bl, colors.fill(),
                    ColorUtils.setAlphaComponent(colors.accent(), 35), Color.WHITE);
            if (transparency > 0) {
                boolean dark = ColorUtils.calculateLuminance(colors.fill() | 0xff000000) <= 0.18;
                GradientDrawable rim = new GradientDrawable();
                rim.setColor(Color.TRANSPARENT);
                rim.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
                rim.setStroke(Math.max(1, dp(0.6f)),
                        ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 18));
                tile.setBackground(new LayerDrawable(new Drawable[]{base, rim}));
            } else {
                tile.setBackground(base);
            }
        }
    }
}
