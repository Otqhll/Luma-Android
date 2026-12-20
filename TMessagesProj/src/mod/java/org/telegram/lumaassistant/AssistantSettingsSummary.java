package org.telegram.lumaassistant;

import static org.telegram.messenger.LocaleController.getString;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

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
        for (String key : receipt.requested().keySet()) {
            JsonPrimitive afterVal = receipt.requested().getAsJsonPrimitive(key);
            JsonPrimitive beforeVal = readSnapshotValue(receipt.before(), key);
            PersonalOption option = AssistantSettingsBridge.option(key);
            String label = getString(option == null ? label(key) : option.label());
            text.append("\n• ").append(label).append(": ");
            if (beforeVal != null) {
                text.append(displaySnapshotValue(key, beforeVal)).append(" → ");
            }
            text.append(display(key, afterVal));
        }
        if (receipt.requested().has("settingsTransparency")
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
        for (String key : receipt.requested().keySet()) {
            if (count == 2) {
                sb.append(" +").append(receipt.requested().size() - 2);
                break;
            }
            if (count > 0) sb.append(" · ");
            JsonPrimitive afterVal = receipt.requested().getAsJsonPrimitive(key);
            JsonPrimitive beforeVal = readSnapshotValue(receipt.before(), key);
            PersonalOption option = AssistantSettingsBridge.option(key);
            String label = getString(option == null ? label(key) : option.label());
            sb.append(label).append(' ');
            if (beforeVal != null) sb.append(displaySnapshotValue(key, beforeVal)).append('→');
            sb.append(display(key, afterVal));
            count++;
        }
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
        int n = value.getAsInt();
        return switch (key) {
            case "accent" -> String.format(Locale.ROOT, "#%06X", n & 0xFFFFFF);
            case "motionStyle" -> getString(new int[]{R.string.LumaMotionSmooth, R.string.LumaMotionQuick,
                    R.string.LumaMotionSpring}[n]);
            case "preset" -> CustomInterfaceStudioActivity.presetName(n);
            case "mode" -> getString(n == 0 ? R.string.CustomStudioModeBasicShort : R.string.CustomStudioModeCustomShort);
            case "wallpaper" -> getString(new int[]{R.string.ControlCenterOff, R.string.MainBgPresetMountains,
                    R.string.MainBgLiveSaturn, R.string.MainBgLiveMars, R.string.MainBgLiveBlackHole}[n]);
            case "rowDensity" -> getString(new int[]{R.string.CustomStudioDensityCompact,
                    R.string.CustomStudioDensityStandard, R.string.CustomStudioDensitySpacious}[n]);
            case "settingsTransparency", "uiSpeed", "cornerScale", "fabIconScale", "fabAlpha",
                    "dockOpacity", "dockIconScale", "rowOpacity", "folderOpacity", "folderTilt",
                    "bubbleInAlpha", "bubbleOutAlpha", "compOpacity", "wpSpeed", "wpTint", "wpIntensity" -> n + "%";
            case "fabBorder" -> (n / 10f) + " dp";
            default -> Integer.toString(n);
        };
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
            case "badgeStyle" -> R.string.CustomStudioUnreadBadgeStyle;
            case "badgeRadius" -> R.string.CustomStudioBadgeRadius;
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
