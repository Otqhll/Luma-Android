package org.telegram.ui;

import org.junit.Test;
import org.telegram.lumamotion.MotionCurves;
import org.telegram.ui.Components.LumaHomeLayout;

import static org.junit.Assert.*;

public class StudioHomeGeometryTest {
    @Test public void buttonClearsBothRowsAndDockEvenInAShortWindow() {
        StudioHomeGeometry layout = new StudioHomeGeometry();
        for (float density : new float[]{1f, 1.5f, 2.75f, 4f}) {
            for (boolean folders : new boolean[]{true, false}) {
                for (int row : new int[]{38, 41, 45}) {
                    for (int button : new int[]{44, 56, 64}) {
                        for (int dock : new int[]{46, 56, 64}) {
                            for (int margin : new int[]{0, 6, 20}) {
                                layout.measure(density, folders, row, button, dock, margin);
                                float height = Math.round(Math.max(218 * density, layout.minHeight()));
                                float bottom = layout.fabBottom(height);
                                float lastRow = layout.rowTop + 2 * layout.rowHeight;
                                assertTrue(bottom - layout.fabSize >= lastRow + 7 * density);
                                assertTrue(bottom + 7 * density <= height - layout.dockHeight - layout.dockBottomMargin);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test public void springBetweenOuterTabsKeepsTheWholeMarkerInsideTheBar() {
        for (int frame = 0; frame <= 100; frame++) {
            float progress = MotionCurves.elastic(frame / 100f);
            for (float raw : new float[]{3 * progress, 3 * (1 - progress)}) {
                float index = LumaHomeLayout.indicatorPosition(raw, 4);
                assertTrue(index >= 0f && index <= 3f);
                if (raw >= 0f && raw <= 3f) assertEquals(raw, index, 0f);
            }
        }
    }

    @Test public void nonFiniteOrUndersizedBoundsStaySafeAndPreventRowOverlap() {
        StudioHomeGeometry layout = new StudioHomeGeometry();
        layout.measure(Float.NaN, true, 41, 56, 54, 6);
        assertEquals(0f, layout.minHeight(), 0f);
        assertEquals(0f, layout.fabBottom(Float.NaN), 0f);

        layout.measure(2f, false, -10, -20, -30, -5);
        assertEquals(88f, layout.rowTop, 0f);
        assertEquals(0f, layout.rowHeight, 0f);
        assertEquals(0f, layout.fabSize, 0f);
        assertEquals(0f, layout.dockHeight, 0f);
        assertEquals(12f, layout.dockBottomMargin, 0f);

        layout.measure(2f, true, 45, 64, 64, 20);
        float minFabBottom = layout.rowTop + 2f * layout.rowHeight + 16f + layout.fabSize;
        assertEquals(minFabBottom, layout.fabBottom(50f), 0.001f);
        assertEquals(minFabBottom, layout.fabBottom(Float.POSITIVE_INFINITY), 0.001f);
    }
}
