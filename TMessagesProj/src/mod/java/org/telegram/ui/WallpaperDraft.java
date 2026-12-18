package org.telegram.ui;

import java.lang.ref.WeakReference;

/** Temporary editor state, kept separate from the last settings applied to the app. */
final class WallpaperDraft {
    // These private filenames are shared by all editor windows. Only a
    // displayed, unsaved media choice reserves them; sliders and pending
    // reads do not. Access is serialized with preview publication on the UI.
    static final MediaSlot MEDIA_FILES = new MediaSlot();

    static final class MediaSlot {
        private WeakReference<WallpaperDraft> owner = new WeakReference<>(null);

        boolean acquire(WallpaperDraft editor) {
            if (editor == null) return false;
            WallpaperDraft current = owner.get();
            if (current == editor) return true;
            if (current != null && current.newMedia) return false;
            owner = new WeakReference<>(editor);
            return true;
        }

        boolean release(WallpaperDraft editor) {
            if (editor == null || owner.get() != editor) return false;
            owner.clear();
            return true;
        }
    }

    static final class Saved {
        final int source, blur, transparency, style;
        final boolean zoom, folderCarousel, autoHideBars;

        Saved(int source, int blur, int transparency, int style, boolean zoom, boolean folderCarousel, boolean autoHideBars) {
            this.source = source;
            this.blur = blur;
            this.transparency = transparency;
            this.style = style;
            this.zoom = zoom;
            this.folderCarousel = folderCarousel;
            this.autoHideBars = autoHideBars;
        }
    }

    private Saved saved;
    private int importGeneration;
    int source, blur, transparency, style;
    boolean zoom, folderCarousel, autoHideBars;
    boolean newMedia;

    WallpaperDraft(Saved initial) {
        refresh(initial);
    }

    // Import callbacks can arrive after a different preset (even the current one)
    // was selected. A blur or transparency change must not cancel an import.
    int beginImport() {
        return ++importGeneration;
    }

    boolean isCurrentImport(int request) {
        return request == importGeneration;
    }

    boolean selectSource(int next, boolean imported) {
        importGeneration++;
        if (!imported && !newMedia && next == source) return false;
        source = next;
        newMedia = imported;
        return true;
    }

    // A settings notification may concern an unrelated field. Only follow external
    // changes for fields the user hasn't edited since the last notification.
    void refresh(Saved latest) {
        if (saved == null || (!newMedia && source == saved.source)) source = latest.source;
        if (saved == null || blur == saved.blur) blur = latest.blur;
        if (saved == null || transparency == saved.transparency) transparency = latest.transparency;
        if (saved == null || style == saved.style) style = latest.style;
        if (saved == null || zoom == saved.zoom) zoom = latest.zoom;
        if (saved == null || folderCarousel == saved.folderCarousel) folderCarousel = latest.folderCarousel;
        if (saved == null || autoHideBars == saved.autoHideBars) autoHideBars = latest.autoHideBars;
        saved = latest;
    }

    boolean hasChanges() {
        return newMedia || source != saved.source || blur != saved.blur || transparency != saved.transparency
                || style != saved.style || zoom != saved.zoom || folderCarousel != saved.folderCarousel
                || autoHideBars != saved.autoHideBars;
    }
}
