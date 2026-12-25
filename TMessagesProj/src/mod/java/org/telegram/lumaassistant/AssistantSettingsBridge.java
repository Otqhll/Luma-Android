package org.telegram.lumaassistant;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import org.telegram.lumastyle.StyleCatalog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.SettingsBackdrop;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** UI thread only. Snapshots never enter chat history or the Worker request. */
final class AssistantSettingsBridge {
    private static final Map<String, PersonalOption> OPTIONS = new LinkedHashMap<>();
    private static final int[] WALLPAPERS = { MainScreenBackground.SOURCE_NONE,
            MainScreenBackground.SOURCE_PRESET_MOUNTAINS, MainScreenBackground.SOURCE_LIVE_SUPER_SATURN,
            MainScreenBackground.SOURCE_LIVE_SUPER_MARS, MainScreenBackground.SOURCE_LIVE_BLACK_HOLE };

    static {
        for (PersonalOption option : PersonalOption.values()) {
            OPTIONS.put(option.name().toLowerCase(java.util.Locale.ROOT), option);
        }
    }

    private AssistantSettingsBridge() {}

    static PersonalOption option(String key) {
        return OPTIONS.get(key);
    }

    record Snapshot(int account, JsonObject profile, JsonObject local) {
        boolean current() {
            return equals(capture(account));
        }
    }

    record Receipt(Snapshot before, Snapshot after, JsonObject requested) {
        boolean changed() { return !before.equals(after); }

        boolean undo() {
            if (!after.current()) return false;
            if (!before.profile.equals(after.profile)
                    && !CustomUiConfig.importProfileJson(before.profile.toString())) return false;
            writeLocal(after, before.local);
            return true;
        }
    }

    static Snapshot capture(int account) {
        JsonObject local = new JsonObject();
        OPTIONS.forEach((key, option) -> {
            var saved = option.savedOverride();
            if (saved != null) local.addProperty(key, saved.value);
        });
        local.addProperty("settingsTransparency", SettingsBackdrop.getCardTransparency());
        local.addProperty("hideDock", ModTabs.isHidden(account));
        local.addProperty("wallpaper", MainScreenBackground.getSource());
        local.addProperty("homeBlur", MainScreenBackground.getBlurStep());
        local.addProperty("homeTransparency", MainScreenBackground.getTransparencyStep());
        local.addProperty("homeGlass", MainScreenBackground.getStyle());
        local.addProperty("wallpaperZoom", MainScreenBackground.isZoom());
        local.addProperty("folderCarousel", MainScreenBackground.isFolderCarouselEnabled());
        local.addProperty("autoHideBars", MainScreenBackground.isAutoHideBarsEnabled());
        local.addProperty("chatBlur", ChatGlassStyle.getBlurStep());
        local.addProperty("chatGlass", ChatGlassStyle.getStyle());
        local.addProperty("chatTransparency", ChatGlassStyle.getBubbleTransparencyStep());
        return new Snapshot(account, JsonParser.parseString(CustomUiConfig.exportProfileJson()).getAsJsonObject(), local);
    }

    static Receipt apply(Snapshot before, JsonObject changes) {
        if (before == null || changes == null || !before.current()) return null;
        JsonObject local = before.local.deepCopy();
        JsonObject patch = new JsonObject();
        boolean custom = false;
        boolean manual = false;
        int presetId = -1;
        for (String key : changes.keySet()) {
            JsonElement raw = changes.get(key);
            if (raw == null || !raw.isJsonPrimitive()) return null;
            JsonPrimitive value = raw.getAsJsonPrimitive();
            if (OPTIONS.containsKey(key)) {
                if (!value.isBoolean()) return null;
                if (local.has(key) || value.getAsBoolean()) local.add(key, value);
            } else if (key.equals("wallpaper")) {
                if (!value.isNumber()) return null;
                int index = value.getAsInt();
                if (index < 0 || index >= WALLPAPERS.length) return null;
                local.addProperty(key, WALLPAPERS[index]);
            } else if (local.has(key)) {
                local.add(key, value);
            } else if (before.profile.has(key)) {
                if ("preset".equals(key)) {
                    if (!value.isNumber()) return null;
                    presetId = value.getAsInt();
                    if (StyleCatalog.indexOf(presetId) < 0) return null;
                }
                patch.add(key, value);
                if (!key.startsWith("wp") && !"lumaMotion".equals(key) && !"motionStyle".equals(key)
                        && !"uiSpeed".equals(key) && !"mode".equals(key) && !"preset".equals(key)) {
                    custom = true;
                    if (!"systemAccent".equals(key) && !"accent".equals(key)) manual = true;
                }
            } else {
                return null;
            }
        }
        if (patch.size() > 0) {
            // Presets populate the complete visual profile. Apply individual overrides afterwards.
            if (patch.has("preset")) {
                patch.remove("preset");
                CustomUiConfig.applyPreset(presetId);
            }
            if (patch.size() > 0) {
                if (!patch.has("mode")) patch.addProperty("mode", custom
                        ? CustomUiConfig.MODE_CUSTOM : CustomUiConfig.getInterfaceMode());
                patch.addProperty("preset", manual ? CustomUiConfig.PRESET_MANUAL : CustomUiConfig.getActivePreset());
                if (!CustomUiConfig.importProfileJson(patch.toString())) {
                    CustomUiConfig.importProfileJson(before.profile.toString());
                    return null;
                }
            }
        }
        writeLocal(before, local);
        return new Receipt(before, capture(before.account), changes);
    }

    private static void writeLocal(Snapshot from, JsonObject to) {
        JsonObject old = from.local;
        if (to.has("settingsTransparency") && !Objects.equals(old.get("settingsTransparency"), to.get("settingsTransparency"))) {
            SettingsBackdrop.setCardTransparency(to.get("settingsTransparency").getAsInt());
        }
        if (to.has("hideDock") && !Objects.equals(old.get("hideDock"), to.get("hideDock"))) {
            ModTabs.setHidden(from.account, to.get("hideDock").getAsBoolean());
        }
        if (to.has("wallpaper") && to.has("homeBlur") && to.has("homeTransparency") && to.has("homeGlass")
                && to.has("wallpaperZoom") && to.has("folderCarousel") && to.has("autoHideBars")) {
            for (String key : new String[]{"wallpaper", "homeBlur", "homeTransparency", "homeGlass",
                    "wallpaperZoom", "folderCarousel", "autoHideBars"}) {
                if (Objects.equals(old.get(key), to.get(key))) continue;
                // Never replace, delete or commit an imported file or another editor's draft.
                MainScreenBackground.saveConfig(to.get("wallpaper").getAsInt(), to.get("homeBlur").getAsInt(),
                        to.get("homeTransparency").getAsInt(), to.get("homeGlass").getAsInt(),
                        to.get("wallpaperZoom").getAsBoolean(), to.get("folderCarousel").getAsBoolean(),
                        to.get("autoHideBars").getAsBoolean(), false);
                break;
            }
        }
        if (to.has("chatBlur") && !Objects.equals(old.get("chatBlur"), to.get("chatBlur"))) {
            ChatGlassStyle.setBlurStep(to.get("chatBlur").getAsInt());
        }
        if (to.has("chatGlass") && !Objects.equals(old.get("chatGlass"), to.get("chatGlass"))) {
            ChatGlassStyle.setStyle(to.get("chatGlass").getAsInt());
        }
        if (to.has("chatTransparency") && !Objects.equals(old.get("chatTransparency"), to.get("chatTransparency"))) {
            ChatGlassStyle.setBubbleTransparencyStep(to.get("chatTransparency").getAsInt());
        }
        OPTIONS.forEach((key, option) -> {
            if (Objects.equals(old.get(key), to.get(key))) return;
            if (to.has(key)) option.setEnabled(to.get(key).getAsBoolean());
            else {
                var saved = option.savedOverride();
                if (saved != null) saved.reset();
            }
        });
        if (!old.equals(to)) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        }
    }
}
