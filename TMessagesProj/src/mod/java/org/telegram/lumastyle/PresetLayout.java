package org.telegram.lumastyle;

import static org.telegram.messenger.forkgram.CustomUiConfig.*;

/** Shared by the preset picker and the built-in presets. Aura has its own palette and layout. */
public record PresetLayout(int cornerScalePct, int chatRowStyle, int chatRowRadiusDp, int chatRowOpacityPct,
                           int chatAvatarShape, int dockStyle, int dockCornerRadiusDp, int dockIndicatorStyle) {
    public static PresetLayout forPreset(int id) {
        return switch (id) {
            case PRESET_LIQUID_GLASS -> new PresetLayout(100, ROW_STYLE_FLOATING_GLASS, 18, 58,
                    AVATAR_SQUIRCLE, DOCK_STYLE_CRYSTAL_FLOATING, 28, TAB_IND_ACCENT_GLOW);
            case PRESET_NEO_CARDS -> new PresetLayout(100, ROW_STYLE_SOFT_CARDS, 18, 62,
                    AVATAR_ROUNDED_SQUARE, DOCK_STYLE_GLASS_PILL, 20, TAB_IND_SOFT_PILL);
            case PRESET_HYPER_MINIMAL -> new PresetLayout(95, ROW_STYLE_AIRY_MINIMAL, 14, 40,
                    AVATAR_CIRCLE, DOCK_STYLE_MINIMAL_COMPACT, 26, TAB_IND_UNDERLINE);
            case PRESET_CONTOUR_GLASS -> new PresetLayout(92, ROW_STYLE_OUTLINED_CARDS, 17, 48,
                    AVATAR_SOFT_SQUARE, DOCK_STYLE_CONTOUR_GLASS, 18, TAB_IND_OUTLINED_RING);
            case PRESET_SOFT_CAPSULE -> new PresetLayout(120, ROW_STYLE_FLOATING_GLASS, 22, 60,
                    AVATAR_CIRCLE, DOCK_STYLE_CRYSTAL_FLOATING, 32, TAB_IND_GLOW_DOT);
            case PRESET_APPLE_FROST -> new PresetLayout(108, ROW_STYLE_FLOATING_GLASS, 20, 54,
                    AVATAR_CIRCLE, DOCK_STYLE_CRYSTAL_FLOATING, 30, TAB_IND_SOFT_PILL);
            case PRESET_AMOLED_STEALTH -> new PresetLayout(88, ROW_STYLE_OUTLINED_CARDS, 14, 46,
                    AVATAR_SOFT_SQUARE, DOCK_STYLE_EDGE_TO_EDGE, 12, TAB_IND_UNDERLINE);
            case PRESET_DAYLIGHT_SILK -> new PresetLayout(114, ROW_STYLE_SOFT_CARDS, 20, 64,
                    AVATAR_SQUIRCLE, DOCK_STYLE_GLASS_PILL, 28, TAB_IND_SOFT_PILL);
            case PRESET_PRISM_NOIR -> new PresetLayout(94, ROW_STYLE_OUTLINED_CARDS, 16, 72,
                    AVATAR_SQUIRCLE, DOCK_STYLE_GLASS_PILL, 28, TAB_IND_ACCENT_GLOW);
            case PRESET_SILK_EDITORIAL -> new PresetLayout(102, ROW_STYLE_OUTLINED_CARDS, 18, 34,
                    AVATAR_CIRCLE, DOCK_STYLE_MINIMAL_COMPACT, 24, TAB_IND_SOFT_PILL);
            case PRESET_CRYSTAL_HALO -> new PresetLayout(112, ROW_STYLE_SOFT_CARDS, 22, 44,
                    AVATAR_CIRCLE, DOCK_STYLE_CRYSTAL_FLOATING, 32, TAB_IND_GLOW_DOT);
            default -> throw new IllegalArgumentException("Unknown layout");
        };
    }
}
