/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;


import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AdjustPanLayoutHelper;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatBackgroundDrawable;

import java.util.ArrayList;

public class SizeNotifierFrameLayout extends FrameLayout implements Theme.Colorable {

    private Rect rect = new Rect();
    private Drawable backgroundDrawable;
    private boolean backgroundMotion;
    private Drawable oldBackgroundDrawable;
    private boolean oldBackgroundMotion;
    private boolean chatGlassStyleEnabled;
    private int appliedChatBlurStep = -1;
    private float chatParallaxX = 0f;
    private float chatParallaxY = 0f;
    private float chatParallaxTargetX = 0f;
    private float chatParallaxTargetY = 0f;
    private LiveWallpaperRenderer chatLiveRenderer;
    private float chatTouchDownX, chatTouchDownY, chatTouchLastX, chatTouchLastY;
    private boolean chatTouchTracking, chatTouchMovedFar;
    private float swipeVx, swipeVy;
    private long swipeTime;
    private int syncedSource;

    protected boolean isWallpaperChannel() {
        return false;
    }

    private int selectedWallpaper() {
        if (!chatGlassStyleEnabled) return MainScreenBackground.SOURCE_NONE;
        boolean sync = isWallpaperChannel() ? PersonalOption.CHANNEL_WALLPAPER.enabled()
                : CustomUiConfig.isWallpaperSyncToChats();
        return sync ? MainScreenBackground.getSource() : MainScreenBackground.SOURCE_NONE;
    }

    public boolean usesSystemWallpaper() {
        return MainScreenBackground.isSystemLiveWallpaper(selectedWallpaper());
    }

    private float nativeWallpaperParallaxGain() {
        if (!chatGlassStyleEnabled || syncedSource != MainScreenBackground.SOURCE_NONE
                || !CustomUiConfig.isWallpaperChatParallaxEnabled()
                || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            return 0f;
        }
        return Math.max(0f, Math.min(1.8f, CustomUiConfig.getWallpaperSwipeScale()));
    }

    public void addChatWallpaperParallax(float dxPx, float dyPx) {
        if (!chatGlassStyleEnabled || !CustomUiConfig.isWallpaperChatParallaxEnabled()
                || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            return;
        }
        if (syncedSource != MainScreenBackground.SOURCE_NONE) {
            if (chatLiveRenderer != null) {
                float h = Math.max(AndroidUtilities.dp(360), getHeight());
                chatLiveRenderer.addScrollParallaxY(dyPx / (h * 1.45f));
                if (backgroundView != null) backgroundView.invalidate();
            }
            return;
        }
        float gain = nativeWallpaperParallaxGain();
        if (gain <= 0f) return;
        float direction = CustomUiConfig.isWallpaperParallaxInvert() ? -1f : 1f;
        float maxX = AndroidUtilities.dp(20) * gain;
        float maxY = AndroidUtilities.dp(24) * gain;
        chatParallaxTargetX = Math.max(-maxX, Math.min(maxX, chatParallaxTargetX - dxPx * direction * 0.08f * gain));
        chatParallaxTargetY = Math.max(-maxY, Math.min(maxY, chatParallaxTargetY - dyPx * direction * 0.06f * gain));
        if (backgroundView != null) backgroundView.invalidate();
    }

    private void cancelChatWallpaperGesture() {
        if (!chatTouchTracking) return;
        chatTouchTracking = false;
        swipeVx = swipeVy = 0f;
        if (chatLiveRenderer != null) chatLiveRenderer.onTouchRelease(0f, 0f);
        relaxChatWallpaperParallax();
        invalidate();
    }

    public void onChatTouchEvent(MotionEvent ev) {
        if (ev == null || ev.getPointerCount() > 1 || ev.getActionMasked() == MotionEvent.ACTION_CANCEL
                || !chatGlassStyleEnabled
                || (!CustomUiConfig.isWallpaperSwipeEnabled() && !CustomUiConfig.isWallpaperTouchRipplesEnabled())
                || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            cancelChatWallpaperGesture();
            return;
        }
        boolean syncLive = syncedSource != MainScreenBackground.SOURCE_NONE;
        boolean ripples = CustomUiConfig.isWallpaperTouchRipplesEnabled();
        if (!syncLive && !ripples && !CustomUiConfig.isWallpaperChatParallaxEnabled()) {
            cancelChatWallpaperGesture();
            return;
        }
        if ((syncLive || ripples) && chatLiveRenderer == null) {
            chatLiveRenderer = new LiveWallpaperRenderer();
        }
        int action = ev.getActionMasked();
        float w = Math.max(AndroidUtilities.dp(240), getWidth());
        float h = Math.max(AndroidUtilities.dp(360), getHeight());
        if (action == MotionEvent.ACTION_DOWN) {
            chatTouchDownX = chatTouchLastX = ev.getX();
            chatTouchDownY = chatTouchLastY = ev.getY();
            swipeTime = ev.getEventTime();
            swipeVx = swipeVy = 0;
            chatTouchTracking = true;
            chatTouchMovedFar = false;
        } else if (action == MotionEvent.ACTION_MOVE && chatTouchTracking) {
            float dx = ev.getX() - chatTouchLastX;
            float dy = ev.getY() - chatTouchLastY;
            if (Math.hypot(ev.getX() - chatTouchDownX, ev.getY() - chatTouchDownY) > AndroidUtilities.dp(12)) {
                chatTouchMovedFar = true;
            }
            if (Math.abs(dx) > AndroidUtilities.dp(1.5f) || Math.abs(dy) > AndroidUtilities.dp(1.5f)) {
                chatTouchLastX = ev.getX();
                chatTouchLastY = ev.getY();
                if ((syncLive || ripples) && chatLiveRenderer != null) {
                    float nx = -dx / (w * .60f), ny = -dy / (h * .80f);
                    long delta = ev.getEventTime() - swipeTime;
                    swipeVx = WallpaperMotion.release(swipeVx, nx, delta);
                    swipeVy = WallpaperMotion.release(swipeVy, ny, delta);
                    swipeTime = ev.getEventTime();
                    chatLiveRenderer.onTouchSwipe(ev.getX() / w, ev.getY() / h, nx, ny);
                }
                if (CustomUiConfig.isWallpaperSwipeEnabled() && CustomUiConfig.isWallpaperChatParallaxEnabled()) {
                    addChatWallpaperParallax(dx * 0.75f, dy * 0.55f);
                }
                invalidate();
                if (backgroundView != null) {
                    backgroundView.invalidate();
                }
            }
        } else if (action == MotionEvent.ACTION_UP) {
            if (chatTouchTracking) {
                chatTouchTracking = false;
                if ((syncLive || ripples) && chatLiveRenderer != null) {
                    if (!chatTouchMovedFar) {
                        chatLiveRenderer.onTap(ev.getX() / w, ev.getY() / h);
                    }
                    boolean fling = ev.getEventTime() - swipeTime < 100;
                    chatLiveRenderer.onTouchRelease(fling ? swipeVx : 0, fling ? swipeVy : 0);
                    if (backgroundView != null) backgroundView.invalidate();
                    invalidate();
                }
                relaxChatWallpaperParallax();
            }
        }
    }

    public void relaxChatWallpaperParallax() {
        chatParallaxTargetX *= 0.25f;
        chatParallaxTargetY *= 0.25f;
        if (backgroundView != null) {
            backgroundView.invalidate();
        }
    }

    public void setChatGlassStyleEnabled(boolean enabled) {
        this.chatGlassStyleEnabled = enabled;
        updateChatGlassStyle();
    }

    private void updateBackgroundBlur(int step) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backgroundView != null && appliedChatBlurStep != step) {
            appliedChatBlurStep = step;
            if (step > 0) {
                float r = AndroidUtilities.dp(step * 7.2f);
                backgroundView.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.MIRROR));
            } else {
                backgroundView.setRenderEffect(null);
            }
        }
    }

    private boolean hasChatPhotoGlass() {
        return MainScreenBackground.isPhoto(syncedSource) && ChatGlassStyle.getStyle() != MainScreenBackground.STYLE_NORMAL;
    }

    private boolean usesHomeChannelWallpaper() {
        return isWallpaperChannel() && syncedSource != MainScreenBackground.SOURCE_NONE;
    }

    private int wallpaperStyle(boolean home) {
        return home ? MainScreenBackground.getStyle() : ChatGlassStyle.getStyle();
    }

    private int wallpaperBlur(boolean home) {
        return home ? MainScreenBackground.getBlurStep() : ChatGlassStyle.getBlurStep();
    }

    private int syncedVideoBlur() {
        return usesHomeChannelWallpaper() || ChatGlassStyle.getStyle() == MainScreenBackground.STYLE_NORMAL
                ? MainScreenBackground.getBlurStep() : 0;
    }

    private int legacyBackgroundBlur() {
        // Home photos, video, scenes and the system window already apply their chosen blur.
        return chatGlassStyleEnabled && !usesHomeChannelWallpaper()
                && !MainScreenBackground.isProceduralLive(syncedSource) && !hasChatPhotoGlass()
                ? ChatGlassStyle.getBlurStep() : 0;
    }

    public void updateChatGlassStyle() {
        syncedSource = selectedWallpaper();
        if (backgroundView instanceof BackgroundView view) view.syncVideo();
        updateBackgroundBlur(legacyBackgroundBlur());
        if (backgroundView != null) {
            checkLayerType();
            checkMotion();
            backgroundView.invalidate();
        }
        invalidate();
    }

    protected int keyboardHeight;
    private int bottomClip;
    protected SizeNotifierFrameLayoutDelegate delegate;
    protected final ArrayList<SizeNotifierFrameLayoutDelegate> delegates = new ArrayList<>();
    private boolean occupyStatusBar = true;
    private WallpaperParallaxEffect parallaxEffect;
    private float translationX;
    private float translationY;
    private float bgAngle;
    private float parallaxScale = 1.0f;
    private int backgroundTranslationY;
    private boolean paused = true;
    private INavigationLayout parentLayout;
    public AdjustPanLayoutHelper adjustPanLayoutHelper;
    private int emojiHeight;
    private float emojiOffset;
    private boolean animationInProgress;
    private boolean skipBackgroundDrawing;
    SnowflakesEffect snowflakesEffect;
    public View backgroundView;
    private GiftContainer giftContainer;
    private GiftView giftView;
    boolean attached;


    private float themeAnimationValue = 1f;

    public void invalidateBackground() {
        if (backgroundView != null) {
            backgroundView.invalidate();
        }
    }

    public int getBottomPadding() {
        return 0;
    }


    public interface SizeNotifierFrameLayoutDelegate {
        void onSizeChanged(int keyboardHeight, boolean isWidthGreater);
    }

    public SizeNotifierFrameLayout(Context context) {
        this(context, null);
    }

    public SizeNotifierFrameLayout(Context context, INavigationLayout layout) {
        super(context);
        setWillNotDraw(false);
        parentLayout = layout;
        adjustPanLayoutHelper = createAdjustPanLayoutHelper();
    }

    private class BackgroundView extends FrameLayout {
        private final Runnable sceneReady = this::invalidate;
        private LiveVideoBackdropView video;

        public BackgroundView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        private void syncVideo() {
            if (!paused && !skipBackgroundDrawing && MainScreenBackground.isLiveVideo(syncedSource)) {
                if (video == null) {
                    video = new LiveVideoBackdropView(getContext());
                    addView(video, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
                }
                video.setVideoConfig(MainScreenBackground.getLiveVideoFile(), MainScreenBackground.isZoom(), syncedVideoBlur());
                video.setPlaybackActive(getVisibility() == VISIBLE);
            } else if (video != null) {
                video.releasePlayer();
                removeView(video);
                video = null;
            }
        }

        @Override
        public void setVisibility(int visibility) {
            super.setVisibility(visibility);
            if (video != null) video.setPlaybackActive(!paused && visibility == VISIBLE);
            if (giftContainer != null) {
                giftContainer.updateVisibility();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int source = skipBackgroundDrawing ? MainScreenBackground.SOURCE_NONE : syncedSource;
            if (MainScreenBackground.isProceduralLive(source)) {
                // The live renderer blurs a small layer. Never blur the whole view a second time.
                updateBackgroundBlur(0);
                if (giftContainer != null) {
                    giftContainer.hide();
                }
                if (chatLiveRenderer == null) {
                    chatLiveRenderer = new LiveWallpaperRenderer();
                }
                int bw = getMeasuredWidth();
                int bh = getMeasuredHeight();
                if (bw > 0 && bh > 0) {
                    if (source == MainScreenBackground.SOURCE_LIVE_APK_ART) {
                        chatLiveRenderer.prepareArtwork(false, MainScreenBackground.getVersion(), sceneReady);
                    }
                    boolean home = usesHomeChannelWallpaper();
                    int blurStep = wallpaperBlur(home);
                    chatLiveRenderer.drawProceduralBaseOnly(
                            canvas, bw, bh, source, blurStep, wallpaperStyle(home), MainScreenBackground.isZoom(),
                            home ? 0f : AndroidUtilities.dpf2(blurStep * 7.2f), sceneReady
                    );
                    if (!paused && isShown() && getWindowVisibility() == VISIBLE
                            && LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
                        if (chatLiveRenderer.hasActiveEffects()) postInvalidateOnAnimation();
                        else postInvalidateDelayed(25);
                    }
                    return;
                }
            } else if (chatLiveRenderer != null && !skipBackgroundDrawing) {
                chatLiveRenderer.releaseScene();
            }
            if (source != MainScreenBackground.SOURCE_NONE && !MainScreenBackground.isProceduralLive(source)) {
                if (giftContainer != null) giftContainer.hide();
                if (MainScreenBackground.isSystemLiveWallpaper(source)) return;
                if (chatLiveRenderer == null) chatLiveRenderer = new LiveWallpaperRenderer();
                boolean moving = chatLiveRenderer.stepPhysics();
                if (usesHomeChannelWallpaper()) {
                    MainScreenBackground.drawInheritedChatWallpaper(canvas, getWidth(), getHeight(), source,
                            chatLiveRenderer.cameraX(), chatLiveRenderer.cameraY(), sceneReady);
                } else {
                    MainScreenBackground.drawChatPhoto(canvas, getWidth(), getHeight(), source,
                            chatLiveRenderer.cameraX(), chatLiveRenderer.cameraY(), sceneReady);
                }
                if (video != null) {
                    video.setPlaybackActive(!paused && getVisibility() == VISIBLE);
                    video.setAlpha(video.canDrawVideo() ? 1f : 0f);
                    video.setSwipeState(chatLiveRenderer.cameraX(), chatLiveRenderer.cameraY(),
                            chatLiveRenderer.getVelocityX(), chatLiveRenderer.getVelocityY());
                }
                if (!paused && isShown() && getWindowVisibility() == VISIBLE) {
                    if (moving) postInvalidateOnAnimation();
                    else if (chatLiveRenderer.isDrifting()) postInvalidateDelayed(42);
                }
                return;
            }
            if (backgroundDrawable == null || skipBackgroundDrawing) {
                if (giftContainer != null) {
                    giftContainer.hide();
                }
                return;
            }
            Drawable newDrawable = getNewDrawable();
            boolean newMotion = getNewDrawableMotion();
            if (newDrawable != backgroundDrawable && newDrawable != null) {
                if (Theme.isAnimatingColor()) {
                    oldBackgroundDrawable = backgroundDrawable;
                    oldBackgroundMotion = backgroundMotion;
                }
                if (backgroundDrawable instanceof MotionBackgroundDrawable) {
                    // the gift view draws the gift of the new wallpaper; the old one fades out without its gift
                    ((MotionBackgroundDrawable) backgroundDrawable).setGiftView(null);
                }
                if (newDrawable instanceof MotionBackgroundDrawable) {
                    MotionBackgroundDrawable motionBackgroundDrawable = (MotionBackgroundDrawable) newDrawable;
                    motionBackgroundDrawable.setParentView(backgroundView);
                    motionBackgroundDrawable.setOnStaticChangedListener(staticChangedListener);
                    motionBackgroundDrawable.setGiftView(giftView);
                }
                if (backgroundDrawable instanceof MotionBackgroundDrawable && oldBackgroundDrawable != backgroundDrawable) {
                    ((MotionBackgroundDrawable) backgroundDrawable).setOnStaticChangedListener(null);
                }
                backgroundDrawable = newDrawable;
                if (attached && backgroundDrawable instanceof ChatBackgroundDrawable) {
                    ((ChatBackgroundDrawable) backgroundDrawable).onAttachedToWindow(this);
                }
                if (attached && backgroundDrawable instanceof MotionBackgroundDrawable) {
                    ((MotionBackgroundDrawable) backgroundDrawable).onAttachedToWindow();
                }
                backgroundMotion = newMotion;
                themeAnimationValue = 0f;
                onUpdateBackgroundDrawable(backgroundDrawable);
                checkMotion();
            } else if (backgroundMotion != newMotion) {
                backgroundMotion = newMotion;
                checkMotion();
            }
            themeAnimationValue = Utilities.clamp(themeAnimationValue + AndroidUtilities.screenRefreshTime / 200, 1f, 0);
            for (int a = 0; a < 2; a++) {
                Drawable drawable = a == 0 ? oldBackgroundDrawable : backgroundDrawable;
                if (drawable == null) {
                    continue;
                }
                if (a == 1 && oldBackgroundDrawable != null && parentLayout != null) {
                    drawable.setAlpha((int) (255 * themeAnimationValue));
                } else {
                    drawable.setAlpha(255);
                }
                float parallaxScale;
                float translationX;
                float translationY;
                boolean drawMotion = a == 0 ? oldBackgroundMotion : backgroundMotion;
                if (drawMotion) {
                    parallaxScale = SizeNotifierFrameLayout.this.parallaxScale;
                    translationX = SizeNotifierFrameLayout.this.translationX;
                    translationY = SizeNotifierFrameLayout.this.translationY;
                } else {
                    parallaxScale = 1.0f;
                    translationX = 0;
                    translationY = 0;
                }
                if (nativeWallpaperParallaxGain() <= 0f) {
                    chatParallaxX = chatParallaxY = chatParallaxTargetX = chatParallaxTargetY = 0f;
                } else {
                    chatParallaxX += (chatParallaxTargetX - chatParallaxX) * 0.14f;
                    chatParallaxY += (chatParallaxTargetY - chatParallaxY) * 0.14f;
                    chatParallaxTargetX *= 0.965f;
                    chatParallaxTargetY *= 0.965f;
                    if (Math.abs(chatParallaxX) > 0.15f || Math.abs(chatParallaxY) > 0.15f
                            || Math.abs(chatParallaxTargetX - chatParallaxX) > 0.15f
                            || Math.abs(chatParallaxTargetY - chatParallaxY) > 0.15f) {
                        parallaxScale = Math.max(parallaxScale, 1.12f);
                        translationX += chatParallaxX;
                        translationY += chatParallaxY;
                        postInvalidateOnAnimation();
                    }
                }
                if (drawable instanceof MotionBackgroundDrawable) {
                    MotionBackgroundDrawable motionBackgroundDrawable = (MotionBackgroundDrawable) drawable;
                    if (motionBackgroundDrawable.hasPattern()) {
                        int actionBarHeight = (isActionBarVisible() ? ActionBar.getCurrentActionBarHeight() : 0) + (isStatusBarVisible() && occupyStatusBar ? AndroidUtilities.statusBarHeight : 0);
                        int viewHeight = useRootView() ? getRootView().getMeasuredHeight() - actionBarHeight : getHeight();
                        float scaleX = (float) getMeasuredWidth() / (float) drawable.getIntrinsicWidth();
                        float scaleY = (float) (viewHeight) / (float) drawable.getIntrinsicHeight();
                        float scale = Math.max(scaleX, scaleY);
                        int width = (int) Math.ceil(drawable.getIntrinsicWidth() * scale * parallaxScale);
                        int height = (int) Math.ceil(drawable.getIntrinsicHeight() * scale * parallaxScale);
                        // the pattern starts at the left edge, where the wallpaper has always drawn it
                        int x = (int) translationX;
                        int y = backgroundTranslationY + (viewHeight - height) / 2 + actionBarHeight + (int) translationY;
                        canvas.save();
                        canvas.clipRect(0, actionBarHeight, width, getMeasuredHeight() - bottomClip);
                        drawable.setBounds(x, y, x + width, y + height);
                        drawable.draw(canvas);
                        checkSnowflake(canvas);
                        canvas.restore();
                        if (a == 1) {
                            placeGift(motionBackgroundDrawable);
                        }
                    } else {
                        if (a == 1 && giftContainer != null) {
                            giftContainer.hide();
                        }
                        if (bottomClip != 0) {
                            canvas.save();
                            canvas.clipRect(0, 0, getMeasuredWidth(), getRootView().getMeasuredHeight() - bottomClip);
                        }
                        // the background is moved by its bounds: the drawable never draws outside them
                        int bottom = (int) (getRootView().getMeasuredHeight() - backgroundTranslationY + translationY);
                        drawable.setBounds(0, backgroundTranslationY, getMeasuredWidth(), backgroundTranslationY + bottom);
                        drawable.draw(canvas);
                        if (bottomClip != 0) {
                            canvas.restore();
                        }
                    }
                } else if (drawable instanceof ColorDrawable) {
                    if (bottomClip != 0) {
                        canvas.save();
                        canvas.clipRect(0, 0, getMeasuredWidth(), getMeasuredHeight() - bottomClip);
                    }
                    drawable.setBounds(0, 0, getMeasuredWidth(), getRootView().getMeasuredHeight());
                    drawable.draw(canvas);
                    checkSnowflake(canvas);
                    if (bottomClip != 0) {
                        canvas.restore();
                    }
                } else if (drawable instanceof GradientDrawable) {
                    if (bottomClip != 0) {
                        canvas.save();
                        canvas.clipRect(0, 0, getMeasuredWidth(), getRootView().getMeasuredHeight() - bottomClip);
                    }
                    drawable.setBounds(0, backgroundTranslationY, getMeasuredWidth(), backgroundTranslationY + getRootView().getMeasuredHeight());
                    drawable.draw(canvas);
                    checkSnowflake(canvas);
                    if (bottomClip != 0) {
                        canvas.restore();
                    }
                } else if (drawable instanceof BitmapDrawable) {
                    BitmapDrawable bitmapDrawable = (BitmapDrawable) drawable;
                    if (bitmapDrawable.getTileModeX() == Shader.TileMode.REPEAT) {
                        canvas.save();
                        float scale = 2.0f / AndroidUtilities.density;
                        canvas.scale(scale, scale);
                        drawable.setBounds(0, 0, (int) Math.ceil(getMeasuredWidth() / scale), (int) Math.ceil(getRootView().getMeasuredHeight() / scale));
                        drawable.draw(canvas);
                        checkSnowflake(canvas);
                        canvas.restore();
                    } else {
                        int actionBarHeight = (isActionBarVisible() ? ActionBar.getCurrentActionBarHeight() : 0) + (isStatusBarVisible() && occupyStatusBar ? AndroidUtilities.statusBarHeight : 0);
                        int viewHeight = useRootView() ? getRootView().getMeasuredHeight() - actionBarHeight : getHeight();
                        float scaleX = (float) getMeasuredWidth() / (float) drawable.getIntrinsicWidth();
                        float scaleY = (float) (viewHeight) / (float) drawable.getIntrinsicHeight();
                        float scale = Math.max(scaleX, scaleY);
                        int width = (int) Math.ceil(drawable.getIntrinsicWidth() * scale * parallaxScale);
                        int height = (int) Math.ceil(drawable.getIntrinsicHeight() * scale * parallaxScale);
                        int x = (getMeasuredWidth() - width) / 2 + (int) translationX;
                        int y = backgroundTranslationY + (viewHeight - height) / 2 + actionBarHeight + (int) translationY;
                        canvas.save();
                        canvas.clipRect(0, actionBarHeight, width, getMeasuredHeight() - bottomClip);
                        drawable.setBounds(x, y, x + width, y + height);
                        drawable.draw(canvas);
                        checkSnowflake(canvas);
                        canvas.restore();
                    }
                } else {
                    if (bottomClip != 0) {
                        canvas.save();
                        canvas.clipRect(0, 0, getMeasuredWidth(), getRootView().getMeasuredHeight() - bottomClip);
                    }
                    if (drawable instanceof ChatBackgroundDrawable) {
                        ((ChatBackgroundDrawable) drawable).setParent(this);
                    }
                    float x = -getMeasuredWidth() * (parallaxScale - 1f) / 2f + translationX;
                    float y = -getRootView().getMeasuredHeight() * (parallaxScale - 1f) / 2f + translationY;
                    drawable.setBounds(
                            (int) x,
                            (int) (backgroundTranslationY + y),
                            (int) (getMeasuredWidth() * parallaxScale + x),
                            (int) (backgroundTranslationY + getRootView().getMeasuredHeight() * parallaxScale + y)
                    );

                    drawable.draw(canvas);
                    checkSnowflake(canvas);
                    if (bottomClip != 0) {
                        canvas.restore();
                    }
                }
                if (a == 1 && giftContainer != null) {
                    if (!(drawable instanceof MotionBackgroundDrawable)) {
                        giftContainer.hide();
                    }
                    giftContainer.setAlpha(oldBackgroundDrawable != null && parentLayout != null ? themeAnimationValue : 1f);
                }
                if (a == 0 && oldBackgroundDrawable != null && themeAnimationValue >= 1.0f) {
                    if (attached && oldBackgroundDrawable instanceof ChatBackgroundDrawable) {
                        ((ChatBackgroundDrawable) oldBackgroundDrawable).onDetachedFromWindow(backgroundView);
                    }
                    if (attached && oldBackgroundDrawable instanceof MotionBackgroundDrawable) {
                        ((MotionBackgroundDrawable) oldBackgroundDrawable).onDetachedFromWindow();
                    }
                    oldBackgroundDrawable = null;
                    oldBackgroundMotion = false;
                    checkMotion();
                    backgroundView.invalidate();
                    AndroidUtilities.runOnUIThread(staticChangedListener);
                }
            }
            if (themeAnimationValue != 1f) {
                backgroundView.invalidate();
            }
            if (chatGlassStyleEnabled) {
                int blurStep = ChatGlassStyle.getBlurStep();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    updateBackgroundBlur(blurStep);
                } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && blurStep > 0) {
                    canvas.drawColor((blurStep * 22) << 24);
                }
            }
        }

        @Override
        public void invalidate() {
            super.invalidate();
            onBackgroundViewInvalidate();
        }
    }

    protected void onBackgroundViewInvalidate() {

    }

    private final MotionBackgroundDrawable.GiftPlacement giftPlacement = new MotionBackgroundDrawable.GiftPlacement();

    /** Moves the gift view to the gift of the current wallpaper, whose bounds are set. */
    private void placeGift(MotionBackgroundDrawable drawable) {
        if (giftContainer == null) {
            return;
        }
        if (!drawable.getGiftPlacement(giftPlacement)) {
            giftContainer.hide();
            return;
        }
        giftContainer.place(giftPlacement);
    }

    /** The views that draw the wallpaper: they stay in place when the content moves. */
    public boolean isBackgroundChild(View child) {
        return child != null && (child == backgroundView || child == giftContainer);
    }

    /**
     * The animated gift of a gift wallpaper, over the background view but not in it: the gift invalidates only
     * its own area, and the wallpaper under it can be kept in a layer. The container is the gift's bounding box
     * and clips to it: the chat's content view does not clip its children, so without it an invalidated gift
     * would damage the whole window. It is moved to the gift with translation, in the background view's
     * coordinates whatever the parent's layout does; the gift inside is rotated around the container's center.
     */
    private final class GiftContainer extends FrameLayout {
        final GiftView gift;
        private float centerX, centerY;
        private boolean placed;

        GiftContainer(Context context) {
            super(context);
            setVisibility(INVISIBLE);
            gift = new GiftView(context);
            addView(gift, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            applyPosition();
        }

        void place(MotionBackgroundDrawable.GiftPlacement p) {
            final int w = Math.max(1, (int) Math.ceil(p.width));
            final int h = Math.max(1, (int) Math.ceil(p.height));
            final double angle = Math.toRadians(p.rotation);
            final float cos = (float) Math.abs(Math.cos(angle)), sin = (float) Math.abs(Math.sin(angle));
            // the rotated gift's bounding box, one pixel wider on each side for the antialiased edges
            final int cw = (int) Math.ceil(p.width * cos + p.height * sin) + 2;
            final int ch = (int) Math.ceil(p.width * sin + p.height * cos) + 2;
            resize(this, cw, ch);
            resize(gift, w, h);
            gift.setScaleX(p.width / w);
            gift.setScaleY((p.mirrored ? -1 : 1) * p.height / h);
            gift.setRotation(p.rotation);
            gift.setTranslationX((cw - w) / 2f);
            gift.setTranslationY((ch - h) / 2f);
            centerX = p.centerX;
            centerY = p.centerY;
            applyPosition();
            placed = true;
            updateVisibility();
        }

        void hide() {
            placed = false;
            updateVisibility();
        }

        void updateVisibility() {
            final int visibility = placed && backgroundView != null ? backgroundView.getVisibility() : INVISIBLE;
            setVisibility(visibility == VISIBLE ? VISIBLE : INVISIBLE);
        }

        private void applyPosition() {
            if (backgroundView == null) {
                return;
            }
            setTranslationX(backgroundView.getLeft() + centerX - (getLeft() + getWidth() / 2f));
            setTranslationY(backgroundView.getTop() + centerY - (getTop() + getHeight() / 2f));
        }
    }

    /**
     * Sets a view's size at once, without waiting for a layout pass. The parent's next pass measures the same
     * size: the layout params say it, and requestLayout drops the sizes the view cached for earlier measure specs.
     */
    private static void resize(View view, int width, int height) {
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.width == width && lp.height == height && view.getWidth() == width && view.getHeight() == height) {
            return;
        }
        lp.width = width;
        lp.height = height;
        view.requestLayout();
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        view.layout(view.getLeft(), view.getTop(), view.getLeft() + width, view.getTop() + height);
    }

    /** Draws the gift of the current wallpaper into its own bounds. */
    private final class GiftView extends View {
        GiftView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!(backgroundDrawable instanceof MotionBackgroundDrawable) || backgroundView == null) {
                return;
            }
            ((MotionBackgroundDrawable) backgroundDrawable).drawGift(canvas, getWidth(), getHeight());
        }
    }

    public void onUpdateBackgroundDrawable(Drawable drawable) {

    }


    public void setBackgroundImage(Drawable bitmap, boolean motion) {
        if (backgroundDrawable == bitmap && (backgroundView != null || !chatGlassStyleEnabled)) {
            return;
        }
        if (backgroundView == null) {
            addView(backgroundView = new BackgroundView(getContext()), 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            addView(giftContainer = new GiftContainer(getContext()), 1, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
            giftView = giftContainer.gift;
            if (chatGlassStyleEnabled) updateChatGlassStyle();
            checkLayerType();
        }
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).setOnStaticChangedListener(null);
            ((MotionBackgroundDrawable) backgroundDrawable).setGiftView(null);
        }
        if (bitmap instanceof MotionBackgroundDrawable) {
            MotionBackgroundDrawable motionBackgroundDrawable = (MotionBackgroundDrawable) bitmap;
            motionBackgroundDrawable.setParentView(backgroundView);
            motionBackgroundDrawable.setOnStaticChangedListener(staticChangedListener);
            motionBackgroundDrawable.setGiftView(giftView);
        }
        if (attached && backgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) backgroundDrawable).onDetachedFromWindow(backgroundView);
        }
        backgroundDrawable = bitmap;
        if (attached && backgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) backgroundDrawable).onAttachedToWindow(backgroundView);
        }
        if (attached && backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).onDetachedFromWindow();
        }
        if (attached && backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).onAttachedToWindow();
        }
        onUpdateBackgroundDrawable(backgroundDrawable);
        checkMotion();
        backgroundView.invalidate();
        checkLayerType();
    }

    private void checkMotion() {
        boolean motion = oldBackgroundMotion || backgroundMotion
                || (chatGlassStyleEnabled && syncedSource != MainScreenBackground.SOURCE_NONE && CustomUiConfig.isWallpaperGyroEnabled());
        if (motion) {
            if (parallaxEffect == null) {
                parallaxEffect = new WallpaperParallaxEffect(getContext());
                parallaxEffect.setCallback((offsetX, offsetY, angle) -> {
                    translationX = offsetX;
                    translationY = offsetY;
                    bgAngle = angle;
                    if (chatLiveRenderer != null && CustomUiConfig.isWallpaperGyroEnabled()) {
                        float maxOff = Math.max(1f, AndroidUtilities.dp(16));
                        chatLiveRenderer.setGyroTilt(offsetX / maxOff, offsetY / maxOff);
                    }
                    if (backgroundView != null) {
                        backgroundView.invalidate();
                    }
                });
                if (getMeasuredWidth() != 0 && getMeasuredHeight() != 0) {
                    parallaxScale = parallaxEffect.getScale(getMeasuredWidth(), getMeasuredHeight());
                }
            }
            if (!paused) {
                parallaxEffect.setEnabled(true);
            }
        } else if (parallaxEffect != null) {
            parallaxEffect.setEnabled(false);
            parallaxEffect = null;
            parallaxScale = 1.0f;
            translationX = 0;
            translationY = 0;
        }
        AndroidUtilities.runOnUIThread(staticChangedListener);
    }

    private final Runnable staticChangedListener = this::checkLayerType;

    /**
     * A static wallpaper drawn in two passes is kept in a hardware layer: the passes run once, every frame of
     * the window then draws the layer. Not while the wallpaper animates, moves with the parallax, cross-fades
     * between themes or the holiday effect draws over it. An animated gift is drawn by its own view, over the layer.
     */
    private void checkLayerType() {
        if (backgroundView == null) {
            return;
        }
        final boolean liveOrParallaxChat = chatGlassStyleEnabled
                && (CustomUiConfig.isWallpaperChatParallaxEnabled()
                || syncedSource != MainScreenBackground.SOURCE_NONE);
        final boolean cache = !liveOrParallaxChat
            && backgroundDrawable instanceof MotionBackgroundDrawable
            && ((MotionBackgroundDrawable) backgroundDrawable).isStatic()
            && parallaxEffect == null
            && oldBackgroundDrawable == null
            && snowflakesEffect == null;
        final int type = cache ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        if (backgroundView.getLayerType() != type) {
            backgroundView.setLayerType(type, null);
        }
    }

    public Drawable getBackgroundImage() {
        return backgroundDrawable;
    }

    public void setDelegate(SizeNotifierFrameLayoutDelegate delegate) {
        this.delegate = delegate;
    }
    public void addDelegate(SizeNotifierFrameLayoutDelegate delegate) {
        this.delegates.add(delegate);
    }
    public void removeDelegate(SizeNotifierFrameLayoutDelegate delegate) {
        this.delegates.remove(delegate);
    }


    public void setOccupyStatusBar(boolean value) {
        occupyStatusBar = value;
    }

    public void onPause() {
        if (parallaxEffect != null) {
            parallaxEffect.setEnabled(false);
        }
        paused = true;
        if (chatLiveRenderer != null) chatLiveRenderer.pauseMotion();
        if (backgroundView instanceof BackgroundView view) view.syncVideo();
    }

    public void onResume() {
        if (parallaxEffect != null) {
            parallaxEffect.setEnabled(true);
        }
        paused = false;
        if (chatGlassStyleEnabled) updateChatGlassStyle();
        if (chatLiveRenderer != null) {
            chatLiveRenderer.resetClock();
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        boolean result = super.drawChild(canvas, child, drawingTime);
        if (chatGlassStyleEnabled && child == backgroundView && backgroundView != null && backgroundView.getVisibility() == VISIBLE) {
            // Synced photos already have the material overlay aligned with the crop.
            final boolean home = usesHomeChannelWallpaper();
            final boolean finishedPhoto = home ? MainScreenBackground.isPhoto(syncedSource) : hasChatPhotoGlass();
            int glassStyle = finishedPhoto ? MainScreenBackground.STYLE_NORMAL : wallpaperStyle(home);
            boolean drawRipples = chatLiveRenderer != null && CustomUiConfig.isWallpaperTouchRipplesEnabled() && chatLiveRenderer.hasActiveEffects();
            if (glassStyle > MainScreenBackground.STYLE_NORMAL || drawRipples) {
                canvas.save();
                canvas.clipRect(backgroundView.getLeft(), backgroundView.getTop(), backgroundView.getRight(), backgroundView.getBottom());
                if (glassStyle > MainScreenBackground.STYLE_NORMAL) {
                    MainScreenBackground.drawGlassMaterialOverlay(canvas, getMeasuredWidth(), getMeasuredHeight(), glassStyle);
                }
                if (drawRipples) {
                    boolean syncLive = syncedSource != MainScreenBackground.SOURCE_NONE
                            && !MainScreenBackground.isSystemLiveWallpaper(syncedSource);
                    if (!syncLive) {
                        chatLiveRenderer.stepPhysics();
                    }
                    chatLiveRenderer.drawInteractiveSwipeOverlay(canvas, getMeasuredWidth(), getMeasuredHeight());
                    if (!paused && chatLiveRenderer.hasActiveEffects()) {
                        postInvalidateOnAnimation();
                    }
                }
                canvas.restore();
            }
        }
        return result;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        notifyHeightChanged();
    }

    public int measureKeyboardHeight() {
        View rootView = getRootView();
        getWindowVisibleDisplayFrame(rect);
        if (rect.bottom == 0 && rect.top == 0) {
            return 0;
        }
        int usableViewHeight = rootView.getHeight() - (rect.top != 0 ? AndroidUtilities.statusBarHeight : 0) - AndroidUtilities.getViewInset(rootView);
        return keyboardHeight = Math.max(0, usableViewHeight - (rect.bottom - rect.top));
    }

    public int getKeyboardHeight() {
        return keyboardHeight;
    }

    public void notifyHeightChanged() {
        if (parallaxEffect != null) {
            parallaxScale = parallaxEffect.getScale(getMeasuredWidth(), getMeasuredHeight());
        }
        if (delegate != null || !delegates.isEmpty()) {
            keyboardHeight = measureKeyboardHeight();
            final boolean isWidthGreater = AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y;
            post(() -> {
                if (delegate != null) {
                    delegate.onSizeChanged(keyboardHeight, isWidthGreater);
                }
                for (int i = 0; i < delegates.size(); ++i) {
                    delegates.get(i).onSizeChanged(keyboardHeight, isWidthGreater);
                }
            });
        }
    }

    public void setBottomClip(int value) {
        if (value != bottomClip) {
            bottomClip = value;
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    public void setBackgroundTranslation(int translation) {
        if (translation != backgroundTranslationY) {
            backgroundTranslationY = translation;
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    public int getBackgroundTranslationY() {
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            return backgroundTranslationY;
        } else if (backgroundDrawable instanceof ChatBackgroundDrawable) {
            return backgroundTranslationY;
        }
        return 0;
    }

    public int getBackgroundSizeY() {
        int offset = 0;
        if (backgroundDrawable instanceof ChatBackgroundDrawable) {
            offset = backgroundTranslationY;
        }
        return getMeasuredHeight() - offset;
    }

    public int getHeightWithKeyboard() {
        return keyboardHeight + getMeasuredHeight();
    }

    public void setEmojiKeyboardHeight(int height) {
        if (emojiHeight != height) {
            emojiHeight = height;
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    public void setEmojiOffset(boolean animInProgress, float offset) {
        if (emojiOffset != offset || animationInProgress != animInProgress) {
            emojiOffset = offset;
            animationInProgress = animInProgress;
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    private void checkSnowflake(Canvas canvas) {
        if (backgroundView != null && Theme.canStartHolidayAnimation() && LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND)) {
            if (snowflakesEffect == null) {
                snowflakesEffect = new SnowflakesEffect(1);
                snowflakesEffect.setForcedColor(0xFFFFFFFF);
            }
            snowflakesEffect.onDraw(backgroundView, canvas);
        }
    }

    protected boolean useRootView() {
        return true;
    }

    protected boolean isActionBarVisible() {
        return true;
    }

    protected boolean isStatusBarVisible() {
        return true;
    }

    protected AdjustPanLayoutHelper createAdjustPanLayoutHelper() {
        return null;
    }

    public void setSkipBackgroundDrawing(boolean skipBackgroundDrawing) {
        if (this.skipBackgroundDrawing != skipBackgroundDrawing) {
            this.skipBackgroundDrawing = skipBackgroundDrawing;
            if (backgroundView instanceof BackgroundView view) view.syncVideo();
            if (backgroundView != null) {
                backgroundView.invalidate();
            }
        }
    }

    protected Drawable getNewDrawable() {
        return Theme.getCachedWallpaperNonBlocking();
    }

    protected boolean getNewDrawableMotion() {
        return Theme.isWallpaperMotion();
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == getBackgroundImage() || super.verifyDrawable(who);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).setOnStaticChangedListener(staticChangedListener);
            checkLayerType();
        }
        if (backgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) backgroundDrawable).onAttachedToWindow(backgroundView);
        }
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).onAttachedToWindow();
        }
        if (oldBackgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) oldBackgroundDrawable).onAttachedToWindow(backgroundView);
        }
        if (oldBackgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) oldBackgroundDrawable).onAttachedToWindow();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (chatLiveRenderer != null) chatLiveRenderer.releaseScene();
        attached = false;
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).setOnStaticChangedListener(null);
        }
        if (backgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) backgroundDrawable).onDetachedFromWindow(backgroundView);
        }
        if (oldBackgroundDrawable instanceof ChatBackgroundDrawable) {
            ((ChatBackgroundDrawable) oldBackgroundDrawable).onDetachedFromWindow(backgroundView);
        }
        if (backgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) backgroundDrawable).onDetachedFromWindow();
        }
        if (oldBackgroundDrawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) oldBackgroundDrawable).onDetachedFromWindow();
        }
    }

    @Override
    public void updateColors() {

    }
}
