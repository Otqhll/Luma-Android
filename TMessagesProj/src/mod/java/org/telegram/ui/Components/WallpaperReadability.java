package org.telegram.ui.Components;

/** Pure-Java readability heuristic for wallpaper transparency and blur settings. */
public final class WallpaperReadability {
    private WallpaperReadability() {}

    /** Returns true when high transparency plus low blur can reduce text contrast on busy wallpapers. */
    public static boolean isLowContrast(int source, int transparencyStep, int blurStep) {
        if (source == 0) return false; // SOURCE_NONE has no wallpaper behind text.
        return transparencyStep >= 4 && blurStep <= 1;
    }

    /** Returns 0 (good), 1 (moderate warning), or 2 (strong warning). */
    public static int warningLevel(int source, int transparencyStep, int blurStep) {
        if (source == 0) return 0;
        if (transparencyStep >= 5 && blurStep == 0) return 2;
        if (transparencyStep >= 4 && blurStep <= 1) return 1;
        return 0;
    }
}
