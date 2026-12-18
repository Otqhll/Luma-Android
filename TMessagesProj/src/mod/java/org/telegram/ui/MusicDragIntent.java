package org.telegram.ui;

/** Geometry of one touch. Does not read Android input, account state or playback state. */
final class MusicDragIntent {
    private int slop, minimum;
    private boolean moved, cancelled;

    private static boolean invalid(float v) {
        return Float.isNaN(v) || Float.isInfinite(v); // Available on the minimum Android version.
    }

    void begin(int touchSlop, int minDistance) {
        slop = Math.max(0, touchSlop);
        minimum = Math.max(1, minDistance);
        moved = cancelled = false;
    }

    void reject() {
        cancelled = true;
    }

    /** Returns true exactly once when this gesture must stop behaving like a native text tap. */
    boolean observe(float dx, float dy) {
        float x = Math.abs(dx), y = Math.abs(dy);
        if (invalid(x) || invalid(y) || y > slop && y >= x) cancelled = true;
        if (!moved && (cancelled || x > slop || y > slop)) {
            moved = true;
            return true;
        }
        return false;
    }

    boolean moved() {
        return moved;
    }

    /** -1 previous, +1 next, or 0 for a tap, vague drag, or interrupted sequence. */
    int direction(float dx, float dy, boolean rtl) {
        float x = Math.abs(dx), y = Math.abs(dy);
        if (!moved || cancelled || invalid(x) || invalid(y) || x < minimum || x < 2f * y) return 0;
        return (rtl ? dx > 0 : dx < 0) ? 1 : -1;
    }
}
