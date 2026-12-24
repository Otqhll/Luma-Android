package org.telegram.messenger.forkgram;

/** Reduces only the sticker artist's drawing box, in pixels; neither upsizes nor reserves extra padding. */
public final class CompactStickerSize {
    private CompactStickerSize() {}

    public static int bound(int stockBound, int minimum, boolean compact) {
        if (!compact || stockBound <= 0 || stockBound <= minimum) return stockBound;
        return (int) Math.max(Math.max(0, minimum), Math.round(stockBound * (2.0 / 3.0)));
    }
}
