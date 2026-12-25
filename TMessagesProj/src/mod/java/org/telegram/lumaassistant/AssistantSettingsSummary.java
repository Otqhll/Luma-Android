package org.telegram.lumaassistant;

import static org.telegram.messenger.LocaleController.getString;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import org.telegram.lumastyle.StyleChoices;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.CustomInterfaceStudioActivity;

import java.util.Locale;

/** The result is built locally from validated changes. Model output never becomes a success message. */
final class AssistantSettingsSummary {
    private AssistantSettingsSummary() {}

    static String describe(AssistantSettingsBridge.Receipt receipt) {
        StringBuilder text = new StringBuilder(getString(R.string.LumaDiffTitle));
        int shown = 0;
        for (String key : receipt.requested().keySet()) {
            JsonPrimitive afterVal = receipt.requested().getAsJsonPrimitive(key);
            JsonPrimitive beforeVal = readSnapshotValue(receipt.before(), key);
            String afterStr = display(key, afterVal);
            String beforeStr = beforeVal != null ? displaySnapshotValue(key, beforeVal) : null;
            if (beforeStr != null && beforeStr.equals(afterStr)) continue;
            PersonalOption option = AssistantSettingsBridge.option(key);
            String label = getString(option == null ? label(key) : option.label());
            text.append("\n• ").append(label).append(": ");
            if (beforeStr != null) text.append(beforeStr).append(" → ");
            text.append(afterStr);
            shown++;
        }
        if (shown == 0) {
            text.append("\n• ").append(getString(R.string.LumaCloudAssistantSettingOn));
        }
        if (receipt.requested().has("settingsTransparency")
                && receipt.requested().get("settingsTransparency").isJsonPrimitive()
                && receipt.requested().get("settingsTransparency").getAsJsonPrimitive().isNumber()
                && receipt.requested().get("settingsTransparency").getAsInt() > 0
                && (!MainScreenBackground.isActive() || MainScreenBackground.isSystemLiveWallpaper())) {
            text.append("\n\n").append(getString(R.string.LumaCloudAssistantWallpaperNeeded));
        }
        return text.toString();
    }

    /** Short one-line diff summary for the Undo bar above the composer. */
    static String compactDiff(AssistantSettingsBridge.Receipt receipt) {
        if (receipt == null || receipt.requested().size() == 0) return null;
        StringBuilder sb = new StringBuilder();
        int count = 0;
        int totalChanged = 0;
        for (String key : receipt.requested().keySet()) {
            JsonPrimitive afterVal = receipt.requested().getAsJsonPrimitive(key);
            JsonPrimitive beforeVal = readSnapshotValue(receipt.before(), key);
            String afterStr = display(key, afterVal);
            String beforeStr = beforeVal != null ? displaySnapshotValue(key, beforeVal) : null;
            if (beforeStr != null && beforeStr.equals(afterStr)) continue;
            totalChanged++;
            if (count < 2) {
                if (count > 0) sb.append(" · ");
                PersonalOption option = AssistantSettingsBridge.option(key);
                String label = getString(option == null ? label(key) : option.label());
                sb.append(label).append(": ");
                if (beforeStr != null) sb.append(beforeStr).append(" → ");
                sb.append(afterStr);
                count++;
            }
        }
        if (totalChanged == 0) return null;
        if (totalChanged > 2) sb.append(" (+").append(totalChanged - 2).append(')');
        return sb.toString();
    }

    private static JsonPrimitive readSnapshotValue(AssistantSettingsBridge.Snapshot snapshot, String key) {
        if (snapshot == null) return null;
        JsonObject local = snapshot.local();
        if (local != null && local.has(key)) {
            JsonElement el = local.get(key);
            return el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
        }
        JsonObject profile = snapshot.profile();
        if (profile != null && profile.has(key)) {
            JsonElement el = profile.get(key);
            return el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
        }
        return null;
    }

    private static String displaySnapshotValue(String key, JsonPrimitive value) {
        if ("wallpaper".equals(key) && value.isNumber()) {
            int source = value.getAsInt();
            int mapped = switch (source) {
                case MainScreenBackground.SOURCE_PRESET_MOUNTAINS -> 1;
                case MainScreenBackground.SOURCE_LIVE_SUPER_SATURN -> 2;
                case MainScreenBackground.SOURCE_LIVE_SUPER_MARS -> 3;
                case MainScreenBackground.SOURCE_LIVE_BLACK_HOLE -> 4;
                default -> 0;
            };
            return display(key, new JsonPrimitive(mapped));
        }
        return display(key, value);
    }

    private static String display(String key, JsonPrimitive value) {
        if (value.isBoolean()) return getString(value.getAsBoolean()
                ? R.string.LumaCloudAssistantSettingOn : R.string.LumaCloudAssistantSettingOff);
        if (!value.isNumber()) return value.getAsString();
        int n = value.getAsInt();
        return switch (key) {
            case "accent", "badgeColor" -> n == 0 ? getString("accent".equals(key)
                    ? R.string.CustomStudioThemeAccent : R.string.CustomStudioFollowAccent)
                    : String.format(Locale.ROOT, "#%06X", n & 0xFFFFFF);
            case "preset" -> CustomInterfaceStudioActivity.presetName(n);
            case "mode" -> getString(n == 0 ? R.string.CustomStudioModeBasicShort : R.string.CustomStudioModeCustomShort);
            case "wallpaper" -> choiceString(n, R.string.ControlCenterOff, R.string.MainBgPresetMountains,
                    R.string.MainBgLiveSaturn, R.string.MainBgLiveMars, R.string.MainBgLiveBlackHole);
            case "settingsTransparency", "uiSpeed", "cornerScale", "fabIconScale", "fabAlpha",
                    "dockOpacity", "dockIconScale", "rowOpacity", "folderOpacity", "folderTilt",
                    "bubbleInAlpha", "bubbleOutAlpha", "compOpacity", "wpSpeed", "wpTint", "wpIntensity" -> n + "%";
            case "fabBorder" -> (n / 10f) + " dp";
            case "motionStyle" -> StyleChoices.MOTION.label(n);
            case "bounce" -> StyleChoices.BOUNCE.label(n);
            case "haptic" -> StyleChoices.HAPTICS.label(n);
            case "wpTouchFx" -> StyleChoices.TOUCH_EFFECT.label(n);
            case "fabShape" -> StyleChoices.BUTTON_SHAPE.label(n);
            case "fabStyle", "sendStyle" -> StyleChoices.BUTTON_STYLE.label(n);
            case "secFab" -> StyleChoices.SECOND_BUTTON.label(n);
            case "hdrBtnStyle", "compSideBtn" -> StyleChoices.ICON_BUTTON.label(n);
            case "sendShape" -> StyleChoices.SEND_SHAPE.label(n);
            case "swStyle" -> StyleChoices.SWITCH.label(n);
            case "inlineBtn", "profStyle", "svcStyle", "pinBarStyle" -> StyleChoices.ACTION.label(n);
            case "alertStyle" -> StyleChoices.DIALOG_BUTTON.label(n);
            case "setIconStyle" -> StyleChoices.SETTINGS_ICON.label(n);
            case "hdrStyle" -> StyleChoices.HEADER.label(n);
            case "searchStyle" -> StyleChoices.SEARCH.label(n);
            case "dockStyle" -> StyleChoices.DOCK.label(n);
            case "dockInd" -> StyleChoices.INDICATOR.label(n);
            case "dockLabels" -> StyleChoices.TAB_LABEL.label(n);
            case "rowStyle" -> StyleChoices.ROW.label(n);
            case "rowDivider" -> StyleChoices.DIVIDER.label(n);
            case "rowDensity" -> StyleChoices.DENSITY.label(n);
            case "avatarShape" -> StyleChoices.AVATAR.label(n);
            case "badgeStyle" -> StyleChoices.BADGE.label(n);
            case "onlineDot" -> StyleChoices.ONLINE.label(n);
            case "compStyle" -> StyleChoices.COMPOSER.label(n);
            case "reactStyle" -> StyleChoices.REACTION.label(n);
            case "waveStyle" -> StyleChoices.WAVEFORM.label(n);
            case "repBarStyle" -> StyleChoices.REPLY.label(n);
            case "rowGapV" -> (2 * n) + " dp";
            case "ringWidth" -> n + " dp";
            case "bulStyle" -> choiceString(n, R.string.CustomStudioHeaderNative, R.string.CustomStudioInlineGlass,
                    R.string.CustomStudioBtnOutlined, R.string.CustomStudioIconSoftTint);
            case "homeGlass", "chatGlass" -> choiceString(n, R.string.MainBgStyleNormal, R.string.MainBgStyleNarrowStripes,
                    R.string.MainBgStyleWideStripes, R.string.MainBgStyleLight, R.string.MainBgStyleGrid, R.string.MainBgStyleLiquid);
            default -> Integer.toString(n);
        };
    }

    private static String choiceString(int index, int... resources) {
        return index >= 0 && index < resources.length ? getString(resources[index]) : Integer.toString(index);
    }

    private static int label(String key) {
        return switch (key) {
            case "settingsTransparency" -> R.string.LumaSettingsTransparencyLabel;
            case "lumaMotion" -> R.string.LumaMotionTitle;
            case "motionStyle" -> R.string.LumaMotionStyle;
            case "systemAccent" -> R.string.LumaSystemAccent;
            case "tonalCards" -> R.string.LumaTonalCards;
            case "mode" -> R.string.CustomStudioModeRow;
            case "hideDock" -> R.string.ModHideDock;
            case "wallpaperZoom" -> R.string.MainBgZoomWallpaper;
            case "chatTransparency" -> R.string.ChatStyleBubbleTransparency;
            case "chatGlass" -> R.string.ChatStyleMenuItem;
            case "chatBlur" -> R.string.MainBgBlur;
            case "preset" -> R.string.CustomStudioPresetsHeader;
            case "accent" -> R.string.CustomStudioAccentHeader;
            case "cornerScale" -> R.string.CustomStudioCornerScale;
            case "bounce" -> R.string.CustomStudioPressBounce;
            case "sheen" -> R.string.CustomStudioGlassSheen;
            case "haptic" -> R.string.CustomStudioHaptics;
            case "fabShape" -> R.string.CustomStudioShapeLabel;
            case "fabStyle" -> R.string.CustomStudioFabHeader;
            case "fabRadius" -> R.string.CustomStudioRadiusLabel;
            case "fabSize" -> R.string.CustomStudioSizeLabel;
            case "fabIconScale" -> R.string.CustomStudioIconScaleLabel;
            case "fabAlpha" -> R.string.CustomStudioOpacityLabel;
            case "fabBorder" -> R.string.CustomStudioBorderWidthLabel;
            case "secFab" -> R.string.CustomStudioSecFabLabel;
            case "hdrStyle" -> R.string.CustomStudioHeaderPanelTitle;
            case "hdrBtnStyle" -> R.string.CustomStudioHeaderButtonsHeader;
            case "hdrBtnRadius" -> R.string.CustomStudioRadiusLabel;
            case "hdrCenter" -> R.string.CustomStudioHeaderCenterTitle;
            case "hdrHairline" -> R.string.CustomStudioHeaderHairline;
            case "dockStyle" -> R.string.CustomStudioDockPanelTitle;
            case "dockRadius" -> R.string.CustomStudioRadiusLabel;
            case "dockOpacity" -> R.string.CustomStudioOpacityLabel;
            case "dockBottom" -> R.string.CustomStudioDockMargin;
            case "dockHeight" -> R.string.CustomStudioDockHeight;
            case "dockBorder" -> R.string.CustomStudioDockBorder;
            case "dockInd" -> R.string.CustomStudioDockIndicator;
            case "dockLabels" -> R.string.CustomStudioDockLabels;
            case "dockIconScale" -> R.string.CustomStudioIconScaleLabel;
            case "dockBounce" -> R.string.CustomStudioDockTabBounce;
            case "rowStyle" -> R.string.CustomStudioRowsHeader;
            case "rowRadius" -> R.string.CustomStudioRadiusLabel;
            case "rowMarginH" -> R.string.CustomStudioRowMarginH;
            case "rowGapV" -> R.string.CustomStudioRowGapV;
            case "rowOpacity" -> R.string.CustomStudioOpacityLabel;
            case "rowDivider" -> R.string.CustomStudioRowDividers;
            case "avatarShape" -> R.string.AvatarShape;
            case "avatarRing" -> R.string.CustomStudioAvatarRing;
            case "ringUnreadOnly" -> R.string.CustomStudioRingUnreadOnly;
            case "ringWidth" -> R.string.CustomStudioRingWidth;
            case "badgeStyle" -> R.string.CustomStudioUnreadBadgeStyle;
            case "badgeRadius" -> R.string.CustomStudioBadgeRadius;
            case "badgeColor" -> R.string.CustomStudioBadgeColor;
            case "badgeCompact" -> R.string.ModCompactUnreadBadges;
            case "pinnedAccent" -> R.string.CustomStudioPinnedHighlight;
            case "folderRadius" -> R.string.CustomStudioRadiusLabel;
            case "folderTilt" -> R.string.CustomStudioFolderTilt;
            case "folderOpacity" -> R.string.CustomStudioOpacityLabel;
            case "bubbleRad" -> R.string.CustomStudioBubbleRadius;
            case "bubbleInAlpha" -> R.string.CustomStudioBubbleInAlpha;
            case "bubbleOutAlpha" -> R.string.CustomStudioBubbleOutAlpha;
            case "bubbleRim" -> R.string.CustomStudioBubbleRim;
            case "bubbleRimStr" -> R.string.CustomStudioBubbleRimStrength;
            case "compStyle" -> R.string.CustomStudioComposerHeader;
            case "compRadius" -> R.string.CustomStudioRadiusLabel;
            case "compOpacity" -> R.string.CustomStudioOpacityLabel;
            case "sendShape" -> R.string.CustomStudioSendBtnShape;
            case "sendStyle" -> R.string.CustomStudioSendBtnStyle;
            case "compSideBtn" -> R.string.CustomStudioComposerSideBtns;
            case "wpSwipe" -> R.string.CustomStudioWpSwipeEnable;
            case "wpIntensity" -> R.string.CustomStudioWpSwipePower;
            case "wpRipples" -> R.string.CustomStudioWpTouchFxLabel;
            case "wpSpring" -> R.string.CustomStudioWpSpringInertia;
            case "wpSysFwd" -> R.string.CustomStudioWpSystemForward;
            case "wpChatPar" -> R.string.CustomStudioWpChatParallax;
            case "wpGyro" -> R.string.CustomStudioWpGyroTilt;
            case "wpSyncChats" -> R.string.CustomStudioWpSyncChats;
            case "rowDensity" -> R.string.CustomStudioRowDensity;
            case "rowShadow" -> R.string.CustomStudioRowShadow;
            case "swStyle" -> R.string.CustomStudioSwitchStyleLabel;
            case "inlineBtn" -> R.string.CustomStudioInlineBtnLabel;
            case "profStyle" -> R.string.CustomStudioProfileBtnStyle;
            case "profRad" -> R.string.CustomStudioProfileBtnRadius;
            case "reactStyle" -> R.string.CustomStudioReactionPillStyle;
            case "svcStyle" -> R.string.CustomStudioServicePillStyle;
            case "alertStyle" -> R.string.CustomStudioAlertBtnStyle;
            case "popupRim" -> R.string.CustomStudioPopupGlassRim;
            case "sheetHandle" -> R.string.CustomStudioSheetDragHandle;
            case "uiSpeed" -> R.string.CustomStudioAnimSpeed;
            case "wpSpeed" -> R.string.CustomStudioWpAnimSpeed;
            case "wpTint" -> R.string.CustomStudioWpThemeTint;
            case "wpTouchFx" -> R.string.CustomStudioWpTouchFxLabel;
            case "searchStyle" -> R.string.CustomStudioSearchBarStyle;
            case "waveStyle" -> R.string.CustomStudioWaveformStyle;
            case "pinBarStyle" -> R.string.CustomStudioPinnedBarStyle;
            case "bulStyle" -> R.string.CustomStudioBulletinStyle;
            case "repBarStyle" -> R.string.CustomStudioReplyBarStyle;
            case "bubGlow" -> R.string.CustomStudioBubbleShadowGlow;
            case "wpInvert" -> R.string.CustomStudioWpParallaxInvert;
            case "setIconStyle" -> R.string.CustomStudioSettingsIcons;
            case "onlineDot" -> R.string.CustomStudioOnlineDotStyle;
            case "prismRim" -> R.string.CustomStudioPrismRim;
            case "wallpaper" -> R.string.CustomStudioQuickLivePick;
            case "homeBlur" -> R.string.MainBgBlur;
            case "homeTransparency" -> R.string.MainBgTransparency;
            case "homeGlass" -> R.string.MainBgStyleHeader;
            case "folderCarousel" -> R.string.MainBgFolderCarousel;
            case "autoHideBars" -> R.string.MainBgAutoHideBars;
            default -> R.string.CustomStudioTitle;
        };
    }
}
