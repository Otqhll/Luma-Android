package org.telegram.messenger.forkgram;

/** Reduces only the sticker artist's drawing box, in pixels; neither upsizes nor reserves extra padding. */
public final class CompactStickerSize {
    private CompactStickerSize() {}

    public static int bound(int stockBound, int minimum, boolean compact) {
        if (!compact || stockBound <= minimum) return stockBound;
        return Math.max(minimum, Math.round(stockBound * (2f / 3f)));
    }
}
