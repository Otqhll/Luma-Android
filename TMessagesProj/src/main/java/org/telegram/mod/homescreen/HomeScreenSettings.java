package org.telegram.mod.homescreen;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.Cells.DialogCell;

/** Device-wide preferences, kept separate from Telegram's chat and theme settings. */
public final class HomeScreenSettings {
    enum Wallpaper {
        NONE, AURORA, SUNSET, PHOTO;

        static Wallpaper parse(String value) {
            for (Wallpaper wallpaper : values()) {
                if (wallpaper.name().equals(value)) {
                    return wallpaper;
                }
            }
            return NONE;
        }
    }

    enum Option {
        DIVIDERS(false), HIGHLIGHT(false), THUMBNAILS(true);

        final boolean defaultValue;

        Option(boolean defaultValue) {
            this.defaultValue = defaultValue;
        }

        boolean enabled() {
            return Storage.preferences.getBoolean(name(), defaultValue);
        }

        void toggle() {
            Storage.preferences.edit().putBoolean(name(), !enabled()).apply();
        }
    }

    private static class Storage {
        static final SharedPreferences preferences = ApplicationLoader.applicationContext
                .getSharedPreferences("mod_home_screen", Context.MODE_PRIVATE);
    }

    private HomeScreenSettings() {}

    static Wallpaper wallpaper() {
        return Wallpaper.parse(Storage.preferences.getString("wallpaper", null));
    }

    static void setWallpaper(Wallpaper wallpaper) {
        Storage.preferences.edit().putString("wallpaper", wallpaper.name()).apply();
    }

    static final String[] OPACITY_LABELS = {"10%", "20%", "30%", "40%", "50%"};

    static int opacityStep() {
        return clampStep(Storage.preferences.getInt("opacityStep", 1));
    }

    private static int clampStep(int step) {
        return Math.max(0, Math.min(OPACITY_LABELS.length - 1, step));
    }

    static void setOpacityStep(int step) {
        Storage.preferences.edit().putInt("opacityStep", step).apply();
    }

    static int imageAlpha(int step) {
        // Keep enough of the theme background for both light and dark text.
        int percent = (clampStep(step) + 1) * 10;
        return Math.round(255 * percent / 100f);
    }

    public static void bindRow(DialogCell cell, boolean homeScreen, boolean hasNextDialog) {
        cell.setListStyle(
                homeScreen && hasNextDialog && Option.DIVIDERS.enabled(),
                homeScreen && Option.HIGHLIGHT.enabled(),
                !homeScreen || Option.THUMBNAILS.enabled());
    }
}
