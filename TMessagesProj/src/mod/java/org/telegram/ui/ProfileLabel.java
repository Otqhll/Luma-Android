package org.telegram.ui;

/** A label belongs to one card and one typeface. Drop the entire card when privacy changes. */
final class ProfileLabel {
    interface Ellipsizer {
        CharSequence fit(String text, float width);
    }

    final String text;
    private final Ellipsizer ellipsizer;
    private float lastWidth, lastSize;
    private CharSequence rendered;

    ProfileLabel(String text, Ellipsizer ellipsizer) {
        this.text = text;
        this.ellipsizer = ellipsizer;
    }

    CharSequence fit(float width, float size) {
        width = Math.max(0, width);
        if (rendered == null || width != lastWidth || size != lastSize) {
            rendered = ellipsizer.fit(text, width);
            lastWidth = width;
            lastSize = size;
        }
        return rendered;
    }
}
