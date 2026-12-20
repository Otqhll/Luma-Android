package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;

/** Two illustrated library mixes. The same controls stay attached when the window changes size. */
final class MusicMixShelf extends MusicPairLayout<MusicMixShelf.Card> {
    private static final int PAPER = 0xfffcfbff;
    private static final int INK = 0xff201e26;
    MusicMixShelf(Context context, Card first, Card second) {
        super(context, first.rtl, first, second, 10, 8, Card::requestedWidth);
    }

    static final class Card extends FrameLayout {
        private final TextView open;
        private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int labelColor;
        private final boolean rtl;

        Card(Context context, boolean rtl, int start, int end, int labelColor, int playIcon,
             String name, String openDescription, String playDescription,
             OnClickListener onOpen, OnClickListener onPlay) {
            super(context);
            this.rtl = rtl;
            this.labelColor = labelColor;
            setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            GradientDrawable cover = new GradientDrawable(rtl ? GradientDrawable.Orientation.TR_BL
                    : GradientDrawable.Orientation.TL_BR, new int[]{start, end});
            cover.setCornerRadius(dp(18));
            cover.setStroke(Math.max(1, dp(0.6f)), 0x26ffffff);
            setBackground(cover);
            setClipToOutline(true);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

            // The full-size browse target and the overlaid play button are siblings. TalkBack can
            // navigate them separately; touching the artwork still opens the mix without playing it.
            open = new Button(context, null, 0);
            open.setAllCaps(false);
            open.setText(name);
            open.setTextSize(18);
            open.setTypeface(AndroidUtilities.bold());
            open.setTextColor(Color.WHITE);
            open.setContentDescription(openDescription);
            open.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.BOTTOM);
            open.setMinimumHeight(dp(112));
            open.setBackground(feedback(17, Color.TRANSPARENT, Color.WHITE, 0x21ffffff));
            open.setPadding(dp(14), dp(66), dp(14), dp(12));
            open.setFocusable(true);
            open.setOnClickListener(onOpen);
            ModActionKeys.bind(open);
            addView(open, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            ImageView play = new ImageButton(context, null, 0);
            play.setPadding(0, 0, 0, 0);
            play.setImageResource(playIcon);
            play.setScaleType(ImageView.ScaleType.CENTER);
            // The disc is on a fixed, dark artwork (not the user's surface). Fixed paper/ink colors
            // keep both icon and focus outline legible under unrelated light or custom themes.
            play.setColorFilter(INK);
            play.setBackground(feedback(24, PAPER, INK, 0x24000000));
            play.setContentDescription(playDescription);
            play.setFocusable(true);
            play.setOnClickListener(onPlay);
            ModActionKeys.bind(play);
            LayoutParams control = new LayoutParams(dp(48), dp(48), Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
            control.topMargin = dp(8);
            if (rtl) control.rightMargin = dp(10); else control.leftMargin = dp(10);
            addView(play, control);
        }

        int requestedWidth() {
            // Use this locale's text and the real scaled font instead of a device-orientation guess.
            return Math.max(dp(132), (int) Math.ceil(Layout.getDesiredWidth(open.getText(), open.getPaint()))
                    + open.getPaddingLeft() + open.getPaddingRight());
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            // Artwork is static, on the logical end. The pale label stays above the text region.
            float x = rtl ? getWidth() * .16f : getWidth() * .84f, y = dp(14);
            needle.setStyle(Paint.Style.FILL);
            needle.setColor(0x990e1019);
            canvas.drawCircle(x, y, dp(60), needle);
            needle.setStyle(Paint.Style.STROKE);
            needle.setStrokeWidth(dp(1));
            needle.setColor(0x33ffffff);
            for (int r = 22; r <= 58; r += 4) canvas.drawCircle(x, y, dp(r), needle);
            needle.setStyle(Paint.Style.FILL);
            needle.setColor(labelColor);
            canvas.drawCircle(x, y, dp(17), needle);
            needle.setColor(INK);
            canvas.drawCircle(x, y, dp(4), needle);
        }
    }

    private static RippleDrawable feedback(int radius, int fill, int focus, int ripple) {
        StateListDrawable body = new StateListDrawable();
        body.addState(new int[]{android.R.attr.state_focused}, shape(radius, fill, focus));
        body.addState(new int[0], shape(radius, fill, 0));
        return new RippleDrawable(ColorStateList.valueOf(ripple), body, shape(radius, Color.WHITE, 0));
    }

    private static GradientDrawable shape(int radius, int fill, int edge) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(fill);
        if (edge != 0) shape.setStroke(dp(3), edge);
        return shape;
    }
}
