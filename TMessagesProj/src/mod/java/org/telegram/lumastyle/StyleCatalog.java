package org.telegram.lumastyle;

/** Gallery and assistant choices are contiguous. Exported profiles keep their original IDs. */
public final class StyleCatalog {
    private StyleCatalog() {}

    public static final int MANUAL = 8;
    public static final int AURA = 9;
    public static final int PRISM_NOIR = 10;
    public static final int SILK_EDITORIAL = 11;
    public static final int CRYSTAL_HALO = 12;
    private static final int[] PRESETS = {0, 1, 2, 3, 4, 5, 6, 7, AURA, PRISM_NOIR, SILK_EDITORIAL, CRYSTAL_HALO};

    public static int idAt(int index) {
        return index >= 0 && index < PRESETS.length ? PRESETS[index] : -1;
    }

    public static int indexOf(int id) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == id) return i;
        }
        return -1;
    }
}
