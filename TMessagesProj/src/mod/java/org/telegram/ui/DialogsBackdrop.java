package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.WallpaperManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveProceduralBackdropView;
import org.telegram.ui.Components.LiveVideoBackdropView;
import org.telegram.ui.Components.LiveWallpaperRenderer;
import org.telegram.ui.Components.WallpaperParallaxEffect;

/** Owns the dialogs wallpaper and input. Only the host knows when Telegram obscures its content. */
final class DialogsBackdrop {
    interface ChildDrawer {
        boolean draw(Canvas canvas, View child, long drawingTime);
    }

    private final BaseFragment fragment;
    private final ViewGroup host;
    private final ChildDrawer children;
    private final Runnable backdropReady;
    private final LiveWallpaperRenderer renderer = new LiveWallpaperRenderer();
    private final LiveVideoBackdropView videoView;
    private final LiveProceduralBackdropView sceneView;
    private WallpaperParallaxEffect gyro;
    private boolean systemWallpaperStepsSent;
    private boolean playing, top, systemVisible;
    private int source;

    private static final float[] EDGE_STOPS = {0f, 0.28f, 0.62f, 1f};
    private static final Paint edgeVignettePaint = new Paint(Paint.DITHER_FLAG);
    private static final Matrix edgeVignetteMatrix = new Matrix();
    private static LinearGradient topEdgeShader;
    private static LinearGradient bottomEdgeShader;
    private static int cachedEdgeRgb = -1;

    static void drawEdgeVignette(Canvas canvas, int width, int height, int surfaceColor,
                                 boolean darkTheme, int transparencyStep) {
        if (canvas == null || width <= 0 || height <= 0) return;
        final float t = MainScreenBackground.clampStep(transparencyStep) / (float) MainScreenBackground.MAX_STEP;
        final int topAlpha = Math.round((darkTheme ? 18f : 16f) + (darkTheme ? 38f : 40f) * t);
        final int bottomAlpha = Math.round((darkTheme ? 22f : 20f) + (darkTheme ? 44f : 46f) * t);
        if (topAlpha <= 0 && bottomAlpha <= 0) return;

        final int rgb = darkTheme ? 0x000000 : (surfaceColor & 0x00FFFFFF);
        if (topEdgeShader == null || bottomEdgeShader == null || cachedEdgeRgb != rgb) {
            cachedEdgeRgb = rgb;
            topEdgeShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{(0xFF << 24) | rgb, (0x85 << 24) | rgb, (0x29 << 24) | rgb, rgb},
                    EDGE_STOPS, Shader.TileMode.CLAMP);
            bottomEdgeShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{rgb, (0x29 << 24) | rgb, (0x85 << 24) | rgb, (0xFF << 24) | rgb},
                    EDGE_STOPS, Shader.TileMode.CLAMP);
        }

        final float topBand = Math.min(height * 0.20f, Math.max(dp(80), AndroidUtilities.statusBarHeight + dp(64)));
        final float bottomBand = Math.min(height * 0.22f, Math.max(dp(92), AndroidUtilities.navigationBarHeight + dp(80)));
        if (topAlpha > 0 && topBand > 1f) {
            edgeVignetteMatrix.setScale(1f, topBand);
            topEdgeShader.setLocalMatrix(edgeVignetteMatrix);
            edgeVignettePaint.setShader(topEdgeShader);
            edgeVignettePaint.setColor(Color.WHITE);
            edgeVignettePaint.setAlpha(topAlpha);
            canvas.drawRect(0f, 0f, width, topBand, edgeVignettePaint);
        }
        if (bottomAlpha > 0 && bottomBand > 1f) {
            final float startY = height - bottomBand;
            edgeVignetteMatrix.setScale(1f, bottomBand);
            edgeVignetteMatrix.postTranslate(0f, startY);
            bottomEdgeShader.setLocalMatrix(edgeVignetteMatrix);
            edgeVignettePaint.setShader(bottomEdgeShader);
            edgeVignettePaint.setColor(Color.WHITE);
            edgeVignettePaint.setAlpha(bottomAlpha);
            canvas.drawRect(0f, startY, width, height, edgeVignettePaint);
        }
    }

    DialogsBackdrop(BaseFragment fragment, ViewGroup host, ChildDrawer children) {
        this.fragment = fragment;
        this.host = host;
        this.children = children;
        backdropReady = host::invalidate;
        videoView = new LiveVideoBackdropView(host.getContext());
        sceneView = new LiveProceduralBackdropView(host.getContext(), renderer);
        videoView.setVisibility(View.GONE);
        host.addView(videoView, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        sceneView.setVisibility(View.GONE);
        host.addView(sceneView, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    boolean owns(View child) {
        return child == sceneView || child == videoView;
    }

    void configure(int source, boolean top) {
        if (this.source != source) {
            cancelSwipe();
            renderer.pauseMotion();
        }
        this.source = source;
        this.top = top;
        if (MainScreenBackground.isLiveVideo(source) && MainScreenBackground.hasLiveVideoFile()) {
            videoView.setVisibility(View.VISIBLE);
            videoView.setVideoConfig(MainScreenBackground.getLiveVideoFile(), MainScreenBackground.isZoom(),
                    MainScreenBackground.getBlurStep());
        } else if (videoView.getVisibility() == View.VISIBLE) {
            videoView.setPlaybackActive(false);
            videoView.releasePlayer();
            videoView.setVisibility(View.GONE);
        }
        if (MainScreenBackground.isProceduralLive(source)) {
            sceneView.setVisibility(View.VISIBLE);
            sceneView.setConfig(source, MainScreenBackground.getBlurStep(), MainScreenBackground.getStyle(),
                    MainScreenBackground.isZoom(), false);
        } else {
            sceneView.setVisibility(View.GONE);
        }
    }

    void setPlaying(boolean active) {
        setPlaying(active, true);
    }

    void setPlaying(boolean active, boolean allowGyro) {
        if (active && !playing) renderer.resetClock();
        if (!active && playing) {
            cancelSwipe();
            renderer.pauseMotion();
        }
        playing = active;
        videoView.setPlaybackActive(active && videoView.getVisibility() == View.VISIBLE);
        sceneView.setAnimating(active && sceneView.getVisibility() == View.VISIBLE);
        boolean system = active && top && MainScreenBackground.isSystemLiveWallpaper(source);
        if (system || systemVisible) {
            MainScreenBackground.syncSystemWallpaperWindow(fragment.getParentActivity(), system, MainScreenBackground.getBlurStep());
            systemVisible = system;
        }
        boolean enabled = allowGyro && active && top && source != MainScreenBackground.SOURCE_NONE
                && CustomUiConfig.isWallpaperGyroEnabled() && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        if (enabled && gyro == null) {
            gyro = new WallpaperParallaxEffect(host.getContext());
            gyro.setCallback((x, y, angle) -> {
                if (!playing || !top || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) return;
                float scale = Math.max(1, dp(16));
                renderer.setGyroTilt(x / scale, y / scale);
                invalidateBackdrop();
            });
        }
        if (gyro != null) {
            gyro.setEnabled(enabled);
            if (!enabled) renderer.setGyroTilt(0f, 0f);
        }
    }

    void release() {
        setPlaying(false);
        cancelSwipe();
        if (gyro != null) {
            gyro.setEnabled(false);
            gyro.setCallback(null);
            gyro = null;
        }
        videoView.releasePlayer();
        renderer.releaseScene();
    }

    private void invalidateBackdrop() {
        if (sceneView.getVisibility() == View.VISIBLE) sceneView.invalidate();
        else host.invalidate();
    }

    int configuredSource() {
        return source;
    }

    private boolean allowsMotionInputs() {
        return source != MainScreenBackground.SOURCE_NONE && CustomUiConfig.isWallpaperSwipeEnabled()
                && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    void scroll(int dy) {
        if (dy == 0 || !allowsMotionInputs()) return;
        renderer.addScrollParallaxY(dy / (float) dp(920));
        invalidateBackdrop();
    }

    void moveFolders(float position, float delta) {
        if (!allowsMotionInputs()) return;
        renderer.setTargetParallaxX(position);
        renderer.addSwipeImpulse(delta * 1.35f, 0f);
        invalidateBackdrop();
    }

    private float lastTabParallax;
    private boolean hasLastTabParallax;

    void moveTabs(float position, int count) {
        if (count < 2 || !allowsMotionInputs()) return;
        float normalized = position / (count - 1) * 2f - 1f;
        renderer.setTargetParallaxX(normalized);
        if (hasLastTabParallax) {
            float delta = normalized - lastTabParallax;
            if (Math.abs(delta) > 0.001f) {
                float impulse = Math.max(-0.18f, Math.min(0.18f, delta * 0.28f));
                renderer.addSwipeImpulse(impulse, 0f);
            }
        }
        lastTabParallax = normalized;
        hasLastTabParallax = true;
        // Keep following a pager gesture after it deactivates the chats tab.
        invalidateBackdrop();
    }

    void draw(Canvas canvas, int source, boolean glassCapture) {
        final int width = host.getWidth(), height = host.getHeight();
        if (width <= 0 || height <= 0) return;
        final boolean system = MainScreenBackground.isSystemLiveWallpaper(source);
        int style = MainScreenBackground.getStyle();
        boolean drewWallpaper = true;
        float px = 0f, py = 0f;
        if (MainScreenBackground.isProceduralLive(source)) {
            if (sceneView.getVisibility() == View.VISIBLE) {
                // Hardware glass captures reference the same child display list as the screen.
                // The child alone advances physics and renders the blurred scene.
                children.draw(canvas, sceneView, host.getDrawingTime());
            } else {
                style = MainScreenBackground.STYLE_NORMAL;
                drewWallpaper = false;
                canvas.drawColor(fragment.getThemedColor(Theme.key_windowBackgroundWhite));
            }
        } else if (system && !playing) {
            style = MainScreenBackground.STYLE_NORMAL;
            drewWallpaper = false;
            canvas.drawColor(fragment.getThemedColor(Theme.key_windowBackgroundWhite));
        } else if (system && glassCapture) {
            // The system wallpaper belongs to a different window.
            MainScreenBackground.drawBackground(canvas, width, height, source, backdropReady);
        } else {
            final boolean moving = !glassCapture && renderer.stepPhysics();
            final boolean video = MainScreenBackground.isLiveVideo(source) && videoView.getVisibility() == View.VISIBLE;
            if (video && !glassCapture) videoView.setPlaybackActive(playing);
            if (system) {
                pushSystemWallpaperOffset();
            } else if (!video || !videoView.isShowingVideo() || glassCapture) {
                px = renderer.cameraX();
                py = renderer.cameraY();
                MainScreenBackground.drawBackgroundWithParallax(canvas, width, height,
                        source, px, py, backdropReady);
            }
            if (video && !glassCapture && videoView.canDrawVideo()) {
                videoView.setSwipeState(renderer.cameraX(), renderer.cameraY(),
                        renderer.getVelocityX(), renderer.getVelocityY());
                children.draw(canvas, videoView, host.getDrawingTime());
            }
            renderer.drawInteractiveSwipeOverlay(canvas, width, height);
            if (playing && !glassCapture && host.isShown()) {
                if (moving) host.postInvalidateOnAnimation();
                else if (!system && renderer.isDrifting()) host.postInvalidateDelayed(16);
            }
        }
        Theme.ResourcesProvider resourceProvider = fragment.getResourceProvider();
        final boolean darkTheme = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
        final int surfaceColor = fragment.getThemedColor(Theme.key_windowBackgroundWhite);
        final int transparencyStep = MainScreenBackground.getTransparencyStep();
        MainScreenBackground.drawWallpaperFinish(canvas, host.getContext(), width, height,
                surfaceColor, darkTheme, transparencyStep,
                MainScreenBackground.getBlurStep(), source, style, px, py);
        if (drewWallpaper) {
            drawEdgeVignette(canvas, width, height, surfaceColor, darkTheme, transparencyStep);
        }
    }

    private float liveTouchDownX;
    private float liveTouchDownY;
    private float liveTouchLastX;
    private float liveTouchLastY;
    private boolean liveTouchTracking;
    private boolean liveTouchMovedFar;
    private VelocityTracker liveSwipeVelocityTracker;

    void cancelSwipe() {
        hasLastTabParallax = false;
        if (liveTouchTracking) {
            liveTouchTracking = false;
            renderer.onTouchRelease(0f, 0f);
        }
        if (liveSwipeVelocityTracker != null) {
            liveSwipeVelocityTracker.recycle();
            liveSwipeVelocityTracker = null;
        }
    }

    void track(MotionEvent ev, boolean enabled) {
        if (ev == null || ev.getActionMasked() == MotionEvent.ACTION_CANCEL || ev.getPointerCount() > 1 || !enabled) {
            if (liveTouchTracking) {
                cancelSwipe();
                invalidateBackdrop();
            }
        } else {
            int action = ev.getActionMasked();
            float w = Math.max(dp(240), host.getWidth());
            float h = Math.max(dp(360), host.getHeight());
            if (action == MotionEvent.ACTION_DOWN) {
                liveTouchDownX = ev.getX();
                liveTouchDownY = ev.getY();
                liveTouchLastX = liveTouchDownX;
                liveTouchLastY = liveTouchDownY;
                liveTouchTracking = true;
                liveTouchMovedFar = false;
                if (liveSwipeVelocityTracker == null) {
                    liveSwipeVelocityTracker = VelocityTracker.obtain();
                } else {
                    liveSwipeVelocityTracker.clear();
                }
                liveSwipeVelocityTracker.addMovement(ev);
            } else if (action == MotionEvent.ACTION_MOVE && liveTouchTracking) {
                if (liveSwipeVelocityTracker != null) {
                    liveSwipeVelocityTracker.addMovement(ev);
                }
                float dx = ev.getX() - liveTouchLastX;
                float dy = ev.getY() - liveTouchLastY;
                if (!liveTouchMovedFar) {
                    float ddx = ev.getX() - liveTouchDownX;
                    float ddy = ev.getY() - liveTouchDownY;
                    float slop = dp(12);
                    if (ddx * ddx + ddy * ddy > slop * slop) {
                        liveTouchMovedFar = true;
                    }
                }
                if (Math.abs(dx) > dp(1.5f) || Math.abs(dy) > dp(1.5f)) {
                    liveTouchLastX = ev.getX();
                    liveTouchLastY = ev.getY();
                    renderer.onTouchSwipe(
                            ev.getX() / w, ev.getY() / h,
                            -dx / (w * 0.56f), -dy / (h * 0.72f)
                    );
                    invalidateBackdrop();
                }
            } else if (action == MotionEvent.ACTION_UP) {
                if (liveTouchTracking) {
                    liveTouchTracking = false;
                    float vxNorm = 0f;
                    float vyNorm = 0f;
                    if (liveSwipeVelocityTracker != null) {
                        liveSwipeVelocityTracker.addMovement(ev);
                        liveSwipeVelocityTracker.computeCurrentVelocity(1000);
                        vxNorm = -liveSwipeVelocityTracker.getXVelocity() / (w * 1.15f);
                        vyNorm = -liveSwipeVelocityTracker.getYVelocity() / (h * 1.35f);
                        liveSwipeVelocityTracker.recycle();
                        liveSwipeVelocityTracker = null;
                    }
                    if (!liveTouchMovedFar) {
                        renderer.onTap(ev.getX() / w, ev.getY() / h);
                        sendSystemWallpaperTapCommand(ev.getRawX(), ev.getRawY());
                    }
                    renderer.onTouchRelease(vxNorm, vyNorm);
                    invalidateBackdrop();
                }
            }
        }
    }

    private void pushSystemWallpaperOffset() {
        if (!playing || host.getWindowToken() == null) {
            return;
        }
        if (!CustomUiConfig.isWallpaperSystemForwardEnabled()) {
            return;
        }
        try {
            Activity act = fragment.getParentActivity();
            if (act == null) {
                return;
            }
            WallpaperManager wm = WallpaperManager.getInstance(act);
            if (!systemWallpaperStepsSent) {
                systemWallpaperStepsSent = true;
                wm.setWallpaperOffsetSteps(0.25f, 0.25f);
            }
            float rawGain = CustomUiConfig.getWallpaperSwipeScale();
            if (Float.isNaN(rawGain) || Float.isInfinite(rawGain)) rawGain = 1f;
            float gain = Math.max(0.35f, Math.min(1.5f, rawGain));
            float xOff = Math.max(0f, Math.min(1f, 0.5f + renderer.getParallaxX() * 0.45f * gain));
            float yOff = Math.max(0f, Math.min(1f, 0.5f + renderer.getParallaxY() * 0.35f * gain));
            wm.setWallpaperOffsets(host.getWindowToken(), xOff, yOff);
        } catch (RuntimeException ignored) {
        }
    }

    private void sendSystemWallpaperTapCommand(float rawX, float rawY) {
        if (!MainScreenBackground.isSystemLiveWallpaper() || !CustomUiConfig.isWallpaperSystemForwardEnabled()
                || !playing || host.getWindowToken() == null) {
            return;
        }
        try {
            Activity act = fragment.getParentActivity();
            if (act != null) {
                WallpaperManager wm = WallpaperManager.getInstance(act);
                wm.sendWallpaperCommand(host.getWindowToken(), WallpaperManager.COMMAND_TAP,
                        Math.round(rawX), Math.round(rawY), 0, null);
            }
        } catch (RuntimeException ignored) {
        }
    }
}
