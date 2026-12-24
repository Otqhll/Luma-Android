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
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static LumaQuickMode.Mode activeMode() {
        return LumaQuickMode.Mode.fromId(prefs().getString(KEY_MODE, LumaQuickMode.Mode.NONE.id));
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
        LumaQuickMode.Mode current = activeMode();
        if (requested == null) return current;
        if (requested == current || requested == LumaQuickMode.Mode.NONE) {
            LumaQuickMode.Snapshot saved = LumaQuickMode.Snapshot.parse(p.getString(KEY_BASELINE, null));
            if (saved != null) applySnapshot(saved);
            p.edit().remove(KEY_MODE).remove(KEY_BASELINE).apply();
            return LumaQuickMode.Mode.NONE;
        }
        LumaQuickMode.Snapshot baseline = current == LumaQuickMode.Mode.NONE
                ? captureCurrent()
                : LumaQuickMode.Snapshot.parse(p.getString(KEY_BASELINE, null));
        if (baseline == null) baseline = captureCurrent();
        p.edit()
                .putString(KEY_MODE, requested.id)
                .putString(KEY_BASELINE, baseline.serialize())
                .apply();
        applySnapshot(LumaQuickMode.targetFor(requested, baseline));
        return requested;
    }
}
