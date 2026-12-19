package org.telegram.lumamotion;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** A single replay on demand, even while the user is comparing styles before enabling them. */
public final class MotionPreview extends LinearLayout {
    private final ValueAnimator animation = new ValueAnimator();
    private final Runnable replay = this::play;
    private final View rail;
    private float position;
    private boolean end;

    public MotionPreview(Context context, int accent, int surface) {
        super(context);
        int color = CustomUiDrawHelper.ensureContrast(accent, surface, 3);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(52));
        setPadding(dp(6), 0, dp(6), 0);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        setContentDescription(getString(R.string.LumaMotionPreview));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setFocusable(true);
        setOnClickListener(v -> play());

        TextView label = new TextView(context);
        label.setText(getContentDescription());
        label.setTextColor(CustomUiDrawHelper.readableText(accent, surface));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        rail = new View(context) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final int ink = CustomUiDrawHelper.contrastText(color);

            @Override protected void onDraw(Canvas canvas) {
                float w = getWidth(), h = getHeight(), y = h / 2f;
                if (w < h) return;
                p.setColor(ColorUtils.setAlphaComponent(color, 32));
                canvas.drawRoundRect(0, 0, w, h, y, y, p);
                float start = y + dp(8);
                p.setColor(color);
                canvas.drawCircle(start, y, dp(2), p);
                canvas.drawCircle(w - start, y, dp(2), p);
                float t = LocaleController.isRTL ? 1f - position : position;
                float x = start + (w - 2 * start) * t;
                float radius = y - dp(4);
                float half = radius + dp(4);
                canvas.drawRoundRect(x - half, y - radius, x + half, y + radius, radius, radius, p);
                p.setColor(ink);
                for (int i = -1; i <= 1; i++) canvas.drawCircle(x + i * dp(5), y, dp(1.5f), p);
            }
        };
        addView(rail, new LayoutParams(dp(108), dp(36)));
        animation.addUpdateListener(a -> {
            position = (float) a.getAnimatedValue();
            rail.invalidate();
        });
    }

    public void afterSpeedChange() {
        removeCallbacks(replay);
        postDelayed(replay, 160);
    }

    public void play() {
        removeCallbacks(replay);
        animation.cancel();
        end = !end;
        float target = end ? 1f : 0f;
        if (!LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            position = target;
            rail.invalidate();
            return;
        }
        int style = CustomUiConfig.getMotionStyle();
        LumaMotion curves = LumaMotion.forStyle(style);
        animation.setFloatValues(position, target);
        animation.setDuration(MotionCurves.duration(style, true, CustomUiConfig.getUiAnimDurationScale()));
        animation.setInterpolator(style == MotionCurves.SPRING ? curves.bounce : curves.move);
        animation.start();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(replay);
        animation.cancel();
        super.onDetachedFromWindow();
    }
}
