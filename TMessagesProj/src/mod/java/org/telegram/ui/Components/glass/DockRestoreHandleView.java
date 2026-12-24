package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;

import java.util.function.IntPredicate;

/** Tap or drag up to restore the dock. A horizontal drag advances one visible page. */
public final class DockRestoreHandleView extends View {
    private final IntPredicate movePage;
    private final Theme.ResourcesProvider resourcesProvider;
    private final DockPalette palette = new DockPalette();
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final Path chevPath = new Path();
    private float downX;
    private float downY;
    private boolean triggered;
    private int unreadCount;

    public DockRestoreHandleView(Context context, Theme.ResourcesProvider resourcesProvider,
                                 Runnable restore, IntPredicate movePage) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        this.movePage = movePage;
        setFocusable(true);
        setContentDescription(getString(R.string.MainTabsRestore));
        setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(this, false);
            if (restore != null) restore.run();
        });
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(AndroidUtilities.dpf2(0.95f));
        chevPaint.setStyle(Paint.Style.STROKE);
        chevPaint.setStrokeCap(Paint.Cap.ROUND);
        chevPaint.setStrokeJoin(Paint.Join.ROUND);
        chevPaint.setStrokeWidth(AndroidUtilities.dpf2(1.5f));
    }

    public void updatePosition(boolean showHandle, float visibility) {
        float factor = showHandle && !Float.isNaN(visibility) && !Float.isInfinite(visibility)
                ? MathUtils.clamp((.68f - visibility) / .68f, 0f, 1f) : 0f;
        setAlpha(factor);
        setScaleX(lerp(.68f, 1f, factor));
        setScaleY(lerp(.68f, 1f, factor));
        setTranslationY(lerp(dp(16), 0f, factor));
        boolean interactive = factor >= .5f;
        setImportantForAccessibility(interactive ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(interactive);
        setVisibility(factor > .01f ? VISIBLE : GONE);
    }

    public void setUnreadCount(int count) {
        int clamped = Math.max(0, count);
        if (unreadCount != clamped) {
            unreadCount = clamped;
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != VISIBLE || getAlpha() < 0.1f) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getRawX();
            downY = event.getRawY();
            triggered = false;
            animatePress(true);
            return true;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            triggered = true;
            animatePress(false);
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (triggered) {
                return true;
            }
            float dx = event.getRawX() - downX;
            float dy = downY - event.getRawY();
            if (dy > dp(14) && dy > Math.abs(dx)) {
                triggered = true;
                setTranslationY(0f);
                performClick();
            } else if (Math.abs(dx) > dp(28) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                triggered = true;
                if (movePage != null && movePage.test(dx < 0 ? 1 : -1)) {
                    CustomUiDrawHelper.performHaptic(this, false);
                }
                animatePress(false);
            } else if (dy > 0) {
                setTranslationY(-Math.min(dp(10), dy * 0.65f));
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            animatePress(false);
            if (!triggered && action == MotionEvent.ACTION_UP
                    && Math.abs(event.getRawX() - downX) < dp(16) && Math.abs(event.getRawY() - downY) < dp(16)) {
                performClick();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void animatePress(boolean down) {
        if (!isAttachedToWindow() || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
            setTranslationY(0f);
            return;
        }
        float scale = down ? 1.06f : 1f;
        animate().scaleX(scale).scaleY(scale).translationY(0f).setDuration(down ? 95 : 165)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT).start();
    }

    @Override
    protected void onDetachedFromWindow() {
        animate().cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        setContentDescription(getString(R.string.MainTabsRestore));
        invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.Button.class.getName());
        if (unreadCount > 0) {
            info.setContentDescription(android.text.TextUtils.concat(getContentDescription(), ", ",
                    LocaleController.formatPluralString("NewMessages", unreadCount)));
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        boolean hasUnread = unreadCount > 0;
        float pw = dp(hasUnread ? 68 : 58);
        float ph = dp(19);
        float left = (w - pw) * 0.5f;
        float top = h - ph - dp(4);
        pillRect.set(left, top, left + pw, top + ph);
        float r = ph * 0.5f;

        int bgCol = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        boolean custom = CustomUiConfig.isCustomMode();
        if (custom) {
            palette.update(resourcesProvider);
            bgCol = DockPalette.surface(bgCol, Theme.getColor(Theme.key_glass_targetMainTabs, resourcesProvider), dark);
        }
        int accent = custom ? palette.fill : Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        int dividerCol = Theme.getColor(Theme.key_divider, resourcesProvider);
        int iconCol = custom ? palette.restoreInk : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);

        // Soft ambient shadow
        glowPaint.setColor(dark ? 0x36000000 : 0x18000000);
        canvas.drawRoundRect(left + dp(1), top + dp(1.5f), left + pw - dp(1), top + ph + dp(2f), r, r, glowPaint);

        // Frosted glass pill matching the dock aesthetic
        pillPaint.setShader(null);
        pillPaint.setColor(ColorUtils.setAlphaComponent(bgCol, dark ? 182 : 210));
        canvas.drawRoundRect(pillRect, r, r, pillPaint);

        strokePaint.setShader(null);
        strokePaint.setStrokeWidth(AndroidUtilities.dpf2(0.65f));
        strokePaint.setColor(ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : dividerCol, dark ? 48 : 110));
        canvas.drawRoundRect(pillRect, r, r, strokePaint);

        // Upward chevron (+ subtle glowing accent unread dot if unread > 0)
        float cy = top + ph * 0.5f;
        float cx = w * 0.5f - (hasUnread ? dp(5.5f) : 0f);
        chevPaint.setColor(custom ? iconCol : ColorUtils.setAlphaComponent(iconCol, 210));
        chevPath.rewind();
        chevPath.moveTo(cx - dp(4.5f), cy + dp(1.5f));
        chevPath.lineTo(cx, cy - dp(2.2f));
        chevPath.lineTo(cx + dp(4.5f), cy + dp(1.5f));
        canvas.drawPath(chevPath, chevPaint);

        if (hasUnread) {
            float dotX = w * 0.5f + dp(10.5f);
            badgePaint.setColor(ColorUtils.setAlphaComponent(accent, 72));
            canvas.drawCircle(dotX, cy, dp(5.2f), badgePaint);
            badgePaint.setColor(accent);
            canvas.drawCircle(dotX, cy, dp(2.9f), badgePaint);
        }
    }
}
