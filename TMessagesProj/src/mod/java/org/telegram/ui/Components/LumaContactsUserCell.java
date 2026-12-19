package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Paint;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.widget.FrameLayout;

import org.telegram.ui.Cells.UserCell;

/** Enlarged typography only in the main contacts directory. Keep binding, row semantics and RTL in UserCell. */
public final class LumaContactsUserCell extends UserCell {
    private static final int NAME_DP = 15, STATUS_DP = 13;
    private int nameDp = NAME_DP, statusDp = STATUS_DP;
    private int largeHeight;
    private float rowDensity;

    public LumaContactsUserCell(Context context) {
        super(context, 58, 1, false);
        setCallCellStyle(58);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        final int nameSize = ContactsRowTypography.largerDp(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, NAME_DP, metrics), metrics.density, NAME_DP);
        final int statusSize = ContactsRowTypography.largerDp(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, STATUS_DP, metrics), metrics.density, STATUS_DP);

        if (nameSize != nameDp || statusSize != statusDp || rowDensity != metrics.density) {
            rowDensity = metrics.density;
            nameDp = nameSize;
            statusDp = statusSize;
            nameTextView.setTextSize(nameDp);
            statusTextView.setTextSize(statusDp);
            final FrameLayout.LayoutParams name = (FrameLayout.LayoutParams) nameTextView.getLayoutParams();
            final FrameLayout.LayoutParams status = (FrameLayout.LayoutParams) statusTextView.getLayoutParams();
            if (nameDp > NAME_DP || statusDp > STATUS_DP) {
                name.height = textHeight(nameTextView.getPaint());
                status.height = textHeight(statusTextView.getPaint());
                status.topMargin = ContactsRowTypography.nextLineTop(name.topMargin, name.height, dp(2));
                largeHeight = ContactsRowTypography.rowHeight(super.getRowHeightPx(), status.topMargin, status.height, dp(8));
            } else {
                name.height = status.height = dp(20);
                status.topMargin = dp(32);
                largeHeight = 0;
            }
        }

        super.onMeasure(widthSpec, heightSpec);
    }

    private static int textHeight(Paint paint) {
        final Paint.FontMetricsInt fm = paint.getFontMetricsInt();
        return Math.max(dp(20), fm.bottom - fm.top + dp(2));
    }

    @Override protected int getRowHeightPx() {
        return Math.max(super.getRowHeightPx(), largeHeight);
    }
}
