package org.telegram.ui.Components;

/** Pure layout calculations for the opt-in large-type Contacts row. */
final class ContactsRowTypography {
    private ContactsRowTypography() {}

    static int largerDp(float pixels, float density, int originalDp) {
        if ((Float.isNaN(density) || Float.isInfinite(density)) || density <= 0f || (Float.isNaN(pixels) || Float.isInfinite(pixels))) return originalDp;
        return Math.max(originalDp, Math.min(34, Math.round(pixels / density)));
    }

    static int nextLineTop(int firstTop, int firstHeight, int gap) {
        return firstTop + Math.max(0, firstHeight) + Math.max(0, gap);
    }

    static int rowHeight(int minimum, int secondTop, int secondHeight, int bottom) {
        return Math.max(minimum, secondTop + Math.max(0, secondHeight) + Math.max(0, bottom));
    }
}
