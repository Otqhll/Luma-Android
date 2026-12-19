package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.messenger.forkgram.MainScreenBackground;

/** Hosts a live scene, requesting frames only while it is visible and playing. */
public class LiveProceduralBackdropView extends View {

    private final LiveWallpaperRenderer renderer;
    private final Runnable sceneReady = this::invalidate;
    private int source = MainScreenBackground.SOURCE_LIVE_SUPER_SATURN;
    private int blurStep = 0;
    private int style = MainScreenBackground.STYLE_NORMAL;
    private boolean zoom = false;
    private boolean animating = true;
    private long draftVersion;
    private boolean useDraftApkArt = false;

    public LiveProceduralBackdropView(@NonNull Context context, @NonNull LiveWallpaperRenderer renderer) {
        super(context);
        this.renderer = renderer;
    }

    public void setConfig(int source, int blurStep, int style, boolean zoom, boolean useDraftApkArt) {
        this.source = source;
        this.style = style;
        this.blurStep = MainScreenBackground.clampStep(blurStep);
        this.zoom = zoom;
        this.useDraftApkArt = useDraftApkArt;
        if (source == MainScreenBackground.SOURCE_LIVE_APK_ART && useDraftApkArt) {
            draftVersion = MainScreenBackground.getDraftApkArtFile().lastModified();
        }
        invalidate();
    }

    public void setAnimating(boolean active) {
        if (animating == active) return;
        this.animating = active;
        if (active) {
            renderer.resetClock();
            invalidate();
        } else {
            renderer.pauseMotion();
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (renderer != null && changedView == this && visibility != VISIBLE) renderer.releaseScene();
    }

    @Override
    protected void onDetachedFromWindow() {
        renderer.releaseScene();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (source == MainScreenBackground.SOURCE_LIVE_APK_ART) {
            renderer.prepareArtwork(useDraftApkArt, useDraftApkArt ? draftVersion : MainScreenBackground.getVersion(), sceneReady);
        }
        boolean active = animating && isShown() && getWindowVisibility() == VISIBLE
                && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        renderer.drawProceduralBaseOnly(canvas, w, h, source, blurStep, style, zoom, 0, active, sceneReady);
        if (active) {
            renderer.drawInteractiveSwipeOverlay(canvas, w, h);
            if (renderer.hasActiveEffects()) postInvalidateOnAnimation();
            else postInvalidateDelayed(25);
        }
    }
}
