package org.telegram.ui;

/** Whole-pixel gift rail coordinates for Android's manifest-independent RTL fallback. */
final class TryOnRailGeometry {
    private TryOnRailGeometry() {}

    static int mirror(int width, int left, int childWidth) {
        return width - left - childWidth;
    }

    static int restoreLogicalStart(int oldRange, int oldOffset, int newRange) {
        int relativeToStart = Math.max(0, oldRange - oldOffset);
        return Math.max(0, newRange - relativeToStart);
    }
}
