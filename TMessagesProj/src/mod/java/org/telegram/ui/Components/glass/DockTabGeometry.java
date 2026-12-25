package org.telegram.ui.Components.glass;

/** Lays out the icon and its label as one centered group above the optional selection marker. */
public final class DockTabGeometry {
    public float iconSize;
    public float iconCenterY;
    public float labelTop;

    public void measure(float width, float height, float requestedIcon, float labelHeight,
                        float labelVisibility, float markerHeight, float gap) {
        float w = (!Float.isNaN(width) && !Float.isInfinite(width)) ? Math.max(0f, width) : 0f;
        float h = (!Float.isNaN(height) && !Float.isInfinite(height)) ? Math.max(0f, height) : 0f;
        float req = (!Float.isNaN(requestedIcon) && !Float.isInfinite(requestedIcon)) ? Math.max(0f, requestedIcon) : 0f;
        float lbl = (!Float.isNaN(labelHeight) && !Float.isInfinite(labelHeight)) ? Math.max(0f, labelHeight) : 0f;
        float vis = (!Float.isNaN(labelVisibility) && !Float.isInfinite(labelVisibility)) ? Math.max(0f, Math.min(1f, labelVisibility)) : 0f;
        float marker = (!Float.isNaN(markerHeight) && !Float.isInfinite(markerHeight)) ? Math.max(0f, markerHeight) : 0f;
        float g = (!Float.isNaN(gap) && !Float.isInfinite(gap)) ? Math.max(0f, gap) : 0f;

        float usable = Math.max(0f, h - marker);
        float maxIcon = Math.max(0f, Math.min(w, usable) - 2f * g);
        float solo = Math.min(req, maxIcon);
        float withLabel = Math.min(solo, Math.max(0f, usable - lbl - 3f * g));
        iconSize = solo + (withLabel - solo) * vis;
        iconCenterY = Math.max(0f, (usable - (lbl + g) * vis) * 0.5f);
        labelTop = iconCenterY + iconSize * 0.5f + g;
    }

    /**
     * Give every visible destination a usable hit area before allocating extra width for long
     * labels. Hidden tabs have zero preferred width. Never exceed the measured content bounds,
     * even after rounding or when six tabs cannot physically fit six full size targets.
     */
    public static void fitTouchTargets(float[] preferred, int size, int maxWidth, int minTouch, int[] pixels) {
        if (preferred == null || pixels == null || size <= 0) return;
        int n = Math.min(size, Math.min(preferred.length, pixels.length));
        double total = 0;
        int visible = 0;
        for (int i = 0; i < n; i++) {
            pixels[i] = 0;
            float w = preferred[i];
            if ((!Float.isNaN(w) && !Float.isInfinite(w)) && w > 0f) {
                total += w;
                visible++;
            }
        }
        if (visible == 0 || maxWidth <= 0) return;
        int floor = Math.min(Math.max(0, minTouch), maxWidth / visible);
        int target = (int) Math.min(maxWidth, Math.max(Math.round(total), (long) visible * floor));
        int extra = target - visible * floor;
        double weights = 0;
        for (int i = 0; i < n; i++) {
            float w = preferred[i];
            if ((!Float.isNaN(w) && !Float.isInfinite(w)) && w > floor) weights += w - floor;
        }
        double cursor = 0;
        int previous = 0;
        for (int i = 0; i < n; i++) {
            float w = preferred[i];
            if ((Float.isNaN(w) || Float.isInfinite(w)) || w <= 0f) continue;
            cursor += weights > 0 ? extra * (Math.max(0d, w - floor) / weights)
                    : extra / (double) visible;
            int edge = (int) Math.round(cursor);
            pixels[i] = floor + edge - previous;
            previous = edge;
        }
    }
}
