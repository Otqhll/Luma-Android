package org.telegram.ui.Components;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.LumaQuickMode;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.SettingsBackdrop;

/** Applies and cleanly reverts 1-tap Work / Night / Screen Recording modes without altering ModPreferenceKeys. */
final class QuickModeController {
    private static final String PREFS = "luma_quick_modes";
    private static final String KEY_MODE = "active_mode";
    private static final String KEY_BASELINE = "baseline_snapshot";

    private QuickModeController() {}

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String readString(SharedPreferences p, String key, String fallback) {
        try {
            return p.getString(key, fallback);
        } catch (ClassCastException ignored) {
            return fallback;
        }
    }

    private static LumaQuickMode.Mode activeMode(SharedPreferences p) {
        return p == null
                ? LumaQuickMode.Mode.NONE
                : LumaQuickMode.Mode.fromId(readString(p, KEY_MODE, LumaQuickMode.Mode.NONE.id));
    }

    static LumaQuickMode.Mode activeMode() {
        return activeMode(prefs());
    }

    private static LumaQuickMode.Snapshot captureCurrent() {
        return new LumaQuickMode.Snapshot(
                ModPrivacy.hideSensitiveData(),
                PersonalOption.HIDE_HOME_STORIES.enabled(),
                PersonalOption.GIFT_ANIMATIONS.enabled(),
                CustomUiConfig.getChatRowDensity(),
                MainScreenBackground.getTransparencyStep(),
                MainScreenBackground.getBlurStep(),
                SettingsBackdrop.getCardTransparency(),
                LumaWinterLights.isEnabled()
        );
    }

    private static void applySnapshot(LumaQuickMode.Snapshot s) {
        if (!ModPrivacy.isLocked()) ModPrivacy.setEnabled(s.privacyEnabled());
        PersonalOption.HIDE_HOME_STORIES.setEnabled(s.hideHomeStories());
        PersonalOption.GIFT_ANIMATIONS.setEnabled(s.giftAnimations());
        CustomUiConfig.setChatRowDensity(s.rowDensity());
        MainScreenBackground.setTransparencyStep(s.transparencyStep());
        MainScreenBackground.setBlurStep(s.blurStep());
        SettingsBackdrop.setCardTransparency(s.cardTransparency());
        LumaWinterLights.setEnabled(s.winterLights());
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
    }

    /** Toggles the requested mode. Returns the newly active mode (NONE means baseline restored). */
    static LumaQuickMode.Mode toggle(LumaQuickMode.Mode requested) {
        SharedPreferences p = prefs();
        if (p == null) return LumaQuickMode.Mode.NONE;
        LumaQuickMode.Mode current = activeMode(p);
        if (requested == null) return current;
        if (requested == current || requested == LumaQuickMode.Mode.NONE) {
            LumaQuickMode.Snapshot saved = LumaQuickMode.Snapshot.parse(readString(p, KEY_BASELINE, null));
            if (saved != null) applySnapshot(saved);
            p.edit().remove(KEY_MODE).remove(KEY_BASELINE).apply();
            return LumaQuickMode.Mode.NONE;
        }
        LumaQuickMode.Snapshot baseline = current == LumaQuickMode.Mode.NONE
                ? captureCurrent()
                : LumaQuickMode.Snapshot.parse(readString(p, KEY_BASELINE, null));
        if (baseline == null) baseline = captureCurrent();
        p.edit()
                .putString(KEY_MODE, requested.id)
                .putString(KEY_BASELINE, baseline.serialize())
                .apply();
        applySnapshot(LumaQuickMode.targetFor(requested, baseline));
        return requested;
    }
}
