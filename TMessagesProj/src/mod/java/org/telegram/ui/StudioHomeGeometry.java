package org.telegram.ui;

/** Vertical bounds in the unscaled preview. The action button sits below both example chats. */
final class StudioHomeGeometry {
    boolean folders;
    float rowTop, rowHeight, fabSize, dockHeight, dockBottomMargin;
    private float gap;

    void measure(float density, boolean folders, int rowDp, int fabDp, int dockDp, int marginDp) {
        this.folders = folders;
        rowTop = density * (folders ? 67 : 44);
        rowHeight = density * rowDp;
        fabSize = density * fabDp * .56f;
        dockHeight = density * dockDp * .56f;
        dockBottomMargin = density * (6 + marginDp * .4f);
        gap = density * 8;
    }

    float minHeight() {
        return rowTop + 2 * rowHeight + gap + fabSize + gap + dockHeight + dockBottomMargin;
    }

    float fabBottom(float height) {
        return height - dockBottomMargin - dockHeight - gap;
    }
}
