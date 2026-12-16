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
}
