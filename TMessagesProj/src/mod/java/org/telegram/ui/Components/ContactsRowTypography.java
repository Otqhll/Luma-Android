package org.telegram.ui.Components;

/** Pure layout calculations for the opt-in large-type Contacts row. */
final class ContactsRowTypography {
    private ContactsRowTypography() {}

    static int largerDp(float pixels, float density, int originalDp) {
        if (!(density > 0) || Float.isNaN(pixels) || Float.isInfinite(pixels)) return originalDp;
        return Math.max(originalDp, Math.min(34, Math.round(pixels / density)));
    }

    static int nextLineTop(int firstTop, int firstHeight, int gap) {
        return firstTop + firstHeight + gap;
    }

    static int rowHeight(int minimum, int secondTop, int secondHeight, int bottom) {
        return Math.max(minimum, secondTop + secondHeight + bottom);
    }
}
