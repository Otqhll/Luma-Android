package org.telegram.lumamotion;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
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

/** A tab change on demand, including when comparing styles before enabling them. */
public final class MotionPreview extends LinearLayout {
    private final ValueAnimator animation = new ValueAnimator();
    private final Runnable replay = this::play;
    private final View rail;
    private float position;
    private boolean end;

    public MotionPreview(Context context, int accent, int surface) {
        super(context);
        int track = ColorUtils.blendARGB(ColorUtils.setAlphaComponent(surface, 255),
                ColorUtils.setAlphaComponent(accent, 255), .08f);
        int color = CustomUiDrawHelper.ensureContrast(accent, track, 3);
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
            private final Path indicator = new Path();
            private final int muted = CustomUiDrawHelper.readableText(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2), track);
            private final int ink = CustomUiDrawHelper.contrastText(color);
            private final Drawable contacts = icon(R.drawable.msg_contacts, muted);
            private final Drawable calls = icon(R.drawable.msg_calls, muted);
            private final Drawable selectedContacts = icon(R.drawable.msg_contacts, ink);
            private final Drawable selectedCalls = icon(R.drawable.msg_calls, ink);

            private Drawable icon(int resource, int tint) {
                Drawable icon = getContext().getDrawable(resource).mutate();
                icon.setTint(tint);
                return icon;
            }

            @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                int r = dp(10);
                int first = LocaleController.isRTL ? 3 * w / 4 : w / 4;
                int second = w - first;
                contacts.setBounds(first - r, h / 2 - r, first + r, h / 2 + r);
                calls.setBounds(second - r, h / 2 - r, second + r, h / 2 + r);
                selectedContacts.setBounds(contacts.getBounds());
                selectedCalls.setBounds(calls.getBounds());
            }

            @Override protected void onDraw(Canvas canvas) {
                float w = getWidth(), h = getHeight(), y = h / 2f;
                if (w < h) return;
                p.setColor(track);
                canvas.drawRoundRect(0, 0, w, h, y, y, p);
                contacts.draw(canvas);
                calls.draw(canvas);

                float t = LocaleController.isRTL ? 1f - position : position;
                float x = w * (.25f + .5f * t);
                float half = w * .19f;
                float radius = y - dp(3);
                indicator.rewind();
                indicator.addRoundRect(x - half, y - radius, x + half, y + radius, radius, radius, Path.Direction.CW);
                p.setColor(color);
                canvas.drawPath(indicator, p);
                canvas.save();
                canvas.clipPath(indicator);
                selectedContacts.draw(canvas);
                selectedCalls.draw(canvas);
                canvas.restore();
            }
        };
        rail.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(rail, new LayoutParams(dp(108), dp(36)));
        animation.addUpdateListener(a -> {
            position = (float) a.getAnimatedValue();
            rail.invalidate();
        });
    }

    public void afterSpeedChange() {
        removeCallbacks(replay);
        if (isAttachedToWindow() && LumaMotion.canAnimateInteraction()) postDelayed(replay, 100);
    }

    public void play() {
        removeCallbacks(replay);
        animation.cancel();
        end = !end;
        float target = end ? 1f : 0f;
        if (!LumaMotion.canAnimateInteraction() || position == target) {
            position = target;
            rail.invalidate();
            return;
        }
        int style = CustomUiConfig.getMotionStyle();
        animation.setFloatValues(position, target);
        animation.setDuration(MotionCurves.tabDuration(style, CustomUiConfig.getUiAnimDurationScale(),
                Math.abs(target - position)));
        animation.setInterpolator(LumaMotion.tabCurve(style));
        animation.start();
    }

    @Override public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        PressMotion.update(this, pressed);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(replay);
        animation.cancel();
        position = end ? 1f : 0f;
        super.onDetachedFromWindow();
    }
}
