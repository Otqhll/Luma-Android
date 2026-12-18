package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Local presentation choices only: hiding an item never changes the underlying setting.
 * IDs are stable "item." / "section." plus an English resource entry name, not the current
 * translation or the build-dependent integer resource ID. Only the settings catalogue uses these.
 */
public final class ModSettingsVisibility {
    private static final String HIDDEN = "luma_settings_visibility_hidden_v1";

    private ModSettingsVisibility() {}

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }

    private static Set<String> hidden(SharedPreferences prefs) {
        try {
            Set<String> value = prefs.getStringSet(HIDDEN, Collections.emptySet());
            return value == null ? Collections.emptySet() : value;
        } catch (ClassCastException oldOrMalformedValue) {
            // A damaged cosmetic preference must never block access to the settings menu.
            return Collections.emptySet();
        }
    }

    /** Null denotes SharedPreferences.clear() on Android versions that notify about a full clear. */
    public static boolean isVisibilityPreference(String key) {
        return key == null || HIDDEN.equals(key);
    }

    public static boolean isHidden(String stableId) {
        return valid(stableId) && hidden(prefs()).contains(stableId);
    }

    /** Parent and child choices are independent; restoring a section keeps individually hidden rows hidden. */
    public static boolean isVisible(String sectionId, String itemId) {
        Set<String> hidden = hidden(prefs());
        return !hidden.contains(sectionId) && !hidden.contains(itemId);
    }

    /** Merge this single change into the latest selection, not the snapshot held by an old screen. */
    public static synchronized void setHidden(String stableId, boolean hide) {
        if (!valid(stableId)) return;
        SharedPreferences prefs = prefs();
        Set<String> current = hidden(prefs);
        if (current.contains(stableId) == hide) return;
        Set<String> updated = new HashSet<>(current); // Android owns the collection returned by getStringSet.
        if (hide) updated.add(stableId);
        else updated.remove(stableId);
        SharedPreferences.Editor editor = prefs.edit();
        if (updated.isEmpty()) editor.remove(HIDDEN);
        else editor.putStringSet(HIDDEN, updated);
        editor.apply();
    }

    /** Does not clear settings, account data or Telegram preferences. */
    public static synchronized void clearHidden() {
        prefs().edit().remove(HIDDEN).apply();
    }

    private static boolean valid(String id) {
        if (id == null || id.length() > 128) return false;
        int offset = id.startsWith("item.") ? 5 : id.startsWith("section.") ? 8 : -1;
        if (offset < 0 || offset == id.length()) return false;
        for (int i = offset; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_')) return false;
        }
        return true;
    }
}
