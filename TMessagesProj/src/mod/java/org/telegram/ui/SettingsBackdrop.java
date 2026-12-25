package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.ModPreferenceKeys;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SettingsActionInk;
import org.telegram.ui.Components.WallpaperSpring;

import java.lang.ref.WeakReference;

/** Shared, non-interactive wallpaper layer beneath settings content. */
public final class SettingsBackdrop extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {
    public static int getCardTransparency() {
        try {
            return SettingsCardTransparency.clamp(MessagesController.getGlobalMainSettings()
                    .getInt(ModPreferenceKeys.PREF_SETTINGS_CARD_TRANSPARENCY, 0));
        } catch (ClassCastException ignored) {
            return 0;
        }
    }

    public static void setCardTransparency(int percent) {
        final int clamped = SettingsCardTransparency.clamp(percent);
        if (clamped == getCardTransparency()) return;
        MessagesController.getGlobalMainSettings().edit()
                .putInt(ModPreferenceKeys.PREF_SETTINGS_CARD_TRANSPARENCY, clamped).apply();
    }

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
    private boolean managesSectionTransparency;
    private boolean passiveVisibilityOnly;
    private int sectionTransparency;
    private final Paint sectionRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF sectionRimRect = new RectF();
    private final Path sectionRimPath = new Path();
    private final float[] sectionRimRadii = new float[8];
    private final Matrix sectionRimMatrix = new Matrix();
    private LinearGradient sectionRimShader;
    private boolean sectionRimDark;
    private final SharedPreferences.OnSharedPreferenceChangeListener transparencyListener = (prefs, key) -> {
        if (ModPreferenceKeys.PREF_SETTINGS_CARD_TRANSPARENCY.equals(key)) refreshSectionTransparency();
    };

    private org.telegram.messenger.Utilities.Callback<Boolean> lumaWallpaperListener;
    private final WallpaperSpring scrollSpring = new WallpaperSpring();
    private long scrollFrameAt;
    private final RecyclerView.OnScrollListener sectionMotion = new RecyclerView.OnScrollListener() {
        @Override public void onScrolled(RecyclerView view, int dx, int dy) {
            if (view.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) onContentScroll(dy);
        }
    };
    private Drawable nativeWallpaper;
    private WeakReference<Bitmap> nativeLumBitmapRef = new WeakReference<>(null);
    private int nativeLumGenId = -1;
    private int nativeLumColor;
    private boolean nativeLumIsColor;
    private float nativeTopLum = Float.NaN;
    private float nativeBottomLum = Float.NaN;
    private int source = MainScreenBackground.SOURCE_NONE;
    private int scope = MainScreenBackground.SCOPE_SETTINGS;
    private boolean foreground;
    private boolean playing;

    SettingsBackdrop(BaseFragment fragment, Context context, boolean allowLive) {
        super(context);
        this.fragment = fragment;
        this.allowLive = allowLive;
        this.scope = defaultScopeFor(fragment);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
        setClickable(false);
    }

    private static int defaultScopeFor(BaseFragment fragment) {
        if (fragment instanceof ProfileActivity) return MainScreenBackground.SCOPE_PROFILE;
        if (fragment instanceof ContactsActivity) return MainScreenBackground.SCOPE_CONTACTS;
        if (fragment instanceof SettingsActivity
                || fragment instanceof DataSettingsActivity
                || fragment instanceof ThemeActivity
                || fragment instanceof LanguageSelectActivity
                || fragment instanceof NotificationsSettingsActivity
                || fragment instanceof PrivacySettingsActivity
                || fragment instanceof FiltersSetupActivity
                || fragment instanceof SessionsActivity
                || fragment instanceof LiteModeSettingsActivity
                || fragment instanceof UserInfoActivity
                || fragment instanceof StickersActivity) {
            return MainScreenBackground.SCOPE_SETTINGS;
        }
        return MainScreenBackground.SCOPE_MOD;
    }

    void setScope(int scope) {
        if (this.scope == scope) return;
        this.scope = scope;
        refresh();
    }

    public static SettingsBackdrop add(BaseFragment fragment, FrameLayout host, boolean allowLive) {
        final SettingsBackdrop layer = new SettingsBackdrop(fragment, host.getContext(), allowLive);
        host.addView(layer, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return layer;
    }

    public void bindSections(RecyclerListView list) {
        bindSections(list, true);
    }

    void bindSections(RecyclerListView list, boolean manageTransparency) {
        if (sections == list && managesSectionTransparency == manageTransparency && !passiveVisibilityOnly) return;
        if (sections != null) {
            sections.removeOnScrollListener(sectionMotion);
            if (managesSectionTransparency && sectionTransparency != 0) {
                sections.setSectionsBackgroundDrawer(null);
            }
        }
        sectionTransparency = 0;
        managesSectionTransparency = manageTransparency;
        passiveVisibilityOnly = false;
        sections = list;
        if (sections != null && isAttachedToWindow()) sections.addOnScrollListener(sectionMotion);
        refresh();
    }

    /** Passive directory lists keep native cards when hidden or without a wallpaper, never hooking scroll motion. */
    void bindPassiveSections(RecyclerListView list) {
        if (sections == list && passiveVisibilityOnly) return;
        if (sections != null) {
            sections.removeOnScrollListener(sectionMotion);
            if (managesSectionTransparency && sectionTransparency != 0) {
                sections.setSectionsBackgroundDrawer(null);
            }
        }
        sectionTransparency = 0;
        managesSectionTransparency = true;
        passiveVisibilityOnly = true;
        sections = list;
        refresh();
    }

    void setLumaWallpaperListener(org.telegram.messenger.Utilities.Callback<Boolean> listener) {
        lumaWallpaperListener = listener;
        refresh();
    }

    /** Subscribe to the layer actually being painted, including a non-default native wallpaper. */
    void setSelectedWallpaperListener(org.telegram.messenger.Utilities.Callback<Boolean> listener) {
        setLumaWallpaperListener(listener == null ? null : ignored -> listener.run(hasSelectedWallpaper()));
    }

    void onContentScroll(int dy) {
        if (dy == 0 || !isAttachedToWindow() || !isShown()
                || getWindowVisibility() != View.VISIBLE || !allowsScrollMotion()) return;
        if (playing && backdrop != null) {
            backdrop.scroll(dy);
        } else {
            if (!scrollSpring.isMoving(0f)) scrollFrameAt = SystemClock.uptimeMillis();
            final float impulse = dy / (float) Math.max(1, AndroidUtilities.dp(180));
            final float gain = CustomUiConfig.getWallpaperSwipeScale();
            if (Float.isNaN(gain) || Float.isInfinite(gain) || gain <= 0f) return;
            final float direction = CustomUiConfig.isWallpaperParallaxInvert() ? -1f : 1f;
            scrollSpring.addVelocity(Math.max(-.25f, Math.min(.25f, impulse * gain * direction)));
            postInvalidateOnAnimation();
        }
    }

    private boolean allowsScrollMotion() {
        return !MainScreenBackground.isSystemLiveWallpaper(source)
                && (source != MainScreenBackground.SOURCE_NONE || nativeWallpaper != null)
                && CustomUiConfig.isWallpaperSwipeEnabled()
                && CustomUiConfig.getWallpaperSwipeScale() > 0f
                && CustomUiConfig.isWallpaperSpringInertiaEnabled()
                && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    private void clearScrollMotion() {
        scrollSpring.reset();
        scrollFrameAt = 0;
    }

    private float updateScrollMotion(boolean allowed) {
        if (!allowed || !isShown() || getWindowVisibility() != View.VISIBLE || playing) {
            clearScrollMotion();
            return 0f;
        }
        if (!scrollSpring.isMoving(0f)) return 0f;
        final long now = SystemClock.uptimeMillis();
        scrollSpring.step(0f, WallpaperSpring.frameSeconds(scrollFrameAt, now), true);
        scrollFrameAt = now;
        if (scrollSpring.isMoving(0f)) postInvalidateOnAnimation();
        return Math.max(-.6f, Math.min(.6f, scrollSpring.position()));
    }

    void setForegroundActive(boolean active) {
        if (foreground == active) return;
        foreground = active;
        if (!active) clearScrollMotion();
        refresh();
    }

    void refresh() {
        final int previousSource = source;
        final boolean scopeEnabled = MainScreenBackground.isEnabledOnScope(scope);
        source = scopeEnabled ? MainScreenBackground.getSource() : MainScreenBackground.SOURCE_NONE;
        if (previousSource != source) clearScrollMotion();
        nativeWallpaper = scopeEnabled && source == MainScreenBackground.SOURCE_NONE
                && !Theme.DEFAULT_BACKGROUND_SLUG.equals(Theme.getSelectedBackgroundSlug())
                ? Theme.getCachedWallpaperNonBlocking() : null;
        if (nativeWallpaper == null && (source != MainScreenBackground.SOURCE_NONE
                || Theme.DEFAULT_BACKGROUND_SLUG.equals(Theme.getSelectedBackgroundSlug()))) {
            clearNativeSnapshot();
        }
        final boolean attached = isAttachedToWindow();
        final boolean keepProceduralFrame = allowLive && attached && MainScreenBackground.isProceduralLive(source);
        playing = allowLive && foreground && attached && (MainScreenBackground.isProceduralLive(source)
                || (MainScreenBackground.isLiveVideo(source) && MainScreenBackground.hasLiveVideoFile()));
        if ((playing || keepProceduralFrame) && backdrop == null) {
            backdrop = new DialogsBackdrop(fragment, this, super::drawChild);
        }
        if (backdrop != null) {
            if (!playing) backdrop.setPlaying(false, false);
            final int configured = playing || keepProceduralFrame ? source : MainScreenBackground.SOURCE_NONE;
            backdrop.configure(configured, playing);
            if (playing) backdrop.setPlaying(true, false);
        }
        if (sections != null) {
            // Keep the section cards; only remove the gray fill between them when this layer is visible.
            final boolean showBehind = hasSelectedWallpaper() && (!passiveVisibilityOnly || getVisibility() == View.VISIBLE);
            sections.setSectionsDrawBackground(!showBehind);
        }
        refreshSectionTransparency();
        invalidate();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (passiveVisibilityOnly && sections != null) {
            final boolean showBehind = visibility == View.VISIBLE && hasSelectedWallpaper();
            sections.setSectionsDrawBackground(!showBehind);
            refreshSectionTransparency();
        }
    }

    boolean hasLumaWallpaper() {
        return source != MainScreenBackground.SOURCE_NONE && !MainScreenBackground.isSystemLiveWallpaper(source);
    }

    public boolean hasSelectedWallpaper() {
        return nativeWallpaper != null || hasLumaWallpaper();
    }

    private void refreshSectionTransparency() {
        final boolean hasLumaWallpaper = hasLumaWallpaper();
        final boolean layerVisible = !passiveVisibilityOnly || getVisibility() == View.VISIBLE;
        if (managesSectionTransparency && sections != null) {
            final int percent = hasLumaWallpaper && layerVisible ? getCardTransparency() : 0;
            if (sectionTransparency != percent) {
                final boolean replaceDrawer = (sectionTransparency == 0) != (percent == 0);
                sectionTransparency = percent;
                if (replaceDrawer) {
                    final RecyclerListView list = sections;
                    sectionRimPaint.setStyle(Paint.Style.STROKE);
                    list.setSectionsBackgroundDrawer(percent == 0 ? null : (canvas, rect, top, bottom, alpha) -> {
                        if (rect == null || Float.isNaN(alpha) || Float.isInfinite(alpha) || alpha <= 0f) return;
                        float safeAlpha = Math.min(1f, alpha);
                        final Theme.ResourcesProvider provider = fragment.getResourceProvider();
                        final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
                        final int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
                        final float safeOpacity = SettingsActionInk.cardOpacity(surface, ink, sectionTransparency);
                        list.drawBackgroundRect(canvas, rect, top, bottom, safeAlpha * safeOpacity);
                        if (rect.width() > 0 && rect.height() > 0 && safeAlpha > 0.02f) {
                            final boolean dark = provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
                            final float sw = AndroidUtilities.dpf2(0.65f);
                            if (sectionRimShader == null || sectionRimDark != dark) {
                                sectionRimDark = dark;
                                sectionRimShader = new LinearGradient(0f, 0f, 0f, 1f,
                                        dark ? new int[]{0x34FFFFFF, 0x16FFFFFF, 0x0CFFFFFF}
                                                : new int[]{0x0C000000, 0x12000000, 0x1C000000},
                                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                            }
                            sectionRimMatrix.setScale(1f, Math.max(1f, rect.height()));
                            sectionRimMatrix.postTranslate(0f, rect.top);
                            sectionRimShader.setLocalMatrix(sectionRimMatrix);
                            sectionRimPaint.setStrokeWidth(sw);
                            sectionRimPaint.setShader(sectionRimShader);
                            sectionRimPaint.setColor(Color.WHITE);
                            sectionRimPaint.setAlpha(Math.round(255f * safeAlpha));
                            sectionRimRect.set(rect);
                            sectionRimRect.inset(sw * 0.5f, sw * 0.5f);
                            if (top <= 0 && bottom <= 0) {
                                canvas.drawRect(sectionRimRect, sectionRimPaint);
                            } else if (top == bottom) {
                                final float r = Math.max(0f, top - sw * 0.5f);
                                canvas.drawRoundRect(sectionRimRect, r, r, sectionRimPaint);
                            } else {
                                sectionRimPath.rewind();
                                sectionRimRadii[0] = sectionRimRadii[1] = sectionRimRadii[2] = sectionRimRadii[3] = Math.max(0f, top - sw * 0.5f);
                                sectionRimRadii[4] = sectionRimRadii[5] = sectionRimRadii[6] = sectionRimRadii[7] = Math.max(0f, bottom - sw * 0.5f);
                                sectionRimPath.addRoundRect(sectionRimRect, sectionRimRadii, Path.Direction.CW);
                                canvas.drawPath(sectionRimPath, sectionRimPaint);
                            }
                        }
                    });
                } else {
                    sections.invalidate();
                }
            }
        }
        if (lumaWallpaperListener != null) lumaWallpaperListener.run(hasLumaWallpaper);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (sections != null) {
            sections.removeOnScrollListener(sectionMotion);
            if (!passiveVisibilityOnly) sections.addOnScrollListener(sectionMotion);
        }
        final NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.addObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.addObserver(this, NotificationCenter.didSetNewWallpapper);
        center.addObserver(this, NotificationCenter.didSetNewTheme);
        MessagesController.getGlobalMainSettings().registerOnSharedPreferenceChangeListener(transparencyListener);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        if (sections != null) sections.removeOnScrollListener(sectionMotion);
        clearScrollMotion();
        final NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.removeObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.removeObserver(this, NotificationCenter.didSetNewWallpapper);
        center.removeObserver(this, NotificationCenter.didSetNewTheme);
        MessagesController.getGlobalMainSettings().unregisterOnSharedPreferenceChangeListener(transparencyListener);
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
        final int tintSurface = fragment.getThemedColor(Theme.key_windowBackgroundWhite);
        final boolean scrollAllowed = !playing && allowsScrollMotion();
        final float scroll = updateScrollMotion(scrollAllowed);
        if (source == MainScreenBackground.SOURCE_NONE) {
            if (nativeWallpaper == null || !drawNativeWallpaper(canvas, width, height, scroll, scrollAllowed)) {
                canvas.drawColor(surface);
                return;
            }
            canvas.drawColor((surface & 0x00ffffff) | 0xb8000000);
            final Theme.ResourcesProvider provider = fragment.getResourceProvider();
            DialogsBackdrop.drawEdgeVignette(canvas, width, height, tintSurface,
                    provider != null ? provider.isDark() : Theme.isCurrentThemeDark(), 2,
                    surface, 0xb8 / 255f, nativeTopLum, nativeBottomLum);
        } else if (playing || (allowLive && backdrop != null
                && MainScreenBackground.isProceduralLive(source) && backdrop.configuredSource() == source)) {
            backdrop.draw(canvas, source, false);
        } else if (MainScreenBackground.isSystemLiveWallpaper(source)) {
            // The chat tab owns OS wallpaper flags; do not fight it during pager transitions.
            canvas.drawColor(surface);
            return;
        } else {
            // Keep photos and passive video stills independent of chat viewport dimensions.
            canvas.drawColor(surface);
            MainScreenBackground.drawSettingsBackground(canvas, width, height, source, scroll, backdropReady);
            final Theme.ResourcesProvider provider = fragment.getResourceProvider();
            final boolean dark = provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
            final int transparencyStep = MainScreenBackground.getTransparencyStep();
            final int blurStep = MainScreenBackground.getBlurStep();
            MainScreenBackground.drawWallpaperFinish(canvas, getContext(), width, height, tintSurface,
                    dark, transparencyStep, blurStep, source, MainScreenBackground.getStyle(), 0f, scroll);
            DialogsBackdrop.sampleSourceLuminance(source, backdropReady);
            final float scrimAlpha = MainScreenBackground.getAdaptiveScrimAlpha(
                    getContext(), dark, transparencyStep, blurStep, false) / 255f;
            DialogsBackdrop.drawEdgeVignette(canvas, width, height, tintSurface, dark, transparencyStep,
                    tintSurface, scrimAlpha,
                    DialogsBackdrop.sampledTopLumFor(source), DialogsBackdrop.sampledBottomLumFor(source));
        }
    }

    private boolean drawNativeWallpaper(Canvas canvas, int width, int height, float scroll, boolean scrollAllowed) {
        if (nativeWallpaper instanceof ColorDrawable) {
            final int color = ((ColorDrawable) nativeWallpaper).getColor();
            canvas.drawColor(color);
            if (!nativeLumIsColor || nativeLumColor != color) {
                nativeLumIsColor = true;
                nativeLumColor = color;
                nativeLumGenId = -1;
                nativeTopLum = nativeBottomLum = DialogsBackdrop.colorLuminance(color);
            }
            return true;
        }
        final Bitmap bitmap;
        if (nativeWallpaper instanceof BitmapDrawable) {
            bitmap = ((BitmapDrawable) nativeWallpaper).getBitmap();
        } else {
            bitmap = snapshot(nativeWallpaper, width, height);
        }
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0
                || !canvas.isHardwareAccelerated() && android.os.Build.VERSION.SDK_INT >= 26
                && bitmap.getConfig() == Bitmap.Config.HARDWARE) return false;
        final int genId = bitmap.getGenerationId();
        if (nativeLumIsColor || nativeLumBitmapRef.get() != bitmap || nativeLumGenId != genId) {
            nativeLumIsColor = false;
            nativeLumGenId = genId;
            nativeLumBitmapRef = new WeakReference<>(bitmap);
            nativeTopLum = DialogsBackdrop.sampleBitmapBandLuminance(bitmap, true);
            nativeBottomLum = DialogsBackdrop.sampleBitmapBandLuminance(bitmap, false);
        }
        final float overscan = scrollAllowed ? .025f : 0f;
        final float scale = Math.max(width / (float) bitmap.getWidth(), height / (float) bitmap.getHeight()) * (1f + 2f * overscan);
        final float scaledW = bitmap.getWidth() * scale, scaledH = bitmap.getHeight() * scale;
        final float left = (width - scaledW) * .5f;
        final float top = (height - scaledH) * .5f - height * overscan * scroll;
        imageRect.set(left, top, left + scaledW, top + scaledH);
        canvas.drawBitmap(bitmap, null, imageRect, imagePaint);
        return true;
    }

    /** Drop the shared static reference safely (without recycling mid-frame display lists). */
    private static void clearNativeSnapshot() {
        if (nativeSnapshot != null) {
            nativeSnapshot = null;
            snapshotSource.clear();
            snapshotWidth = snapshotHeight = 0;
        }
    }

    /** At most one low-resolution snapshot, shared across settings screens on the UI thread. */
    private static Bitmap snapshot(Drawable wallpaper, int width, int height) {
        if (width <= 0 || height <= 0) return null;
        final float scale = Math.min(1f, 480f / Math.max(width, height));
        final int w = Math.max(1, Math.round(width * scale)), h = Math.max(1, Math.round(height * scale));
        if (wallpaper == snapshotSource.get() && w == snapshotWidth && h == snapshotHeight
                && (nativeSnapshot == null || !nativeSnapshot.isRecycled())) {
            return nativeSnapshot;
        }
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
