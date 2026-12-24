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
        return (!valid(sectionId) || !hidden.contains(sectionId))
                && (!valid(itemId) || !hidden.contains(itemId));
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

    /**
     * Restore the explicitly listed catalogue section and its rows only if that part of the layout
     * still looks like the confirmation. IDs not in the caller's known section are never touched.
     * An independently hidden row in another section is preserved, including newly added IDs.
     */
    public static synchronized boolean showGroupIfUnchanged(Set<String> scope, Set<String> expectedHidden) {
        return restoreKnown(scope, expectedHidden, true);
    }

    /** Capture one immutable layout selection, even if an old screen is open in another window. */
    public static synchronized Set<String> hiddenWithin(Set<String> scope) {
        return ModVisibilityRestore.snapshot(hidden(prefs()), scope);
    }

    /** Whole catalogue (all currently known sections). IDs from a newer client are not in scope. */
    public static synchronized boolean showKnownIfUnchanged(Set<String> scope, Set<String> expectedHidden) {
        return restoreKnown(scope, expectedHidden, false);
    }

    private static boolean restoreKnown(Set<String> scope, Set<String> expectedHidden, boolean singleSection) {
        SharedPreferences prefs = prefs();
        Set<String> updated = ModVisibilityRestore.remaining(hidden(prefs), scope, expectedHidden, singleSection);
        if (updated == null) return false;
        SharedPreferences.Editor editor = prefs.edit();
        if (updated.isEmpty()) editor.remove(HIDDEN);
        else editor.putStringSet(HIDDEN, updated);
        editor.apply();
        return true;
    }

    /** Does not clear settings, account data or Telegram preferences. */
    public static synchronized void clearHidden() {
        prefs().edit().remove(HIDDEN).apply();
    }

    private static boolean valid(String id) {
        return ModVisibilityRestore.valid(id);
    }
}
