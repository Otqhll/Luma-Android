package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Build;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;

import java.io.File;

/**
 * Hardware-accelerated muted looping Video Live Wallpaper backdrop view with:
 * - Overscan center-crop transform so swipe parallax never exposes black borders
 * - Real-time swipe-reactive translation & subtle depth scale
 * - Native API 31+ RenderEffect blur matching the Main Screen blur slider
 * - Clean battery-safe pause/resume/release lifecycle
 */
public class LiveVideoBackdropView extends TextureView implements TextureView.SurfaceTextureListener {

    private MediaPlayer mediaPlayer;
    private Surface surface;
    private File currentFile;
    private long currentFileModified = -1L;
    private long currentFileLength = -1L;
    private boolean zoomEnabled;
    private int appliedBlurStep = -1;
    private boolean playbackActive = true;
    private boolean surfaceReady = false;
    private boolean playerPrepared = false;
    private boolean videoFrameReady;
    private boolean playbackFailed;
    private float appliedPlaybackSpeed;
    private float hostAlpha = 1f;
    private float frameAlpha;
    private boolean frameFading;
    private boolean frameFadeCanceled;
    private ValueAnimator frameFadeAnim;

    /** Keep a still visible until a frame is available and whenever motion is disabled. */
    public boolean isShowingVideo() {
        return videoFrameReady && canDrawVideo();
    }

    /** Draw a transparent child while it acquires a Surface, but not after a playback failure. */
    public boolean canDrawVideo() {
        return currentFile != null && !playbackFailed && playbackActive && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    private void updateVideoFrameReady(boolean ready) {
        if (videoFrameReady == ready) return;
        videoFrameReady = ready;
        requestParentVideoRedraw();
    }

    private void requestParentVideoRedraw() {
        if (getParent() instanceof android.view.View) ((android.view.View) getParent()).invalidate();
    }

    private int videoWidth;
    private int videoHeight;
    private float parallaxX = 0f;
    private float parallaxY = 0f;
    private float velocityX = 0f;
    private float velocityY = 0f;
    private final Matrix cropMatrix = new Matrix();

    private void applyEffectiveAlpha() {
        float effective;
        if (videoFrameReady || frameFading) {
            effective = hostAlpha * frameAlpha;
        } else if (playerPrepared && playbackActive && !playbackFailed && LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            // Keep sub-bit visibility so quirky decoders still deliver onSurfaceTextureUpdated with zero black flash.
            effective = hostAlpha * 0.001f;
        } else {
            effective = 0f;
        }
        super.setAlpha(effective);
    }

    @Override
    public void setAlpha(float alpha) {
        float safe = (Float.isNaN(alpha) || Float.isInfinite(alpha)) ? 0f : alpha;
        hostAlpha = Math.max(0f, Math.min(1f, safe));
        applyEffectiveAlpha();
    }

    private void cancelFrameFade() {
        frameFadeCanceled = true;
        frameFading = false;
        if (frameFadeAnim != null) {
            frameFadeAnim.cancel();
        }
    }

    private void startFrameFadeIn() {
        if (videoFrameReady || frameFading || !playerPrepared || !playbackActive
                || playbackFailed || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            return;
        }
        if (!SharedConfig.animationsEnabled()) {
            frameAlpha = 1f;
            applyEffectiveAlpha();
            updateVideoFrameReady(true);
            return;
        }
        frameFadeCanceled = false;
        frameFading = true;
        if (frameFadeAnim == null) {
            frameFadeAnim = new ValueAnimator();
            frameFadeAnim.setDuration(240);
            frameFadeAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            frameFadeAnim.addUpdateListener(a -> {
                frameAlpha = (float) a.getAnimatedValue();
                applyEffectiveAlpha();
                requestParentVideoRedraw();
            });
            frameFadeAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (frameFadeCanceled || !frameFading || !playerPrepared || !playbackActive || playbackFailed) {
                        frameFading = false;
                        return;
                    }
                    frameFading = false;
                    frameAlpha = 1f;
                    applyEffectiveAlpha();
                    updateVideoFrameReady(true);
                }
            });
        } else {
            frameFadeAnim.cancel();
            frameFadeCanceled = false;
            frameFading = true;
        }
        frameFadeAnim.setFloatValues(frameAlpha, 1f);
        frameFadeAnim.start();
    }

    public LiveVideoBackdropView(@NonNull Context context) {
        super(context);
        setOpaque(false);
        super.setAlpha(0f);
        setSurfaceTextureListener(this);
    }

    public void setVideoConfig(@Nullable File videoFile, boolean zoom, int blurStep) {
        long mod = videoFile != null ? videoFile.lastModified() : -1L;
        long len = videoFile != null ? videoFile.length() : -1L;
        boolean fileChanged = (videoFile == null && currentFile != null)
                || (videoFile != null && (currentFile == null
                || !videoFile.getAbsolutePath().equals(currentFile.getAbsolutePath())
                || mod != currentFileModified
                || len != currentFileLength));

        this.zoomEnabled = zoom;
        applyBlurStep(blurStep);

        if (fileChanged) playbackFailed = false;
        if (fileChanged || (videoFile != null && surfaceReady && mediaPlayer == null && !playbackFailed)) {
            this.currentFile = videoFile;
            this.currentFileModified = mod;
            this.currentFileLength = len;
            if (videoFile == null || !videoFile.exists()) {
                releasePlayer();
            } else if (surfaceReady) {
                startPlayerForCurrentFile();
            }
        } else {
            updateVideoTransform();
        }
    }

    public static boolean supportsBlur() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    public void applyBlurStep(int blurStep) {
        int safeStep = Math.max(0, blurStep);
        if (supportsBlur() && appliedBlurStep != safeStep) {
            appliedBlurStep = safeStep;
            float r = safeStep > 0 ? dp(safeStep * 6.8f) : 0f;
            if (r > 0f) {
                setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            } else {
                setRenderEffect(null);
            }
        }
    }

    public void setSwipeParallax(float nx, float ny) {
        setSwipeState(nx, ny, 0f, 0f);
    }

    public void setSwipeState(float nx, float ny, float vx, float vy) {
        float safeNx = (Float.isNaN(nx) || Float.isInfinite(nx)) ? 0f : nx;
        float safeNy = (Float.isNaN(ny) || Float.isInfinite(ny)) ? 0f : ny;
        float safeVx = (Float.isNaN(vx) || Float.isInfinite(vx)) ? 0f : vx;
        float safeVy = (Float.isNaN(vy) || Float.isInfinite(vy)) ? 0f : vy;
        float clampedX = Math.max(-1f, Math.min(1f, safeNx));
        float clampedY = Math.max(-1f, Math.min(1f, safeNy));
        float clampedVx = Math.max(-3f, Math.min(3f, safeVx));
        float clampedVy = Math.max(-3f, Math.min(3f, safeVy));
        if (Math.abs(clampedX - parallaxX) > 0.0005f
                || Math.abs(clampedY - parallaxY) > 0.0005f
                || Math.abs(clampedVx - velocityX) > 0.005f
                || Math.abs(clampedVy - velocityY) > 0.005f) {
            parallaxX = clampedX;
            parallaxY = clampedY;
            velocityX = clampedVx;
            velocityY = clampedVy;
            updateVideoTransform();
        }
    }

    public void setPlaybackActive(boolean active) {
        this.playbackActive = active;
        if (mediaPlayer != null && playerPrepared) {
            try {
                if (active && LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
                    if (!mediaPlayer.isPlaying()) {
                        mediaPlayer.start();
                    }
                    applyPlaybackSpeed(mediaPlayer);
                } else {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                    }
                }
            } catch (IllegalStateException e) {
                FileLog.e(e);
            }
        }
    }

    private void applyPlaybackSpeed(MediaPlayer player) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        float speed = CustomUiConfig.getWallpaperAnimSpeedScale();
        if (Float.isNaN(speed) || Float.isInfinite(speed) || speed <= 0f) return;
        if (Math.abs(speed - appliedPlaybackSpeed) < .001f) return;
        appliedPlaybackSpeed = speed;
        try {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
        } catch (IllegalArgumentException | IllegalStateException unsupportedRate) {
            // A device decoder may reject non-default rates; continue at its supported speed.
            FileLog.e(unsupportedRate);
        }
    }

    private void startPlayerForCurrentFile() {
        releasePlayer();
        if (currentFile == null || !currentFile.exists() || !surfaceReady) {
            return;
        }
        SurfaceTexture st = getSurfaceTexture();
        if (st == null) {
            return;
        }
        try {
            surface = new Surface(st);
            mediaPlayer = new MediaPlayer();
            appliedPlaybackSpeed = 1f;
            mediaPlayer.setDataSource(currentFile.getAbsolutePath());
            mediaPlayer.setSurface(surface);
            mediaPlayer.setLooping(true);
            mediaPlayer.setVolume(0f, 0f);
            mediaPlayer.setOnVideoSizeChangedListener((mp, w, h) -> {
                if (mp != mediaPlayer) return;
                videoWidth = w;
                videoHeight = h;
                updateVideoTransform();
            });
            mediaPlayer.setOnPreparedListener(mp -> {
                if (mp != mediaPlayer) return;
                playerPrepared = true;
                videoWidth = mp.getVideoWidth();
                videoHeight = mp.getVideoHeight();
                updateVideoTransform();
                setPlaybackActive(playbackActive);
                applyEffectiveAlpha();
            });
            mediaPlayer.setOnInfoListener((mp, what, extra) -> {
                if (mp != mediaPlayer || what != MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) return false;
                startFrameFadeIn();
                return true;
            });
            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                if (mp == mediaPlayer) {
                    playbackFailed = true;
                    releasePlayer();
                    requestParentVideoRedraw();
                }
                return true;
            });
            mediaPlayer.prepareAsync();
        } catch (Throwable e) {
            FileLog.e(e);
            playbackFailed = true;
            releasePlayer();
        }
    }

    public void releasePlayer() {
        cancelFrameFade();
        frameAlpha = 0f;
        updateVideoFrameReady(false);
        boolean wasPrepared = playerPrepared;
        playerPrepared = false;
        videoWidth = 0;
        videoHeight = 0;
        applyEffectiveAlpha();
        if (mediaPlayer != null) {
            MediaPlayer mp = mediaPlayer;
            mediaPlayer = null;
            mp.setOnPreparedListener(null);
            mp.setOnErrorListener(null);
            mp.setOnInfoListener(null);
            mp.setOnVideoSizeChangedListener(null);
            if (wasPrepared) {
                try {
                    mp.stop();
                } catch (IllegalStateException ignored) {
                }
            }
            try {
                mp.release();
            } catch (RuntimeException e) {
                FileLog.e(e);
            }
        }
        if (surface != null) {
            Surface s = surface;
            surface = null;
            s.release();
        }
    }

    private void updateVideoTransform() {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        float viewRatio = vw / (float) vh;
        float videoRatio = videoWidth / (float) videoHeight;

        float scaleX = 1f;
        float scaleY = 1f;
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio;
        } else {
            scaleY = viewRatio / videoRatio;
        }

        // Overscan inside TextureView cropMatrix so dynamic swipe parallax + subtle kinetic tilt never exposes borders
        float gain = org.telegram.messenger.forkgram.CustomUiConfig.getWallpaperSwipeScale();
        float speedMag = (float) Math.hypot(velocityX, velocityY);
        float dynamicExtra = Math.min(0.06f, (Math.abs(parallaxX) + Math.abs(parallaxY)) * 0.022f + speedMag * 0.015f) * Math.min(1.4f, gain);
        float overscan = (zoomEnabled ? 1.32f : 1.20f) + dynamicExtra;
        float finalScaleX = scaleX * overscan;
        float finalScaleY = scaleY * overscan;

        float maxShiftX = vw * Math.max(0f, (finalScaleX - 1f) * 0.44f);
        float maxShiftY = vh * Math.max(0f, (finalScaleY - 1f) * 0.44f);
        float travelGain = Math.max(0.4f, Math.min(1.65f, gain));
        float shiftX = -parallaxX * Math.min(dp(34) * travelGain, maxShiftX);
        float shiftY = -parallaxY * Math.min(dp(26) * travelGain, maxShiftY);
        float tiltDeg = Math.max(-2.4f, Math.min(2.4f, (parallaxX * 1.15f + velocityX * 0.35f) * Math.min(1.2f, gain)));
        float cosT = 1f;
        float sinT = 0f;
        if (Math.abs(tiltDeg) > 0.02f) {
            double rad = Math.toRadians(tiltDeg);
            cosT = (float) Math.cos(rad);
            sinT = (float) Math.abs(Math.sin(rad));
        }
        // Keep all four rotated viewport corners inside the scaled video frame (zero border slivers).
        float vw2 = vw * 0.5f;
        float vh2 = vh * 0.5f;
        float hw = vw2 * finalScaleX;
        float hh = vh2 * finalScaleY;
        float needW = vw2 * cosT + vh2 * sinT;
        float needH = vw2 * sinT + vh2 * cosT;
        float slackX = Math.max(0f, hw - needW - 1f);
        float slackY = Math.max(0f, hh - needH - 1f);
        float rotMarginX = Math.abs(shiftX) * cosT + Math.abs(shiftY) * sinT;
        float rotMarginY = Math.abs(shiftX) * sinT + Math.abs(shiftY) * cosT;
        if (rotMarginX > slackX || rotMarginY > slackY) {
            float fit = 1f;
            if (rotMarginX > 0.001f && slackX < rotMarginX) fit = Math.min(fit, slackX / rotMarginX);
            if (rotMarginY > 0.001f && slackY < rotMarginY) fit = Math.min(fit, slackY / rotMarginY);
            shiftX *= fit;
            shiftY *= fit;
        }

        cropMatrix.reset();
        cropMatrix.setScale(finalScaleX, finalScaleY, vw * 0.5f, vh * 0.5f);
        if (Math.abs(tiltDeg) > 0.02f) {
            cropMatrix.postRotate(tiltDeg, vw * 0.5f, vh * 0.5f);
        }
        cropMatrix.postTranslate(shiftX, shiftY);
        setTransform(cropMatrix);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateVideoTransform();
    }

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int width, int height) {
        surfaceReady = true;
        if (currentFile != null && currentFile.exists()) {
            startPlayerForCurrentFile();
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int width, int height) {
        updateVideoTransform();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
        surfaceReady = false;
        releasePlayer();
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (playerPrepared && playbackActive) {
            setPlaybackActive(true);
            applyEffectiveAlpha();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelFrameFade();
        if (!videoFrameReady) {
            frameAlpha = 0f;
            applyEffectiveAlpha();
        }
        if (mediaPlayer != null && playerPrepared) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                }
            } catch (IllegalStateException e) {
                FileLog.e(e);
            }
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {
        if (!videoFrameReady && !frameFading && playerPrepared && playbackActive
                && LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            startFrameFadeIn();
        }
    }
}
