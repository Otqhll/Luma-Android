package org.telegram.ui;

/** Vertical bounds in the unscaled preview. The action button sits below both example chats. */
final class StudioHomeGeometry {
    boolean folders;
    float rowTop, rowHeight, fabSize, dockHeight, dockBottomMargin;
    private float gap;

    void measure(float density, boolean folders, int rowDp, int fabDp, int dockDp, int marginDp) {
        final float d = (!Float.isNaN(density) && !Float.isInfinite(density) && density > 0f) ? density : 0f;
        this.folders = folders;
        rowTop = d * (folders ? 67f : 44f);
        rowHeight = d * Math.max(0, rowDp);
        fabSize = d * Math.max(0, fabDp) * 0.56f;
        dockHeight = d * Math.max(0, dockDp) * 0.56f;
        dockBottomMargin = d * (6f + Math.max(0, marginDp) * 0.4f);
        gap = d * 8f;
    }

    float minHeight() {
        return rowTop + 2f * rowHeight + gap + fabSize + gap + dockHeight + dockBottomMargin;
    }

    float fabBottom(float height) {
        float floor = rowTop + 2f * rowHeight + gap + fabSize;
        if (Float.isNaN(height) || Float.isInfinite(height)) return floor;
        return Math.max(floor, height - dockBottomMargin - dockHeight - gap);
    }
}
