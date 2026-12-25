package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** Shortcuts under the Settings identity header. No account data is duplicated here. */
public final class PersonalSettingsShortcuts extends ViewGroup {
    private static final OvershootInterpolator RELEASE_INTERPOLATOR = new OvershootInterpolator(1.7f);

    private final BadgeIconDrawable[] icons = new BadgeIconDrawable[3];
    private final Paint capsuleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capsuleRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capsuleSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF capsuleRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient rimGradient = new LinearGradient(
            0f, 0f, 0f, 1f, 0xFFFFFFFF, 0x24FFFFFF, Shader.TileMode.CLAMP);
    private final LinearGradient sheenGradient = new LinearGradient(
            0f, 0f, 0f, 0.38f, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    private LinearGradient fillGradient;

    private int columns;
    private boolean sideIcons;
    private boolean rtl;
    private int transparency;
    private SettingsActionInk.Colors colors;
    private boolean darkSurface;
    private int fillAlpha = 255;

    public PersonalSettingsShortcuts(Context context, Runnable profiles, Runnable wallpapers, Runnable controls) {
        super(context);
        setWillNotDraw(false);
        setClipChildren(false);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(10), dp(4), dp(10), dp(12));
        capsuleRim.setStyle(Paint.Style.STROKE);
        dividerPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStrokeCap(Paint.Cap.ROUND);
        addTile(R.drawable.msg_limit_accounts, R.string.AccountGalleryTitle, profiles);
        addTile(R.drawable.msg_gallery, R.string.ModShortcutWallpapers, wallpapers);
        addTile(R.drawable.msg_customize, R.string.ModShortcutControls, controls);
    }

    private void addTile(int icon, int title, Runnable action) {
        int index = getChildCount();
        icons[index] = new BadgeIconDrawable(getContext().getDrawable(icon).mutate());
        TextView tile = new TextView(getContext()) {
            private boolean usingCustomBounce;

            @Override
            public void setPressed(boolean pressed) {
                if (isPressed() == pressed) {
                    super.setPressed(pressed);
                    return;
                }
                super.setPressed(pressed);
                if (CustomUiConfig.isCustomMode()) {
                    usingCustomBounce = true;
                    CustomUiDrawHelper.applyPressBounce(this, pressed);
                } else {
                    if (usingCustomBounce) {
                        usingCustomBounce = false;
                        CustomUiDrawHelper.applyPressBounce(this, false);
                    }
                    animate().cancel();
                    if (pressed) {
                        animate().scaleX(0.955f).scaleY(0.955f)
                                .setDuration(85)
                                .setInterpolator(CubicBezierInterpolator.EASE_OUT)
                                .start();
                    } else {
                        animate().scaleX(1f).scaleY(1f)
                                .setDuration(190)
                                .setInterpolator(RELEASE_INTERPOLATOR)
                                .start();
                    }
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                animate().cancel();
                setScaleX(1f);
                setScaleY(1f);
                super.onDetachedFromWindow();
            }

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
        tile.setMinHeight(dp(58));
        tile.setCompoundDrawablePadding(dp(6));
        tile.setFocusable(true);
        tile.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            action.run();
        });
        addView(tile, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    private void arrange(int count, boolean side) {
        if (columns == count && sideIcons == side && rtl == LocaleController.isRTL) return;
        columns = count;
        sideIcons = side;
        rtl = LocaleController.isRTL;
        int badgePx = dp(side ? 30 : 32);
        int iconPx = dp(18);
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            BadgeIconDrawable icon = icons[i];
            icon.setSizes(badgePx, iconPx);
            tile.setGravity(side ? LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL : Gravity.CENTER);
            tile.setCompoundDrawablesWithIntrinsicBounds(side && !rtl ? icon : null, side ? null : icon,
                    side && rtl ? icon : null, null);
            int x = dp(side ? 14 : 6);
            int y = dp(side ? 10 : 11);
            tile.setPadding(x, y, x, y);
        }
        paintTiles();
    }

    // Reflow the existing buttons, preserving their IDs, focus and callbacks across split-screen changes.
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int widest = 0;
        int badgeWidth = dp(32);
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            TextView tile = (TextView) getChildAt(i);
            widest = Math.max(widest, (int) Math.ceil(Layout.getDesiredWidth(tile.getText(), tile.getPaint())));
        }
        int padding = getPaddingLeft() + getPaddingRight();
        int cell = Math.max(dp(56), Math.max(widest, badgeWidth) + 2 * dp(6));
        int width = resolveSize(padding + cell * count, widthSpec);
        int space = Math.max(0, width - padding);
        int cols = space >= count * cell ? count : space >= 2 * cell ? 2 : 1;
        // Slightly shrink text on compact single-row tiles so long labels fit cleanly.
        float targetSp = (cols == count && widest + 2 * dp(6) > space / (float) count) ? 11.5f : 12.5f;
        for (int i = 0; i < count; i++) {
            TextView tile = (TextView) getChildAt(i);
            float currentPx = tile.getTextSize();
            float wantedPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, targetSp, getResources().getDisplayMetrics());
            if (Math.abs(currentPx - wantedPx) > 0.25f) {
                tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp);
            }
        }
        // Side-by-side icons make the multi-row layout less tall; never squeeze the label.
        arrange(cols, cols < count && space / cols >= widest + dp(30) + dp(6) + 2 * dp(14));
        int height = getPaddingTop() + getPaddingBottom();
        for (int start = 0; start < count; start += columns) {
            int rowEnd = Math.min(count, start + columns);
            int rowCount = rowEnd - start;
            int rowHeight = 0;
            for (int i = start; i < rowEnd; i++) {
                View tile = getChildAt(i);
                int indexInRow = i - start;
                int column = rtl ? rowCount - 1 - indexInRow : indexInRow;
                int tileWidth = (column + 1) * space / rowCount - column * space / rowCount;
                tile.measure(MeasureSpec.makeMeasureSpec(Math.max(0, tileWidth), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                rowHeight = Math.max(rowHeight, tile.getMeasuredHeight());
            }
            for (int i = start; i < rowEnd; i++) {
                View tile = getChildAt(i);
                if (tile.getMeasuredHeight() != rowHeight) {
                    tile.measure(MeasureSpec.makeMeasureSpec(tile.getMeasuredWidth(), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                }
            }
            height += rowHeight;
        }
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int space = getWidth() - getPaddingLeft() - getPaddingRight();
        int count = getChildCount();
        int y = getPaddingTop();
        for (int start = 0; start < count; start += columns) {
            int rowEnd = Math.min(count, start + columns);
            int rowCount = rowEnd - start;
            int rowHeight = 0;
            for (int i = start; i < rowEnd; i++) {
                View tile = getChildAt(i);
                int indexInRow = i - start;
                int column = rtl ? rowCount - 1 - indexInRow : indexInRow;
                int x = getPaddingLeft() + column * space / rowCount;
                int w = tile.getMeasuredWidth();
                int h = tile.getMeasuredHeight();
                tile.layout(x, y, x + w, y + h);
                rowHeight = Math.max(rowHeight, h);
            }
            y += rowHeight;
        }
    }

    private void applyUnitShader(Paint paint, LinearGradient shader, RectF bounds, int alpha) {
        shaderMatrix.setScale(1f, bounds.height());
        shaderMatrix.postTranslate(bounds.left, bounds.top);
        shader.setLocalMatrix(shaderMatrix);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(shader);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (colors == null || fillGradient == null || columns == 0) return;
        float left = getPaddingLeft();
        float top = getPaddingTop();
        float right = getWidth() - getPaddingRight();
        float bottom = getHeight() - getPaddingBottom();
        if (right <= left || bottom <= top) return;

        float outer = dp(18);
        capsuleRect.set(left, top, right, bottom);
        applyUnitShader(capsuleFill, fillGradient, capsuleRect, fillAlpha);
        canvas.drawRoundRect(capsuleRect, outer, outer, capsuleFill);
        capsuleFill.setShader(null);

        if (transparency > 0) {
            applyUnitShader(capsuleSheen, sheenGradient, capsuleRect, darkSurface ? 18 : 26);
            canvas.drawRoundRect(capsuleRect, outer, outer, capsuleSheen);
            capsuleSheen.setShader(null);
        }

        float rimW = Math.max(1f, dpf2(0.65f));
        float inset = rimW * 0.5f;
        capsuleRect.inset(inset, inset);
        capsuleRim.setStrokeWidth(rimW);
        if (darkSurface) {
            applyUnitShader(capsuleRim, rimGradient, capsuleRect, transparency > 0 ? 52 : 36);
            canvas.drawRoundRect(capsuleRect, Math.max(0f, outer - inset), Math.max(0f, outer - inset), capsuleRim);
            capsuleRim.setShader(null);
        } else {
            capsuleRim.setShader(null);
            capsuleRim.setColor(ColorUtils.setAlphaComponent(Color.BLACK, transparency > 0 ? 28 : 18));
            canvas.drawRoundRect(capsuleRect, Math.max(0f, outer - inset), Math.max(0f, outer - inset), capsuleRim);
        }

        // Draw aligned hairline dividers between rows and columns inside the capsule.
        float divW = Math.max(1f, dpf2(0.6f));
        dividerPaint.setStrokeWidth(divW);
        dividerPaint.setColor(darkSurface ? 0x22FFFFFF : 0x15000000);
        int count = getChildCount();
        float vInset = dp(14);
        float hInset = dp(16);
        for (int start = 0; start < count; start += columns) {
            int rowEnd = Math.min(count, start + columns);
            View first = getChildAt(start);
            if (start > 0 && right - hInset > left + hInset) {
                float divY = first.getTop();
                canvas.drawLine(left + hInset, divY, right - hInset, divY, dividerPaint);
            }
            for (int i = start; i + 1 < rowEnd; i++) {
                View tile = getChildAt(i);
                float divX = rtl ? tile.getLeft() : tile.getRight();
                float rowTop = tile.getTop();
                float rowBottom = tile.getBottom();
                if (rowBottom - rowTop > vInset * 2f) {
                    canvas.drawLine(divX, rowTop + vInset, divX, rowBottom - vInset, dividerPaint);
                }
            }
        }
    }

    public void setWallpaperTransparency(int percent, Theme.ResourcesProvider resources) {
        if (transparency == percent) return;
        transparency = percent;
        updateColors(resources);
        invalidate();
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
        int solid = colors.fill() | 0xff000000;
        fillAlpha = colors.fill() >>> 24;
        boolean lightInk = ColorUtils.calculateLuminance(colors.ink()) > ColorUtils.calculateLuminance(solid);
        darkSurface = lightInk;
        // Shift only in the contrast-preserving direction so both stops keep >= 4.5:1 legibility.
        int fillTop = lightInk ? solid : ColorUtils.blendARGB(solid, Color.WHITE, 0.25f);
        int fillBottom = lightInk ? ColorUtils.blendARGB(solid, Color.BLACK, 0.12f) : solid;
        fillGradient = new LinearGradient(0f, 0f, 0f, 1f, fillTop, fillBottom, Shader.TileMode.CLAMP);

        int badgeFill = ColorUtils.setAlphaComponent(colors.accent(), lightInk ? 42 : 26);
        int badgeComposite = ColorUtils.compositeColors(badgeFill, solid);
        int badgeIconTint = CustomUiDrawHelper.readableText(colors.accent(), badgeComposite);
        int badgeRim = lightInk
                ? ColorUtils.setAlphaComponent(ColorUtils.blendARGB(colors.accent(), Color.WHITE, 0.35f), 68)
                : ColorUtils.setAlphaComponent(colors.accent(), 46);
        int badgeSpec = lightInk ? 0x30FFFFFF : 0x52FFFFFF;

        int outer = dp(18);
        int count = getChildCount();
        for (int start = 0; start < count; start += columns) {
            int rowEnd = Math.min(count, start + columns);
            int rowCount = rowEnd - start;
            boolean firstRow = start == 0;
            boolean lastRow = rowEnd >= count;
            for (int i = start; i < rowEnd; i++) {
                TextView tile = (TextView) getChildAt(i);
                tile.setTextColor(colors.ink());
                icons[i].update(badgeFill, badgeRim, badgeSpec, badgeIconTint);
                int indexInRow = i - start;
                int col = rtl ? rowCount - 1 - indexInRow : indexInRow;
                int tl = firstRow && col == 0 ? outer : 0;
                int tr = firstRow && col == rowCount - 1 ? outer : 0;
                int br = lastRow && col == rowCount - 1 ? outer : 0;
                int bl = lastRow && col == 0 ? outer : 0;

                GradientDrawable ring = new GradientDrawable();
                ring.setColor(Color.TRANSPARENT);
                ring.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
                ring.setStroke(dp(2), colors.accent());
                StateListDrawable outline = new StateListDrawable();
                outline.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                        new InsetDrawable(ring, dp(2)));
                tile.setForeground(outline);

                Drawable selector = Theme.createSimpleSelectorRoundRectDrawable(tl, tr, br, bl,
                        Color.TRANSPARENT, ColorUtils.setAlphaComponent(colors.accent(), lightInk ? 34 : 24), Color.WHITE);
                tile.setBackground(selector);
            }
        }
        invalidate();
    }

    /** Crisp squircle icon container with concentric hairline rim and zero per-frame allocations. */
    private static final class BadgeIconDrawable extends Drawable {
        private final Drawable icon;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint specPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Rect iconBounds = new Rect();
        private int badgeSize;
        private int iconSize;
        private int viewAlpha = 255;
        private int rimColor;
        private int specColor;

        BadgeIconDrawable(Drawable icon) {
            this.icon = icon;
            rimPaint.setStyle(Paint.Style.STROKE);
            specPaint.setStyle(Paint.Style.STROKE);
            specPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setSizes(int badgePx, int iconPx) {
            if (badgeSize == badgePx && iconSize == iconPx) return;
            badgeSize = badgePx;
            iconSize = iconPx;
            setBounds(0, 0, badgePx, badgePx);
        }

        void update(int fill, int rim, int spec, int iconTint) {
            fillPaint.setColor(fill);
            rimColor = rim;
            specColor = spec;
            icon.setTint(iconTint);
            invalidateSelf();
        }

        @Override
        public int getIntrinsicWidth() {
            return badgeSize > 0 ? badgeSize : icon.getIntrinsicWidth();
        }

        @Override
        public int getIntrinsicHeight() {
            return badgeSize > 0 ? badgeSize : icon.getIntrinsicHeight();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float size = Math.min(b.width(), b.height());
            float corner = size * 0.34f;
            float rimW = Math.max(1f, dpf2(0.65f));
            float inset = rimW * 0.5f;

            rect.set(b.left, b.top, b.right, b.bottom);
            int baseFillAlpha = Color.alpha(fillPaint.getColor());
            fillPaint.setAlpha(Math.round(baseFillAlpha * (viewAlpha / 255f)));
            canvas.drawRoundRect(rect, corner, corner, fillPaint);
            fillPaint.setAlpha(baseFillAlpha);

            rect.inset(inset, inset);
            rimPaint.setStrokeWidth(rimW);
            rimPaint.setColor(ColorUtils.setAlphaComponent(rimColor,
                    Math.round(Color.alpha(rimColor) * (viewAlpha / 255f))));
            canvas.drawRoundRect(rect, Math.max(0f, corner - inset), Math.max(0f, corner - inset), rimPaint);

            float specInset = rimW + dpf2(0.35f);
            float specY = b.top + specInset;
            float specSpan = Math.max(0f, corner * 0.85f);
            if (b.right - specSpan > b.left + specSpan) {
                specPaint.setStrokeWidth(Math.max(0.8f, dpf2(0.55f)));
                specPaint.setColor(ColorUtils.setAlphaComponent(specColor,
                        Math.round(Color.alpha(specColor) * (viewAlpha / 255f))));
                canvas.drawLine(b.left + specSpan, specY, b.right - specSpan, specY, specPaint);
            }

            int iw = icon.getIntrinsicWidth();
            int ih = icon.getIntrinsicHeight();
            int target = iconSize > 0 ? iconSize : Math.round(size * 0.56f);
            int drawW = target;
            int drawH = target;
            if (iw > 0 && ih > 0 && iw != ih) {
                if (iw > ih) drawH = Math.max(1, Math.round(target * (ih / (float) iw)));
                else drawW = Math.max(1, Math.round(target * (iw / (float) ih)));
            }
            int cx = b.centerX();
            int cy = b.centerY();
            iconBounds.set(cx - drawW / 2, cy - drawH / 2, cx - drawW / 2 + drawW, cy - drawH / 2 + drawH);
            icon.setBounds(iconBounds);
            icon.setAlpha(viewAlpha);
            icon.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            viewAlpha = Math.max(0, Math.min(255, alpha));
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            icon.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
