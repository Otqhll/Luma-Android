package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class VoiceNoteRewindTargetTest {
    @Test
    public void seeksFromActualMillisecondsAndClampsStart() {
        assertEquals(5501, VoiceNoteRewindTarget.fiveSecondsBack(10501, 26000));
        assertEquals(0, VoiceNoteRewindTarget.fiveSecondsBack(0, 14000));
        assertEquals(0, VoiceNoteRewindTarget.fiveSecondsBack(4999, 14000));
        assertEquals(0, VoiceNoteRewindTarget.fiveSecondsBack(5000, 14000));
        assertEquals(1, VoiceNoteRewindTarget.fiveSecondsBack(5001, 14000));
    }

    @Test
    public void refusesUnknownAndBoundsUnexpectedPositions() {
        assertEquals(-1, VoiceNoteRewindTarget.fiveSecondsBack(-1, 100000));
        assertEquals(-1, VoiceNoteRewindTarget.fiveSecondsBack(1000, 0));
        assertEquals(-1, VoiceNoteRewindTarget.fiveSecondsBack(1000, Long.MIN_VALUE + 1));
        assertEquals(9000, VoiceNoteRewindTarget.fiveSecondsBack(15000, 14000));
        assertEquals(0, VoiceNoteRewindTarget.fiveSecondsBack(6200, 4200));
    }
}
