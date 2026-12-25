package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;

import java.util.function.IntPredicate;

/** Tap or drag up to restore the dock. A horizontal drag advances one visible page. */
public final class DockRestoreHandleView extends View {
    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_BLACK = 0xFF000000;
    private static final long BREATH_PERIOD_MS = 4200L;
    private static final float[] PILL_STOPS = {0f, .52f, 1f};
    private static final float[] LIP_STOPS = {0f, .42f, 1f};
    private static final float[] RIM_STOPS = {0f, .28f, .68f, 1f};
    private static final float[] HALO_STOPS = {0f, .52f, 1f};

    private final IntPredicate movePage;
    private final Theme.ResourcesProvider resourcesProvider;
    private final DockPalette palette = new DockPalette();
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerLipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevEmbossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF pillRect = new RectF();
    private final RectF rimRect = new RectF();
    private final RectF lipRect = new RectF();
    private final RectF shadowWideRect = new RectF();
    private final RectF shadowMidRect = new RectF();
    private final RectF shadowNearRect = new RectF();
    private final Path pillPath = new Path();
    private final Path chevPath = new Path();

    private final int[] pillColors = new int[3];
    private final int[] lipColors = new int[3];
    private final int[] rimColors = new int[4];
    private final int[] haloColors = new int[3];

    private float cachedLeft = -1f, cachedTop = -1f, cachedPw = -1f, cachedPh = -1f;
    private float cachedR, cachedRimR, cachedLipR, cachedShadowWideR, cachedShadowMidR, cachedShadowNearR;
    private int cachedBgCol, cachedDividerCol, cachedShadowWide, cachedShadowMid, cachedShadowNear;
    private int cachedCutoutCol, cachedHaloAccent;
    private boolean cachedDark, cachedCustom, hasShaderCache, hasHaloCache;

    private float downX;
    private float downY;
    private boolean triggered;
    private boolean pressed;
    private boolean handleVisible;
    private float pressVisual;
    private float pullProgress;
    private float pullVisual;
    private long lastFrameTimeMs;
    private int unreadCount;

    public DockRestoreHandleView(Context context, Theme.ResourcesProvider resourcesProvider,
                                 Runnable restore, IntPredicate movePage) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        this.movePage = movePage;
        setFocusable(true);
        setContentDescription(getString(R.string.MainTabsRestore));
        setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(this, false);
            if (restore != null) restore.run();
        });
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(AndroidUtilities.dpf2(0.75f));
        innerLipPaint.setStyle(Paint.Style.STROKE);
        innerLipPaint.setStrokeWidth(AndroidUtilities.dpf2(0.70f));
        chevEmbossPaint.setStyle(Paint.Style.STROKE);
        chevEmbossPaint.setStrokeCap(Paint.Cap.ROUND);
        chevEmbossPaint.setStrokeJoin(Paint.Join.ROUND);
        chevEmbossPaint.setStrokeWidth(AndroidUtilities.dpf2(1.6f));
        chevPaint.setStyle(Paint.Style.STROKE);
        chevPaint.setStrokeCap(Paint.Cap.ROUND);
        chevPaint.setStrokeJoin(Paint.Join.ROUND);
        chevPaint.setStrokeWidth(AndroidUtilities.dpf2(1.6f));
    }

    public void updatePosition(boolean showHandle, float visibility) {
        float factor = showHandle && !Float.isNaN(visibility) && !Float.isInfinite(visibility)
                ? MathUtils.clamp((.68f - visibility) / .68f, 0f, 1f) : 0f;
        boolean nowVisible = factor > .01f;
        boolean visibilityChanged = nowVisible != handleVisible;
        handleVisible = nowVisible;
        setAlpha(factor);
        setScaleX(lerp(.68f, 1f, factor));
        setScaleY(lerp(.68f, 1f, factor));
        setTranslationY(lerp(dp(16), 0f, factor));
        boolean interactive = factor >= .5f;
        setImportantForAccessibility(interactive ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(interactive);
        if (!nowVisible) {
            animate().cancel();
            pressed = false;
            pressVisual = 0f;
            pullProgress = 0f;
            pullVisual = 0f;
            lastFrameTimeMs = 0L;
        }
        setVisibility(nowVisible ? VISIBLE : GONE);
        if (visibilityChanged && nowVisible) {
            lastFrameTimeMs = 0L;
            invalidate();
        }
    }

    public void setUnreadCount(int count) {
        int clamped = Math.max(0, count);
        if (unreadCount != clamped) {
            unreadCount = clamped;
            invalidate();
        }
    }

    private boolean shouldBreathe() {
        return unreadCount > 0 && handleVisible && isAttachedToWindow() && getWindowVisibility() == VISIBLE
                && getVisibility() == VISIBLE && getAlpha() > 0.05f && hasWindowFocus()
                && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != VISIBLE || getAlpha() < 0.1f) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getRawX();
            downY = event.getRawY();
            triggered = false;
            pressed = true;
            pullProgress = 0f;
            pullVisual = 0f;
            animatePress(true);
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            triggered = true;
            pressed = false;
            pullProgress = 0f;
            animatePress(false);
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (triggered) {
                return true;
            }
            float dx = event.getRawX() - downX;
            float dy = downY - event.getRawY();
            if (dy > dp(14) && dy > Math.abs(dx)) {
                triggered = true;
                pullProgress = 0f;
                setTranslationY(0f);
                performClick();
            } else if (Math.abs(dx) > dp(28) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                triggered = true;
                pressed = false;
                pullProgress = 0f;
                if (movePage != null && movePage.test(dx < 0 ? 1 : -1)) {
                    CustomUiDrawHelper.performHaptic(this, false);
                }
                animatePress(false);
                invalidate();
            } else {
                setTranslationY(dy > 0 ? -Math.min(dp(10), dy * 0.65f) : 0f);
                float nextPull = (dy > 0f && dy > Math.abs(dx))
                        ? MathUtils.clamp(dy / dp(14f), 0f, 1f) : 0f;
                if (Float.compare(nextPull, pullProgress) != 0) {
                    pullProgress = nextPull;
                    pullVisual = nextPull;
                    invalidate();
                }
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pressed = false;
            pullProgress = 0f;
            animatePress(false);
            invalidate();
            if (!triggered && action == MotionEvent.ACTION_UP
                    && Math.abs(event.getRawX() - downX) < dp(16) && Math.abs(event.getRawY() - downY) < dp(16)) {
                performClick();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void animatePress(boolean down) {
        if (!isAttachedToWindow() || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
            setTranslationY(0f);
            pressVisual = down ? 1f : 0f;
            return;
        }
        float scale = down ? 1.06f : 1f;
        animate().scaleX(scale).scaleY(scale).translationY(0f).setDuration(down ? 95 : 165)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT).start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrameTimeMs = 0L;
        if (shouldBreathe()) invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        animate().cancel();
        pressed = false;
        pressVisual = 0f;
        pullProgress = 0f;
        pullVisual = 0f;
        lastFrameTimeMs = 0L;
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        lastFrameTimeMs = 0L;
        if (hasWindowFocus && shouldBreathe()) invalidate();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        lastFrameTimeMs = 0L;
        if (visibility == VISIBLE && shouldBreathe()) invalidate();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            lastFrameTimeMs = 0L;
        } else if (shouldBreathe()) {
            invalidate();
        }
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        setContentDescription(getString(R.string.MainTabsRestore));
        invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.Button.class.getName());
        if (unreadCount > 0) {
            info.setContentDescription(android.text.TextUtils.concat(getContentDescription(), ", ",
                    LocaleController.formatPluralString("NewMessages", unreadCount)));
        }
    }

    private void updateShaders(float left, float top, float pw, float ph, int bgCol, int dividerCol,
                               boolean dark, boolean custom) {
        if (hasShaderCache && cachedLeft == left && cachedTop == top && cachedPw == pw && cachedPh == ph
                && cachedBgCol == bgCol && cachedDividerCol == dividerCol
                && cachedDark == dark && cachedCustom == custom) {
            return;
        }
        hasShaderCache = true;
        cachedLeft = left;
        cachedTop = top;
        cachedPw = pw;
        cachedPh = ph;
        cachedBgCol = bgCol;
        cachedDividerCol = dividerCol;
        cachedDark = dark;
        cachedCustom = custom;

        pillRect.set(left, top, left + pw, top + ph);
        cachedR = ph * 0.5f;
        pillPath.rewind();
        pillPath.addRoundRect(pillRect, cachedR, cachedR, Path.Direction.CW);

        float wDx = AndroidUtilities.dpf2(2.6f);
        shadowWideRect.set(left - wDx, top - AndroidUtilities.dpf2(0.3f), left + pw + wDx, top + ph + AndroidUtilities.dpf2(4.2f));
        cachedShadowWideR = cachedR + wDx * 0.85f;
        float mDx = AndroidUtilities.dpf2(1.4f);
        shadowMidRect.set(left - mDx, top, left + pw + mDx, top + ph + AndroidUtilities.dpf2(2.7f));
        cachedShadowMidR = cachedR + mDx * 0.9f;
        float nDx = AndroidUtilities.dpf2(0.45f);
        shadowNearRect.set(left - nDx, top + AndroidUtilities.dpf2(0.25f), left + pw + nDx, top + ph + AndroidUtilities.dpf2(1.3f));
        cachedShadowNearR = cachedR + nDx;

        cachedShadowWide = (dark ? 0x18 : 0x09) << 24;
        cachedShadowMid = (dark ? 0x20 : 0x0D) << 24;
        cachedShadowNear = (dark ? 0x2A : 0x11) << 24;

        // Dual-tone vertical glass core: brighter overhead crown settling into frosted base.
        if (dark) {
            pillColors[0] = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, COLOR_WHITE, 0.14f), 212);
            pillColors[1] = ColorUtils.setAlphaComponent(bgCol, 194);
            pillColors[2] = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, COLOR_BLACK, 0.12f), 188);
            cachedCutoutCol = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, COLOR_WHITE, 0.08f), 255);
        } else {
            pillColors[0] = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, COLOR_WHITE, 0.52f), 234);
            pillColors[1] = ColorUtils.setAlphaComponent(bgCol, 216);
            pillColors[2] = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, dividerCol, 0.10f), 208);
            cachedCutoutCol = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(bgCol, COLOR_WHITE, 0.45f), 255);
        }
        pillPaint.setShader(new LinearGradient(0f, top, 0f, top + ph, pillColors, PILL_STOPS, Shader.TileMode.CLAMP));

        float rimInset = AndroidUtilities.dpf2(0.375f);
        rimRect.set(left + rimInset, top + rimInset, left + pw - rimInset, top + ph - rimInset);
        cachedRimR = Math.max(0f, cachedR - rimInset);
        if (dark) {
            rimColors[0] = 0x78FFFFFF;
            rimColors[1] = 0x28FFFFFF;
            rimColors[2] = 0x16FFFFFF;
            rimColors[3] = 0x28FFFFFF;
        } else {
            rimColors[0] = 0xE8FFFFFF;
            rimColors[1] = ColorUtils.setAlphaComponent(dividerCol, 84);
            rimColors[2] = ColorUtils.setAlphaComponent(dividerCol, 138);
            rimColors[3] = ColorUtils.setAlphaComponent(dividerCol, 168);
        }
        strokePaint.setShader(new LinearGradient(0f, rimRect.top, 0f, rimRect.bottom,
                rimColors, RIM_STOPS, Shader.TileMode.CLAMP));

        float lipInset = AndroidUtilities.dpf2(1.1f);
        lipRect.set(left + lipInset, top + lipInset, left + pw - lipInset, top + ph - lipInset);
        cachedLipR = Math.max(0f, cachedR - lipInset);
        int lipTop = dark ? 0x46 : 0xB8;
        lipColors[0] = (lipTop << 24) | 0x00FFFFFF;
        lipColors[1] = ((dark ? 0x12 : 0x36) << 24) | 0x00FFFFFF;
        lipColors[2] = 0x00FFFFFF;
        innerLipPaint.setShader(new LinearGradient(0f, lipRect.top, 0f, lipRect.top + lipRect.height() * 0.50f,
                lipColors, LIP_STOPS, Shader.TileMode.CLAMP));
    }

    private void updateHaloShader(int accent) {
        if (hasHaloCache && cachedHaloAccent == accent) {
            return;
        }
        hasHaloCache = true;
        cachedHaloAccent = accent;
        haloColors[0] = ColorUtils.setAlphaComponent(accent, 255);
        haloColors[1] = ColorUtils.setAlphaComponent(accent, 96);
        haloColors[2] = ColorUtils.setAlphaComponent(accent, 0);
        haloPaint.setShader(new RadialGradient(0f, 0f, 1f, haloColors, HALO_STOPS, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        boolean animate = LiveWallpaperRenderer.areMotionAnimationsEnabled();
        boolean breathing = shouldBreathe();
        long now = SystemClock.uptimeMillis();
        float targetPress = pressed ? 1f : 0f;
        boolean pressAnimating = false;
        boolean pullAnimating = false;
        if (!animate) {
            pressVisual = targetPress;
            pullVisual = pullProgress;
            lastFrameTimeMs = now;
        } else {
            float dt = lastFrameTimeMs > 0L ? Math.min(0.05f, Math.max(0.001f, (now - lastFrameTimeMs) * 0.001f)) : 0.016f;
            if (pressVisual != targetPress) {
                float speed = targetPress > pressVisual ? 12f : 7f;
                pressVisual = targetPress > pressVisual
                        ? Math.min(targetPress, pressVisual + dt * speed)
                        : Math.max(targetPress, pressVisual - dt * speed);
                pressAnimating = pressVisual != targetPress;
            }
            if (pullVisual != pullProgress) {
                float pullSpeed = pullProgress > pullVisual ? 14f : 9f;
                pullVisual = pullProgress > pullVisual
                        ? Math.min(pullProgress, pullVisual + dt * pullSpeed)
                        : Math.max(pullProgress, pullVisual - dt * pullSpeed);
                pullAnimating = pullVisual != pullProgress;
            }
            lastFrameTimeMs = now;
        }

        float breath = 0f;
        if (breathing) {
            float phase = (now % BREATH_PERIOD_MS) / (float) BREATH_PERIOD_MS;
            breath = 0.5f - 0.5f * (float) Math.cos(phase * Math.PI * 2.0);
        }

        boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        boolean hasUnread = unreadCount > 0;
        float pw = dp(hasUnread ? 70 : 60);
        float ph = dp(20);
        float left = (w - pw) * 0.5f;
        float top = h - ph - dp(5);
        float cy = top + ph * 0.5f;

        int rawBg = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider), 255);
        boolean custom = CustomUiConfig.isCustomMode();
        int bgCol = rawBg;
        if (custom) {
            palette.update(resourcesProvider);
            bgCol = DockPalette.surface(rawBg, Theme.getColor(Theme.key_glass_targetMainTabs, resourcesProvider), dark);
        }
        int accent = ColorUtils.setAlphaComponent(custom ? palette.fill
                : Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), 255);
        int dividerCol = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider, resourcesProvider), 255);
        int iconCol = custom ? palette.restoreInk
                : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);

        updateShaders(left, top, pw, ph, bgCol, dividerCol, dark, custom);

        canvas.save();
        float breathScale = 1f + breath * 0.018f;
        if (breathScale != 1f) {
            canvas.scale(breathScale, breathScale, w * 0.5f, cy);
        }

        // Elastic horizontal pill elongation during upward pull without rebuilding cached shaders.
        float pullScaleX = 1f + 0.095f * pullVisual;
        float pullScaleY = 1f - 0.03f * pullVisual;
        canvas.save();
        if (pullVisual > 0.001f) {
            canvas.scale(pullScaleX, pullScaleY, w * 0.5f, cy);
        }

        // Soft multi-pass ambient contact shadow strictly outside the frosted pill.
        canvas.save();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(pillPath);
        } else {
            canvas.clipPath(pillPath, Region.Op.DIFFERENCE);
        }
        shadowPaint.setColor(cachedShadowWide);
        canvas.drawRoundRect(shadowWideRect, cachedShadowWideR, cachedShadowWideR, shadowPaint);
        shadowPaint.setColor(cachedShadowMid);
        canvas.drawRoundRect(shadowMidRect, cachedShadowMidR, cachedShadowMidR, shadowPaint);
        shadowPaint.setColor(cachedShadowNear);
        canvas.drawRoundRect(shadowNearRect, cachedShadowNearR, cachedShadowNearR, shadowPaint);
        canvas.restore();

        // Dual-tone frosted glass core.
        pillPaint.setAlpha(255);
        canvas.drawRoundRect(pillRect, cachedR, cachedR, pillPaint);

        if (pressVisual > 0.005f || pullVisual > 0.005f) {
            pressPaint.setColor(ColorUtils.setAlphaComponent(dark ? COLOR_WHITE : COLOR_BLACK,
                    Math.round((dark ? 28 : 18) * pressVisual + (dark ? 14 : 10) * pullVisual)));
            canvas.drawRoundRect(pillRect, cachedR, cachedR, pressPaint);
        }

        // Inner top specular lip & outer crisp rim with headroom across breath, press, and pull.
        int lipAlpha = Math.min(255, Math.round(188 + 22 * breath + 20 * pressVisual + 25 * pullVisual));
        innerLipPaint.setAlpha(lipAlpha);
        canvas.drawRoundRect(lipRect, cachedLipR, cachedLipR, innerLipPaint);

        int rimAlpha = Math.min(255, Math.round(200 + 18 * breath + 17 * pressVisual + 20 * pullVisual));
        strokePaint.setAlpha(rimAlpha);
        canvas.drawRoundRect(rimRect, cachedRimR, cachedRimR, strokePaint);
        canvas.restore();

        // Dual-tone engraved upward chevron lifting, perking, and brightening with pull progress.
        float chevNudge = -AndroidUtilities.dpf2(0.42f) * breath
                - AndroidUtilities.dpf2(0.55f) * pressVisual
                - AndroidUtilities.dpf2(2.1f) * pullVisual;
        float chevHalfW = dp(4.5f) + AndroidUtilities.dpf2(0.55f) * pullVisual;
        float chevBottom = AndroidUtilities.dpf2(1.65f) - AndroidUtilities.dpf2(0.25f) * pullVisual;
        float chevTop = AndroidUtilities.dpf2(2.15f) + AndroidUtilities.dpf2(0.30f) * pullVisual;
        float embossOffset = AndroidUtilities.dpf2(0.65f);
        float cx = w * 0.5f - (hasUnread ? dp(5.5f) + AndroidUtilities.dpf2(1.0f) * pullVisual : 0f);
        float chevY = cy + chevNudge;
        chevEmbossPaint.setColor(dark ? 0x48000000 : 0x7AFFFFFF);
        chevPath.rewind();
        chevPath.moveTo(cx - chevHalfW, chevY + chevBottom + embossOffset);
        chevPath.lineTo(cx, chevY - chevTop + embossOffset);
        chevPath.lineTo(cx + chevHalfW, chevY + chevBottom + embossOffset);
        canvas.drawPath(chevPath, chevEmbossPaint);

        int chevAlpha = custom ? 255 : Math.min(255, Math.round(224 + 31 * pullVisual));
        int chevColor = ColorUtils.setAlphaComponent(iconCol, chevAlpha);
        if (pullVisual > 0.005f) {
            int pullTargetCol = dark ? COLOR_WHITE : accent;
            chevColor = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(chevColor, pullTargetCol, (dark ? 0.36f : 0.42f) * pullVisual), chevAlpha);
        }
        chevPaint.setColor(chevColor);
        chevPath.rewind();
        chevPath.moveTo(cx - chevHalfW, chevY + chevBottom);
        chevPath.lineTo(cx, chevY - chevTop);
        chevPath.lineTo(cx + chevHalfW, chevY + chevBottom);
        canvas.drawPath(chevPath, chevPaint);

        // Illuminated 3-layer jewel unread dot with soft breathing radial aura.
        if (hasUnread) {
            float dotX = w * 0.5f + dp(11.5f) + AndroidUtilities.dpf2(2.0f) * pullVisual;
            updateHaloShader(accent);
            float haloR = AndroidUtilities.dpf2(6.2f)
                    * (0.94f + 0.16f * breath + 0.10f * pressVisual + 0.08f * pullVisual);
            haloPaint.setAlpha(Math.min(255,
                    Math.round((dark ? 110 : 88) + 42 * breath + 28 * pressVisual + 24 * pullVisual)));
            canvas.save();
            canvas.translate(dotX, cy);
            canvas.scale(haloR, haloR);
            canvas.drawCircle(0f, 0f, 1f, haloPaint);
            canvas.restore();

            badgePaint.setColor(cachedCutoutCol);
            canvas.drawCircle(dotX, cy, AndroidUtilities.dpf2(3.8f), badgePaint);
            badgePaint.setColor(accent);
            canvas.drawCircle(dotX, cy, AndroidUtilities.dpf2(2.9f), badgePaint);
            badgePaint.setColor(0x82FFFFFF);
            canvas.drawCircle(dotX - AndroidUtilities.dpf2(0.85f), cy - AndroidUtilities.dpf2(0.85f),
                    AndroidUtilities.dpf2(0.85f), badgePaint);
        }

        canvas.restore();

        if (breathing || pressAnimating || pullAnimating) {
            postInvalidateOnAnimation();
        }
    }
}
