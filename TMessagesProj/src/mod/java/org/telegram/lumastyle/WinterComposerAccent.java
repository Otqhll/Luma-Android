package org.telegram.lumastyle;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import org.telegram.messenger.AndroidUtilities;

/** Small, symmetric winter trim inside the composer’s upper edge, below the input children. */
public final class WinterComposerAccent {
    private static final Paint INK = new Paint(Paint.ANTI_ALIAS_FLAG);

    private WinterComposerAccent() {}

    public static void draw(Canvas canvas, Rect island) {
        final float density = AndroidUtilities.density;
        if (!(density > 0) || island.width() < 144f * density || island.height() < 36f * density) {
            return;
        }
        final float x = island.exactCenterX();
        final float y = island.top + 3.5f * density;
        final float half = 13f * density;
        final float backing = 1.65f * density;
        INK.setColor(0xFF173344);
        canvas.drawRoundRect(x - half, y - backing, x + half, y + backing,
                backing, backing, INK);

        INK.setColor(0xFFBAF2EB);
        final float dot = .68f * density;
        canvas.drawCircle(x - 9f * density, y, dot, INK);
        canvas.drawCircle(x + 9f * density, y, dot, INK);
        canvas.drawCircle(x - 5f * density, y, dot, INK);
        canvas.drawCircle(x + 5f * density, y, dot, INK);
        final float star = 1.2f * density;
        canvas.drawRect(x - dot / 2f, y - star, x + dot / 2f, y + star, INK);
        canvas.drawRect(x - star, y - dot / 2f, x + star, y + dot / 2f, INK);
    }
}
