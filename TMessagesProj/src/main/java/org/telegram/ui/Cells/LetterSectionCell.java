/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Cells;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.CustomUiDrawHelper;

public class LetterSectionCell extends FrameLayout {

    private TextView textView;
    private Paint primaryChip;
    private Paint primaryRim;
    private Theme.ResourcesProvider primaryResources;
    private int primarySurface, primaryInk;
    private int previousRawInk;
    private boolean havePrimaryColors;

    public LetterSectionCell(Context context) {
        super(context);
        setLayoutParams(new ViewGroup.LayoutParams(dp(12 + 64), dp(64)));

        textView = new TextView(getContext());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        textView.setTypeface(AndroidUtilities.bold());
        ThemeBind.textColor(textView, Theme.key_windowBackgroundWhiteGrayText4);
        textView.setGravity(Gravity.CENTER);
        addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL, 12, 0, 0, 0));
    }

    public void setLetter(String letter) {
        textView.setText(letter.toUpperCase());
    }

    public void setLetterTextSize(float sizeDp) {
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
    }

    /** Main Contacts uses a small opaque alphabet chip, not a series of low-contrast floating letters. */
    public void setMainContactsStyle(Theme.ResourcesProvider provider) {
        if (primaryChip == null) primaryChip = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (primaryRim == null) {
            primaryRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            primaryRim.setStyle(Paint.Style.STROKE);
            primaryRim.setStrokeWidth(Math.max(1f, dp(0.55f)));
        }
        primaryResources = provider;
        havePrimaryColors = false;
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (primaryChip != null && textView.length() > 0) {
            final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, primaryResources) | 0xFF000000;
            final int raw = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, primaryResources);
            if (!havePrimaryColors || primarySurface != surface || previousRawInk != raw) {
                havePrimaryColors = true;
                primarySurface = surface;
                previousRawInk = raw;
                primaryInk = CustomUiDrawHelper.readableText(raw, surface);
            }
            if (textView.getCurrentTextColor() != primaryInk) textView.setTextColor(primaryInk);
            final float centerX = textView.getX() + textView.getWidth() * 0.5f;
            final float centerY = textView.getY() + textView.getHeight() * 0.5f;
            final float halfWidth = Math.min(textView.getWidth() * 0.5f,
                    Math.max(dp(14), textView.getPaint().measureText(textView.getText().toString()) * 0.5f + dp(7)));
            final float halfHeight = Math.min(textView.getHeight() * 0.5f,
                    Math.max(dp(14), (textView.getPaint().descent() - textView.getPaint().ascent()) * 0.5f + dp(1)));
            float a = textView.getAlpha();
            boolean dark = Theme.isCurrentThemeDark();
            primaryChip.setColor(primarySurface);
            primaryChip.setAlpha(Math.round(a * (dark ? 210f : 228f)));
            canvas.drawRoundRect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight,
                    dp(10), dp(10), primaryChip);
            if (primaryRim != null) {
                primaryRim.setColor(dark ? 0x26FFFFFF : 0x18000000);
                primaryRim.setAlpha(Math.round(a * (dark ? 38f : 24f)));
                canvas.drawRoundRect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight,
                        dp(10), dp(10), primaryRim);
            }
        }
        super.dispatchDraw(canvas);
    }

    /** Appearance of the letter: it fades in, grows and slides from the left. */
    public void setLetterProgress(float progress) {
        textView.setAlpha(progress);
        final float scale = 0.6f + 0.4f * progress;
        textView.setScaleX(scale);
        textView.setScaleY(scale);
        textView.setTranslationX(-dp(10) * (1f - progress));
    }

    public void setCellHeight(int height) {
        setLayoutParams(new ViewGroup.LayoutParams(dp(54), height));
    }
}
