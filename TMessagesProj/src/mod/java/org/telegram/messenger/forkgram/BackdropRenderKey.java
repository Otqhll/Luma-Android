package org.telegram.messenger.forkgram;

/** Immutable render inputs, also used as an identity token for a single background job. */
final class BackdropRenderKey {
    private final int source;
    private final long version;
    private final int blur;
    private final int style;
    private final boolean zoom;
    private final int width;
    private final int height;

    BackdropRenderKey(int source, long version, int blur, int style, boolean zoom, int width, int height) {
        this.source = source;
        this.version = version;
        this.blur = blur;
        this.style = style;
        this.zoom = zoom;
        this.width = width;
        this.height = height;
    }

    static boolean matches(BackdropRenderKey key, int source, long version, int blur, int style,
                           boolean zoom, int width, int height) {
        return sameAppearance(key, source, version, blur, style, zoom)
                && key.width == width && key.height == height;
    }

    static boolean sameAppearance(BackdropRenderKey key, int source, long version, int blur, int style, boolean zoom) {
        return key != null && key.source == source && key.version == version && key.blur == blur
                && key.style == style && key.zoom == zoom;
    }
}
