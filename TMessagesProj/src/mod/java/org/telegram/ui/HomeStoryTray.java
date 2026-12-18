package org.telegram.ui;

/** UI state of one chat list. No persisted reveal state, story IDs, or network access. */
final class HomeStoryTray {
    private boolean available;
    private boolean revealed;

    void update(boolean eligible, boolean enabled, boolean hasPeerStories) {
        available = eligible && enabled && hasPeerStories;
        if (!available) revealed = false;
    }

    boolean available() { return available; }
    boolean compact() { return available && !revealed; }

    /** Compare the expected state to make duplicate/stale menu taps idempotent. */
    boolean setRevealed(boolean show) {
        if (!available || revealed == show) return false;
        revealed = show;
        return true;
    }

    void leave() { available = revealed = false; }
}
