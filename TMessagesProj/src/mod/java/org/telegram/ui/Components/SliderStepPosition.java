package org.telegram.ui.Components;

/** Interpolate persisted values which lie between the current control's gesture stops. */
final class SliderStepPosition {
    private SliderStepPosition() {}

    static float position(int minimum, int maximum, int interval, float value) {
        final float bounded = Math.max(minimum, Math.min(maximum, value));
        final int lowerStep = (int) ((bounded - minimum) / interval);
        final int lower = minimum + lowerStep * interval;
        if (lower >= maximum) return lowerStep;
        final int upper = Math.min(maximum, lower + interval);
        return lowerStep + (bounded - lower) / (upper - lower);
    }

    static int adjacent(float position, boolean backward) {
        return backward ? (int) Math.ceil(position) - 1 : (int) Math.floor(position) + 1;
    }
}
