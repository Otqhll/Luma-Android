package org.telegram.ui.Components;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class SliderStepPositionTest {
    @Test
    public void savedDockOpacityStartsBetweenStopsAndMovesToItsImmediateNeighbours() {
        float position = SliderStepPosition.position(30, 100, 5, 78);
        assertEquals(9.6f, position, 0.0001f);
        assertEquals(9, SliderStepPosition.adjacent(position, true));   // 75%, not 70%
        assertEquals(10, SliderStepPosition.adjacent(position, false)); // 80%, not 85%
    }

    @Test
    public void aValueOnTheGridMovesExactlyOneStop() {
        float position = SliderStepPosition.position(30, 100, 5, 80);
        assertEquals(10f, position, 0f);
        assertEquals(9, SliderStepPosition.adjacent(position, true));
        assertEquals(11, SliderStepPosition.adjacent(position, false));
    }

    @Test
    public void aShorterLastIntervalStillUsesItsActualValues() {
        assertEquals(11.5f, SliderStepPosition.position(25, 200, 15, 195), 0.0001f);
        assertEquals(12f, SliderStepPosition.position(25, 200, 15, 200), 0f);
        assertEquals(0f, SliderStepPosition.position(25, 200, 15, 10), 0f);
    }
}
