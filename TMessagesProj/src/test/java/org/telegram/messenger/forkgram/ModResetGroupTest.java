package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;
import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;
import static org.telegram.messenger.forkgram.ModResetGroup.*;

public class ModResetGroupTest {
    @Test
    public void everyVisualPreferenceBelongsToOneGroup() throws IllegalAccessException {
        Set<String> seen = new HashSet<>();
        for (ModResetGroup group : values()) {
            Set<String> keys = new HashSet<>();
            remove(EnumSet.of(group), key -> {
                assertTrue(key, seen.add(key));
                keys.add(key);
            });
            assertTrue(group.hasSettings(keys::contains));
            assertFalse(group.hasSettings(key -> false));
        }
        for (java.lang.reflect.Field field : ModPreferenceKeys.class.getDeclaredFields()) {
            assertTrue(field.getName(), seen.contains(field.get(null)));
        }
    }

    @Test
    public void chatToolsResetDoesNotAffectChatStyleOrPrivacy() {
        Set<String> settings = new HashSet<>(Arrays.asList(P_FIRST_MESSAGE, P_COPY_PEER_ID, P_MESSAGE_SECONDS,
                P_CONFIRM_CALLS, P_BUBBLE_RADIUS, "hideSensitiveData"));
        remove(EnumSet.of(CHAT_TOOLS), settings::remove);
        assertEquals(Set.of(P_BUBBLE_RADIUS, "hideSensitiveData"), settings);
    }

    @Test
    public void messageSettingsResetSeparatelyFromChatAndCallSettings() {
        Set<String> settings = new HashSet<>(Arrays.asList(P_MESSAGE_DETAILS, P_QUICK_ACCESS, P_HIDE_KEYBOARD_SCROLL,
                P_CONFIRM_STICKER, P_CONFIRM_GIF, P_CONFIRM_CALLS,
                P_FIRST_MESSAGE, P_GIFT_ANIMATIONS, P_PROFILE_CARDS));
        remove(EnumSet.of(MESSAGES), settings::remove);
        assertEquals(Set.of(P_CONFIRM_CALLS, P_FIRST_MESSAGE, P_GIFT_ANIMATIONS, P_PROFILE_CARDS), settings);
    }

    @Test
    public void profileResetOnlyRestoresLayout() {
        Set<String> settings = new HashSet<>(Arrays.asList(P_PROFILE_CARDS, "hideSensitivePhone",
                "fg_accountsOrder", "fg_hiddenAccountHash_0", P_GIFT_ANIMATIONS));
        remove(EnumSet.of(PROFILES), settings::remove);
        assertFalse(settings.contains(P_PROFILE_CARDS));
        assertEquals(4, settings.size());
    }

    @Test
    public void multiSelectionLeavesOtherSectionsIntact() {
        Set<String> settings = new HashSet<>(Arrays.asList(PREF_SOURCE, PREF_BLUR, P_WP_GYRO_TILT,
                P_AVATAR_SHAPE, P_FAB_SIZE, PREF_CHAT_BLUR));
        remove(EnumSet.noneOf(ModResetGroup.class), settings::remove);
        assertEquals(6, settings.size());
        remove(EnumSet.of(WALLPAPER, ROWS), settings::remove);
        assertEquals(new HashSet<>(Arrays.asList(P_WP_GYRO_TILT, P_FAB_SIZE, PREF_CHAT_BLUR)), settings);
    }

    @Test
    public void wallpaperResetIncludesSettingsOpacityEvenWhenItIsTheOnlySavedOption() {
        Set<String> settings = new HashSet<>(Set.of(PREF_SETTINGS_CARD_TRANSPARENCY));
        assertTrue(WALLPAPER.hasSettings(settings::contains));
        remove(EnumSet.of(WALLPAPER), settings::remove);
        assertTrue(settings.isEmpty());
    }

    @Test
    public void fullResetPreservesAccountsPrivacySavedProfilesAndUnknownKeys() {
        Set<String> protectedKeys = new HashSet<>(Arrays.asList("selectedAccount", "user", "hideSensitiveData",
                "hideSensitivePhone", "fg_accountsOrder", "fg_forkSettingsLockHash", "fork_ui_user_slot_0",
                "fork_ui_slot_name_0", "fork_ui_future_setting"));
        remove(EnumSet.allOf(ModResetGroup.class), key -> assertFalse(key, protectedKeys.contains(key)));
    }

    @Test
    public void nullSelectionAndNullCallbacksAreSafeNoOps() {
        Set<String> removed = new HashSet<>();
        remove(null, removed::add);
        assertTrue(removed.isEmpty());
        remove(EnumSet.allOf(ModResetGroup.class), null);
        for (ModResetGroup group : values()) {
            assertFalse(group.hasSettings(null));
        }
    }
}
