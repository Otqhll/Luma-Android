package org.telegram.ui.Components;

/** Interpolate persisted values which lie between the current control's gesture stops. */
final class SliderStepPosition {
    private SliderStepPosition() {}

    static float position(int minimum, int maximum, int interval, float value) {
        if (interval <= 0 || maximum <= minimum || Float.isNaN(value)) return 0f;
        final float bounded = Math.max(minimum, Math.min(maximum, value));
        final int lowerStep = (int) (((double) bounded - minimum) / interval);
        final long lower = (long) minimum + (long) lowerStep * interval;
        if (lower >= maximum) return lowerStep;
        final long upper = Math.min(maximum, lower + interval);
        return lowerStep + (bounded - lower) / (float) (upper - lower);
    }

    static int adjacent(float position, boolean backward) {
        if ((Float.isNaN(position) || Float.isInfinite(position))) return 0;
        return backward ? (int) Math.ceil(position) - 1 : (int) Math.floor(position) + 1;
    }
}
