package org.telegram.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.FrameLayout;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.lang.ref.WeakReference;

/** Shared, non-interactive wallpaper layer beneath settings content. */
final class SettingsBackdrop extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {
    private static WeakReference<Drawable> snapshotSource = new WeakReference<>(null);
    private static Bitmap nativeSnapshot;
    private static int snapshotWidth, snapshotHeight;

    private final BaseFragment fragment;
    private final boolean allowLive;
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF imageRect = new RectF();
    private final Runnable backdropReady = this::invalidate;
    private DialogsBackdrop backdrop;
    private RecyclerListView sections;
    private Drawable nativeWallpaper;
    private int source = MainScreenBackground.SOURCE_NONE;
    private boolean foreground;
    private boolean playing;

    SettingsBackdrop(BaseFragment fragment, Context context, boolean allowLive) {
        super(context);
        this.fragment = fragment;
        this.allowLive = allowLive;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
        setClickable(false);
    }

    static SettingsBackdrop add(BaseFragment fragment, FrameLayout host, boolean allowLive) {
        final SettingsBackdrop layer = new SettingsBackdrop(fragment, host.getContext(), allowLive);
        host.addView(layer, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return layer;
    }

    void bindSections(RecyclerListView list) {
        sections = list;
        refresh();
    }

    void setForegroundActive(boolean active) {
        foreground = active;
        refresh();
    }

    void refresh() {
        source = MainScreenBackground.getSource();
        nativeWallpaper = source == MainScreenBackground.SOURCE_NONE
                && !Theme.DEFAULT_BACKGROUND_SLUG.equals(Theme.getSelectedBackgroundSlug())
                ? Theme.getCachedWallpaperNonBlocking() : null;
        final boolean attached = isAttachedToWindow();
        playing = allowLive && foreground && attached && (MainScreenBackground.isProceduralLive(source)
                || (MainScreenBackground.isLiveVideo(source) && MainScreenBackground.hasLiveVideoFile()));
        if (playing && backdrop == null) {
            backdrop = new DialogsBackdrop(fragment, this, super::drawChild);
        }
        if (backdrop != null) {
            if (!playing) backdrop.setPlaying(false, false);
            backdrop.configure(playing ? source : MainScreenBackground.SOURCE_NONE, playing);
            if (playing) backdrop.setPlaying(true, false);
        }
        if (sections != null) {
            // Keep the white section cards; only remove the gray fill between them.
            final boolean hasWallpaper = nativeWallpaper != null
                    || source != MainScreenBackground.SOURCE_NONE
                    && !MainScreenBackground.isSystemLiveWallpaper(source);
            sections.setSectionsDrawBackground(!hasWallpaper);
        }
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.addObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.addObserver(this, NotificationCenter.didSetNewWallpapper);
        center.addObserver(this, NotificationCenter.didSetNewTheme);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        final NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.removeObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.removeObserver(this, NotificationCenter.didSetNewWallpapper);
        center.removeObserver(this, NotificationCenter.didSetNewTheme);
        if (backdrop != null) {
            backdrop.release();
            backdrop.configure(MainScreenBackground.SOURCE_NONE, false);
        }
        playing = false;
        super.onDetachedFromWindow();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        refresh();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        final int width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0) return;
        final int surface = fragment.getThemedColor(Theme.key_windowBackgroundGray);
        if (source == MainScreenBackground.SOURCE_NONE) {
            if (nativeWallpaper == null || !drawNativeWallpaper(canvas, width, height)) {
                canvas.drawColor(surface);
                return;
            }
            canvas.drawColor((surface & 0x00ffffff) | 0xb8000000);
        } else if (playing) {
            backdrop.draw(canvas, source, false);
        } else if (MainScreenBackground.isSystemLiveWallpaper(source)) {
            // The chat tab owns OS wallpaper flags; do not fight it during pager transitions.
            canvas.drawColor(surface);
            return;
        } else {
            // Keep photos and passive video stills independent of chat viewport dimensions.
            canvas.drawColor(surface);
            MainScreenBackground.drawSettingsBackground(canvas, width, height, backdropReady);
            final Theme.ResourcesProvider provider = fragment.getResourceProvider();
            MainScreenBackground.drawWallpaperFinish(canvas, getContext(), width, height, surface,
                    provider != null ? provider.isDark() : Theme.isCurrentThemeDark(),
                    MainScreenBackground.getTransparencyStep(), MainScreenBackground.getBlurStep(),
                    source, MainScreenBackground.getStyle(), 0f, 0f);
        }
        // Keep uncovered headings and account labels readable even on high-contrast photos.
        canvas.drawColor((surface & 0x00ffffff) | 0x38000000);
    }

    private boolean drawNativeWallpaper(Canvas canvas, int width, int height) {
        if (nativeWallpaper instanceof ColorDrawable) {
            canvas.drawColor(((ColorDrawable) nativeWallpaper).getColor());
            return true;
        }
        final Bitmap bitmap;
        if (nativeWallpaper instanceof BitmapDrawable) {
            bitmap = ((BitmapDrawable) nativeWallpaper).getBitmap();
        } else {
            bitmap = snapshot(nativeWallpaper, width, height);
        }
        if (bitmap == null || bitmap.isRecycled()
                || !canvas.isHardwareAccelerated() && android.os.Build.VERSION.SDK_INT >= 26
                && bitmap.getConfig() == Bitmap.Config.HARDWARE) return false;
        final float scale = Math.max(width / (float) bitmap.getWidth(), height / (float) bitmap.getHeight());
        final float scaledW = bitmap.getWidth() * scale, scaledH = bitmap.getHeight() * scale;
        final float left = (width - scaledW) * .5f, top = (height - scaledH) * .5f;
        imageRect.set(left, top, left + scaledW, top + scaledH);
        canvas.drawBitmap(bitmap, null, imageRect, imagePaint);
        return true;
    }

    /** At most one low-resolution snapshot, shared across settings screens on the UI thread. */
    private static Bitmap snapshot(Drawable wallpaper, int width, int height) {
        final float scale = Math.min(1f, 480f / Math.max(width, height));
        final int w = Math.max(1, Math.round(width * scale)), h = Math.max(1, Math.round(height * scale));
        if (wallpaper == snapshotSource.get() && w == snapshotWidth && h == snapshotHeight) return nativeSnapshot;
        final Rect oldBounds = wallpaper.copyBounds();
        final Bitmap image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            wallpaper.setBounds(0, 0, w, h);
            wallpaper.draw(new Canvas(image));
        } catch (IllegalArgumentException | IllegalStateException unsupportedDrawable) {
            // Certain GPU-backed drawables cannot render into a software bitmap.
            image.recycle();
            FileLog.e(unsupportedDrawable);
            snapshotSource = new WeakReference<>(wallpaper);
            snapshotWidth = w;
            snapshotHeight = h;
            nativeSnapshot = null;
            return null;
        } finally {
            wallpaper.setBounds(oldBounds);
        }
        snapshotSource = new WeakReference<>(wallpaper);
        snapshotWidth = w;
        snapshotHeight = h;
        nativeSnapshot = image;
        return image;
    }
}
