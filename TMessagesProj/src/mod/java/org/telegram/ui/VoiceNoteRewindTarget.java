package org.telegram.ui;

final class VoiceNoteRewindTarget {
    private VoiceNoteRewindTarget() {}

    /** Returns -1 for an unknown position or duration, otherwise a bounded millisecond seek. */
    static long fiveSecondsBack(long positionMs, long durationMs) {
        if (positionMs < 0 || durationMs <= 0) return -1;
        return Math.max(0, Math.min(positionMs, durationMs) - 5_000L);
    }
}
