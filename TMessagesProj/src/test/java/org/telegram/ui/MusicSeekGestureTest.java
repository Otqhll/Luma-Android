package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class MusicSeekGestureTest {
    @Test public void releasesOnlyOntoTheOriginalItem() {
        MusicSeekGesture gesture = new MusicSeekGesture();
        Object first = new Object();
        Object second = new Object();
        assertFalse(gesture.isDragging());
        gesture.begin(first);
        assertTrue(gesture.isDraggingOn(first));
        assertTrue(gesture.end(first));
        assertFalse(gesture.isDragging());
        gesture.begin(first);
        assertFalse(gesture.end(second));
    }

    @Test public void automaticAdvanceThenRepeatDoesNotRestoreAStaleDrag() {
        MusicSeekGesture gesture = new MusicSeekGesture();
        Object first = new Object();
        Object second = new Object();
        gesture.begin(first);
        gesture.trackChanged(second);
        gesture.trackChanged(first);
        assertTrue(gesture.isDragging());
        assertFalse(gesture.end(first));
    }

    @Test public void aDetachedOrInterruptedDragStillConsumesItsRelease() {
        MusicSeekGesture gesture = new MusicSeekGesture();
        Object track = new Object();
        gesture.begin(null);
        assertFalse(gesture.end(null));
        gesture.begin(track);
        gesture.interrupt();
        assertTrue(gesture.isDragging());
        assertFalse(gesture.end(track));
    }
}
