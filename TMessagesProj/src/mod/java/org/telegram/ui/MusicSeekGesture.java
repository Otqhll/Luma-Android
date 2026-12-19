package org.telegram.ui;

/** A touch drag may seek only the item that owned it; keyboards do not start a drag. */
final class MusicSeekGesture {
    private boolean dragging;
    private Object owner;

    boolean isDragging() {
        return dragging;
    }

    boolean isDraggingOn(Object track) {
        return dragging && owner != null && owner == track;
    }

    void begin(Object track) {
        dragging = true;
        owner = track;
    }

    void trackChanged(Object current) {
        if (dragging && owner != current) interrupt();
    }

    void interrupt() {
        owner = null;
    }

    boolean end(Object track) {
        boolean apply = isDraggingOn(track);
        dragging = false;
        owner = null;
        return apply;
    }
}
