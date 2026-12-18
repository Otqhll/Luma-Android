package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class MusicDragIntentTest {
    @Test public void keepTapUntilAndroidSlopThenCancelTheNativeClickJustOnce() {
        MusicDragIntent g = new MusicDragIntent();g.begin(8,36);
        assertFalse(g.observe(8,6));assertFalse(g.moved());assertEquals(0,g.direction(8,6,false));
        assertTrue(g.observe(9,3));assertTrue(g.moved());assertFalse(g.observe(20,1));
        assertEquals(0,g.direction(35.9f,0,false));assertEquals(-1,g.direction(36,0,false));
    }
    @Test public void directionMirrorsOnlyForThePerAppLanguage() {
        MusicDragIntent g = new MusicDragIntent();
        for (boolean rtl : new boolean[]{false,true}) for (int delta : new int[]{-60,60}) {
            g.begin(8,36);g.observe(delta,5);assertEquals((delta<0)^rtl?1:-1,g.direction(delta,5,rtl));
        }
    }
    @Test public void verticalStartCannotBeReclassifiedAsTrackSkip() {
        MusicDragIntent g = new MusicDragIntent();g.begin(8,36);
        assertTrue(g.observe(4,12));assertFalse(g.observe(60,12));assertEquals(0,g.direction(60,1,false));
        g.begin(8,36);g.observe(45,28);assertEquals(0,g.direction(45,28,false));
        g.begin(8,36);g.observe(60,30);assertEquals(-1,g.direction(60,30,false));
    }
    @Test public void interruptionsAndBadCoordinatesDoNotPoisonTheNextGesture() {
        MusicDragIntent g = new MusicDragIntent();
        for (float invalid : new float[]{Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY}) {
            g.begin(8,36);assertTrue(g.observe(invalid,0));assertEquals(0,g.direction(-80,0,false));
            g.begin(8,36);g.observe(-70,0);assertEquals(0,g.direction(-70,invalid,false));
        }
        g.begin(8,36);g.reject();assertTrue(g.observe(0,0));assertEquals(0,g.direction(70,0,false));
        g.begin(8,36);g.observe(-70,0);assertEquals(1,g.direction(-70,0,false));
    }
}
