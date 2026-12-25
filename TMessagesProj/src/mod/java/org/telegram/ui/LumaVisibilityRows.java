package org.telegram.ui;

import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModSettingsVisibility;

import java.util.ArrayList;
import java.util.LinkedHashMap;

/** The customization catalog follows actual Luma rows; it never crawls Telegram settings. */
final class LumaVisibilityRows {
    // Telegram converts translations to binary assets and may discard their Android resource names.
    // These explicit stable keys work in shrunk release builds; unknown/stock rows remain visible.
    // Never use numeric resource IDs, localized text, reflection or an Android value lookup as storage keys.
    private static String sectionName(int label) {
        if (label == R.string.ModPriorityPrivacy) return "ModPriorityPrivacy";
        if (label == R.string.ModChatTools) return "ModChatTools";
        if (label == R.string.Notifications) return "Notifications";
        if (label == R.string.CustomStudioSectionTitle) return "CustomStudioSectionTitle";
        if (label == R.string.ModSectionMainScreen) return "ModSectionMainScreen";
        if (label == R.string.CustomStudioCatChat) return "CustomStudioCatChat";
        if (label == R.string.ModMessageTools) return "ModMessageTools";
        if (label == R.string.ModSectionTools) return "ModSectionTools";
        if (label == R.string.ModPriorityReset) return "ModPriorityReset";
        return null;
    }

    private static String itemName(int label) {
        if (label == R.string.ModContactPhoneShareUnchecked) return "ModContactPhoneShareUnchecked";
        if (label == R.string.ControlCenterTitle) return "ControlCenterTitle";
        if (label == R.string.AccountGalleryMenuItem) return "AccountGalleryMenuItem";
        if (label == R.string.ModGiftAnimations) return "ModGiftAnimations";
        if (label == R.string.ModFirstMessage) return "ModFirstMessage";
        if (label == R.string.ModCopyPeerId) return "ModCopyPeerId";
        if (label == R.string.ModMessageSeconds) return "ModMessageSeconds";
        if (label == R.string.ModConfirmCalls) return "ModConfirmCalls";
        if (label == R.string.CustomStudioTitle) return "CustomStudioTitle";
        if (label == R.string.LumaWinterShortcut) return "LumaWinterShortcut";
        if (label == R.string.ModHideHomeStories) return "ModHideHomeStories";
        if (label == R.string.ModHideHomeCompose) return "ModHideHomeCompose";
        if (label == R.string.ModTapOnlyFolders) return "ModTapOnlyFolders";
        if (label == R.string.ModItemWallpapers) return "ModItemWallpapers";
        if (label == R.string.ModChannelWallpaper) return "ModChannelWallpaper";
        if (label == R.string.MainBgMenuItem) return "MainBgMenuItem";
        if (label == R.string.MainBgFolderCarousel) return "MainBgFolderCarousel";
        if (label == R.string.MainBgAutoHideBars) return "MainBgAutoHideBars";
        if (label == R.string.ModHideDock) return "ModHideDock";
        if (label == R.string.ChatStyleMenuItem) return "ChatStyleMenuItem";
        if (label == R.string.ModMessageDetails) return "ModMessageDetails";
        if (label == R.string.ModChatShortcuts) return "ModChatShortcuts";
        if (label == R.string.ModScrollKeyboard) return "ModScrollKeyboard";
        if (label == R.string.ModConfirmSticker) return "ModConfirmSticker";
        if (label == R.string.ModConfirmGif) return "ModConfirmGif";
        if (label == R.string.LumaAutoCleanLinks) return "LumaAutoCleanLinks";
        if (label == R.string.ModMusicTitle) return "ModMusicTitle";
        // Preserve the original visibility key across the Qwen migration.
        if (label == R.string.LumaCloudAssistantTitle) return "LumaLocalAssistantTitle";
        if (label == R.string.ModMusicTitleSwipe) return "ModMusicTitleSwipe";
        if (label == R.string.ChatSorterTitle) return "ChatSorterTitle";
        if (label == R.string.ModReviewBots) return "ModReviewBots";
        if (label == R.string.LumaCheckUpdates) return "LumaCheckUpdates";
        if (label == R.string.LumaCacheAnalyzerTitle) return "LumaCacheAnalyzerTitle";
        if (label == R.string.ModResetTitle) return "ModResetTitle";
        if (label == R.string.LumaMotionTitle) return "LumaMotionTitle";
        if (label == R.string.CustomStudioModeRow) return "CustomStudioModeRow";
        if (label == R.string.CustomStudioCatButtons) return "CustomStudioCatButtons";
        if (label == R.string.CustomStudioCatPanels) return "CustomStudioCatPanels";
        if (label == R.string.CustomStudioCatRows) return "CustomStudioCatRows";
        if (label == R.string.CustomStudioCatChat) return "CustomStudioCatChat";
        return null;
    }

    static final class Entry {
        final String key;
        final int label;
        Entry(String key, int label) {
            this.label = label;
            this.key = key;
        }
    }

    /** View-free model: a child fragment must not keep the previous view tree alive. */
    static final class Group {
        final Entry section;
        final ArrayList<Entry> items = new ArrayList<>();
        Group(Entry section) { this.section = section; }
        boolean containsOfficial;
    }

    private static final class Binding {
        final Group group;
        final ArrayList<View> controls = new ArrayList<>();
        final int initialTopMargin;
        TextView footnote;
        Binding(Group group, int initialTopMargin) {
            this.group = group;
            this.initialTopMargin = initialTopMargin;
        }
    }

    private final LinkedHashMap<LinearLayout, Binding> cards = new LinkedHashMap<>();
    private boolean dirty = true;

    // SharedPreferences listeners are weak; the view owns this subscription exactly while attached.
    static void observe(View root, Runnable changed) {
        if (root == null || changed == null) return;
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            private final SharedPreferences.OnSharedPreferenceChangeListener listener = (store, key) -> {
                if (ModSettingsVisibility.isVisibilityPreference(key)) changed.run();
            };
            @Override public void onViewAttachedToWindow(View v) {
                SharedPreferences prefs = MessagesController.getGlobalMainSettings();
                if (prefs != null) prefs.registerOnSharedPreferenceChangeListener(listener);
                changed.run();
            }
            @Override public void onViewDetachedFromWindow(View v) {
                SharedPreferences prefs = MessagesController.getGlobalMainSettings();
                if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(listener);
            }
        });
    }

    void clear() { cards.clear(); dirty = true; }

    void invalidateSelection() { dirty = true; }

    void section(LinearLayout card, int label) {
        if (card == null) return;
        String name = sectionName(label);
        if (name == null) return;
        int topMargin = card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                ? ((ViewGroup.MarginLayoutParams) card.getLayoutParams()).topMargin : 0;
        cards.put(card, new Binding(new Group(new Entry("section." + name, label)), topMargin));
        dirty = true;
    }

    void item(LinearLayout card, View row, int label) {
        if (card == null || row == null) return;
        Binding binding = cards.get(card);
        if (binding == null) return; // the always-available manager is not part of the catalog
        if (label == R.string.NotificationsAndSounds) {
            binding.group.containsOfficial = true;
            return;
        }
        String name = itemName(label);
        if (name == null) return;
        binding.controls.add(row);
        binding.group.items.add(new Entry("item." + name, label));
        dirty = true;
    }

    void footnote(LinearLayout card, TextView note) {
        Binding b = cards.get(card);
        if (b != null) b.footnote = note;
    }

    ArrayList<Group> catalog() {
        ArrayList<Group> result = new ArrayList<>();
        for (Binding binding : cards.values()) {
            if (!binding.group.items.isEmpty()) result.add(binding.group);
        }
        return result;
    }

    void apply() {
        // Theme interpolation can repaint this screen on every frame; only a preference
        // change or new view tree requires reading the visibility settings again.
        if (!dirty) return;
        dirty = false;
        for (Binding b : cards.values()) {
            boolean sectionVisible = !ModSettingsVisibility.isHidden(b.group.section.key);
            for (int i = 0; i < b.controls.size(); i++) {
                b.controls.get(i).setVisibility(sectionVisible
                        && !ModSettingsVisibility.isHidden(b.group.items.get(i).key)
                        ? View.VISIBLE : View.GONE);
            }
        }
    }

    // Run after contextual modes/shortcut visibility is reconciled. A hidden Luma
    // Notifications section never takes Telegram's own Notifications & Sounds row with it.
    void trimEmptyCards() {
        for (java.util.Map.Entry<LinearLayout, Binding> item : cards.entrySet()) {
            LinearLayout card = item.getKey();
            Binding b = item.getValue();
            boolean present = false;
            for (int i = 1; i < card.getChildCount(); i++) {
                if (card.getChildAt(i).getVisibility() == View.VISIBLE) {
                    present = true;
                    break;
                }
            }
            card.setVisibility(present ? View.VISIBLE : View.GONE);
            if (!present && b.footnote != null) b.footnote.setVisibility(View.GONE);
        }
        // Collapse top spacing when earlier cards in the same container are hidden.
        for (java.util.Map.Entry<LinearLayout, Binding> item : cards.entrySet()) {
            LinearLayout card = item.getKey();
            Binding b = item.getValue();
            if (card.getVisibility() != View.VISIBLE || !(card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
                continue;
            }
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
            int targetTop = hasVisibleSiblingBefore(card) ? b.initialTopMargin : 0;
            if (mlp.topMargin != targetTop) {
                mlp.topMargin = targetTop;
                card.setLayoutParams(mlp);
            }
        }
    }

    private static boolean hasVisibleSiblingBefore(View card) {
        if (!(card.getParent() instanceof ViewGroup)) return false;
        ViewGroup parent = (ViewGroup) card.getParent();
        int idx = parent.indexOfChild(card);
        for (int i = 0; i < idx; i++) {
            if (parent.getChildAt(i).getVisibility() == View.VISIBLE) {
                return true;
            }
        }
        return false;
    }
}
