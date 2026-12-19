package org.telegram.ui.Components.glass;

/** Lays out the icon and its label as one centered group above the optional selection marker. */
public final class DockTabGeometry {
    public float iconSize;
    public float iconCenterY;
    public float labelTop;

    public void measure(float width, float height, float requestedIcon, float labelHeight,
                        float labelVisibility, float markerHeight, float gap) {
        float usable = Math.max(0, height - markerHeight);
        float maxIcon = Math.max(0, Math.min(width, usable) - 2 * gap);
        float solo = Math.min(requestedIcon, maxIcon);
        float withLabel = Math.min(solo, Math.max(0, usable - labelHeight - 3 * gap));
        iconSize = solo + (withLabel - solo) * labelVisibility;
        iconCenterY = (usable - (labelHeight + gap) * labelVisibility) * 0.5f;
        labelTop = iconCenterY + iconSize * 0.5f + gap;
    }

    /**
     * Give every visible destination a usable hit area before allocating extra width for long
     * labels. Hidden tabs have zero preferred width. Never exceed the measured content bounds,
     * even after rounding or when six tabs cannot physically fit six full size targets.
     */
    public static void fitTouchTargets(float[] preferred, int size, int maxWidth, int minTouch, int[] pixels) {
        double total = 0;
        int visible = 0;
        for (int i = 0; i < size; i++) {
            pixels[i] = 0;
            if (preferred[i] > 0) {
                total += preferred[i];
                visible++;
            }
        }
        if (visible == 0 || maxWidth <= 0) return;
        int floor = Math.min(minTouch, maxWidth / visible);
        int target = Math.min(maxWidth, Math.max((int) Math.round(total), visible * floor));
        int extra = target - visible * floor;
        double weights = 0;
        for (int i = 0; i < size; i++) {
            if (preferred[i] > floor) weights += preferred[i] - floor;
        }
        double cursor = 0;
        int previous = 0;
        for (int i = 0; i < size; i++) {
            if (preferred[i] <= 0) continue;
            cursor += weights > 0 ? extra * (Math.max(0, preferred[i] - floor) / weights)
                    : extra / (double) visible;
            int edge = (int) Math.round(cursor);
            pixels[i] = floor + edge - previous;
            previous = edge;
        }
    }
}
