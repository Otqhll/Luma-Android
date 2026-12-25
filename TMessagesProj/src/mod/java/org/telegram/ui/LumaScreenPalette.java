package org.telegram.ui;

import android.graphics.Color;
import android.view.View;

import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

import androidx.core.graphics.ColorUtils;

import java.util.WeakHashMap;

/**
 * Roles shared with MainScreenStyleActivity: Telegram's gray page, white card, primary and
 * secondary ink, native selection feedback and the user's effective Studio accent. Resolve
 * per host, never globally: side-by-side previews can have different resource providers.
 * Artwork, wallpaper and user-defined colors themselves are not recolored.
 */
public record LumaScreenPalette(int page, int surface, int text, int secondary, int accent,
                         int surfaceText, int surfaceSecondary, int surfaceAccent,
                         int accentFill, int onAccent, int selector, int rawAccent) {
    public static LumaScreenPalette from(Theme.ResourcesProvider provider) {
        return resolve(Theme.getColor(Theme.key_windowBackgroundGray, provider),
                Theme.getColor(Theme.key_windowBackgroundWhite, provider),
                Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider),
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, provider),
                CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, provider)),
                Theme.getColor(Theme.key_listSelector, provider));
    }

    static LumaScreenPalette resolve(int page, int surface, int text, int secondary, int accent, int selector) {
        int rawSurface = surface;
        int rawPage = page;
        int surfaceAlpha = Color.alpha(rawSurface);
        int pageAlpha = Color.alpha(rawPage);
        if (surfaceAlpha == 255) {
            surface = rawSurface;
        } else if (surfaceAlpha > 0 && pageAlpha == 255) {
            surface = ColorUtils.compositeColors(rawSurface, rawPage);
        } else {
            surface = ColorUtils.setAlphaComponent(rawSurface, 255);
        }
        if (pageAlpha == 255) {
            page = rawPage;
        } else if (pageAlpha > 0) {
            page = ColorUtils.compositeColors(rawPage, surface);
        } else {
            page = surface;
        }
        int safeAccent = ColorUtils.setAlphaComponent(accent, 255);
        int safeSelector = Color.alpha(selector) == 0
                ? (ColorUtils.calculateLuminance(surface) < 0.45 ? 0x1AFFFFFF : 0x14000000)
                : selector;
        // Keep the fill distinct from adjacent panels even with a white-on-white custom accent.
        int fill = CustomUiDrawHelper.ensureContrast(safeAccent, surface, 3.0);
        return new LumaScreenPalette(page, surface, CustomUiDrawHelper.readableText(text, page),
                CustomUiDrawHelper.readableText(secondary, page), CustomUiDrawHelper.readableText(safeAccent, page),
                CustomUiDrawHelper.readableText(text, surface), CustomUiDrawHelper.readableText(secondary, surface),
                CustomUiDrawHelper.readableText(safeAccent, surface), fill, CustomUiDrawHelper.contrastText(fill),
                safeSelector, safeAccent);
    }

    /** One painter per view, no tags (some music views store track identity there) and no
     * strong references to discarded/recycled views. Painters must not capture the target.
     * Theme switches only repaint; never reconstruct, refocus or resubmit the user's screen. */
    static final class Bindings {
        interface Painter<V extends View> { void apply(V view, LumaScreenPalette p); }
        private final WeakHashMap<View, Painter<View>> painters = new WeakHashMap<>();
        private LumaScreenPalette palette;
        Bindings(LumaScreenPalette palette) { this.palette = palette; }

        LumaScreenPalette colors() { return palette; }

        @SuppressWarnings("unchecked")
        <V extends View> V bind(V view, Painter<V> painter) {
            painters.put(view, (Painter<View>) painter);
            painter.apply(view, palette);
            return view;
        }

        void update(View view) {
            Painter<View> painter = painters.get(view);
            if (painter != null) painter.apply(view, palette);
        }

        void use(LumaScreenPalette next) {
            if (next.equals(palette)) return;
            palette = next;
            for (var entry : painters.entrySet()) {
                View view = entry.getKey();
                if (view != null) entry.getValue().apply(view, next);
            }
        }
    }
}
