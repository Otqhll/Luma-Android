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
        this.text = text == null ? "" : text;
        this.ellipsizer = ellipsizer;
    }

    CharSequence fit(float width, float size) {
        if (ellipsizer == null) return text;
        if (Float.isNaN(width) || width <= 0f) width = 0f;
        else if (Float.isInfinite(width)) width = Float.MAX_VALUE;
        if (Float.isNaN(size) || Float.isInfinite(size) || size < 0f) size = 0f;
        if (rendered == null || width != lastWidth || size != lastSize) {
            CharSequence fitted = ellipsizer.fit(text, width);
            rendered = fitted == null ? "" : fitted;
            lastWidth = width;
            lastSize = size;
        }
        return rendered;
    }
}
