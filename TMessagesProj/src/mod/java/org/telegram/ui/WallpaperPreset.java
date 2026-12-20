package org.telegram.ui;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MainScreenBackground;

/** Built-in wallpapers, in display order. Resolve names in the current app language. */
final class WallpaperPreset {
    static final WallpaperPreset[] LIVE = {
            new WallpaperPreset(MainScreenBackground.SOURCE_LIVE_BLACK_HOLE, R.string.MainBgLiveBlackHole),
            new WallpaperPreset(MainScreenBackground.SOURCE_LIVE_SUPER_MARS, R.string.MainBgLiveMars),
            new WallpaperPreset(MainScreenBackground.SOURCE_LIVE_SUPER_SATURN, R.string.MainBgLiveSaturn)
    };
    static final WallpaperPreset MOUNTAINS =
            new WallpaperPreset(MainScreenBackground.SOURCE_PRESET_MOUNTAINS, R.string.MainBgPresetMountains);

    static final WallpaperPreset[] LIVE_WINTER = {
            new WallpaperPreset(MainScreenBackground.SOURCE_LIVE_WINTER_LANTERN, R.string.LumaWallpaperWinterLantern),
            new WallpaperPreset(MainScreenBackground.SOURCE_LIVE_WINTER_GLOBE, R.string.LumaWallpaperWinterGlobe)
    };

    static final WallpaperPreset[] WINTER = {
            new WallpaperPreset(MainScreenBackground.SOURCE_PRESET_WINTER_AURORA, R.string.LumaWallpaperWinterAurora),
            new WallpaperPreset(MainScreenBackground.SOURCE_PRESET_WINTER_CABIN, R.string.LumaWallpaperWinterCabin)
    };

    final int source;
    private final int title;

    private WallpaperPreset(int source, int title) {
        this.source = source;
        this.title = title;
    }

    String name() {
        return LocaleController.getString(title);
    }

    static String nameForSource(int source) {
        for (WallpaperPreset preset : LIVE) if (preset.source == source) return preset.name();
        for (WallpaperPreset preset : LIVE_WINTER) if (preset.source == source) return preset.name();
        if (source == MOUNTAINS.source) return MOUNTAINS.name();
        for (WallpaperPreset preset : WINTER) if (preset.source == source) return preset.name();
        if (source == MainScreenBackground.SOURCE_SYSTEM_LIVE) return LocaleController.getString(R.string.MainBgSystemLiveTitle);
        if (source == MainScreenBackground.SOURCE_LIVE_VIDEO) return LocaleController.getString(R.string.MainBgVideoShort);
        return LocaleController.getString(source == MainScreenBackground.SOURCE_NONE ? R.string.MainBgDefault : R.string.MainBgConfigured);
    }
}
