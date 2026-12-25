package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.view.Window;
import android.view.WindowManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ActivityWindowEmptyBackgroundDrawable;
import org.telegram.ui.Components.orbit.OrbitalScene;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class MainScreenBackground {

    public static final int SOURCE_NONE = 0;
    public static final int SOURCE_CUSTOM_PHOTO = 1;
    public static final int SOURCE_PRESET_MOUNTAINS = 2;
    public static final int SOURCE_LIVE_VIDEO = 8;
    public static final int SOURCE_LIVE_SUPER_SATURN = 12;
    public static final int SOURCE_LIVE_SUPER_MARS = 13;
    public static final int SOURCE_SYSTEM_LIVE = 15;
    public static final int SOURCE_LIVE_BLACK_HOLE = 26;
    public static final int SOURCE_PRESET_WINTER_AURORA = 28;
    public static final int SOURCE_PRESET_WINTER_CABIN = 29;

    public static final int STYLE_NORMAL = 0;
    public static final int STYLE_NARROW_STRIPES = 1;
    public static final int STYLE_WIDE_STRIPES = 2;

    public static final int SCOPE_HOME = 0;
    public static final int SCOPE_SETTINGS = 1;
    public static final int SCOPE_PROFILE = 2;
    public static final int SCOPE_MOD = 3;
    public static final int SCOPE_CONTACTS = 4;
    public static final int STYLE_LIGHT = 3;
    public static final int STYLE_GRID = 4;
    public static final int STYLE_LIQUID = 5;

    public static final int GLASS_MAX_EDGE = 1600;
    public static final int MAX_STEP = 5;

    private static final String PREF_VERSION = "fork_main_bg_version";

    private static final String FILE_NAME = "fork_main_bg.jpg";
    private static final String DRAFT_FILE_NAME = "fork_main_bg_draft.jpg";
    private static final String LIVE_VIDEO_FILE_NAME = "fork_main_live_bg.mp4";
    private static final String DRAFT_LIVE_VIDEO_FILE_NAME = "fork_main_live_bg_draft.mp4";
    private static final long MAX_VIDEO_IMPORT_BYTES = WallpaperVideoImport.MAX_BYTES;

    private static final int[] SURFACE_ALPHAS_DARK = {236, 194, 152, 112, 74, 38};
    private static final int[] SURFACE_ALPHAS_LIGHT = {244, 206, 168, 130, 94, 60};
    private static final float[] UI_ALPHAS = {1.0f, 1.0f, 1.0f, 1.0f, 0.99f, 0.98f};
    private static final float[] BLUR_FRACTIONS = {0f, 0.009f, 0.018f, 0.030f, 0.044f, 0.060f};

    private static volatile boolean systemWallpaperWindowActive = false;

    public static String getClientTitle() {
        String custom = LocalStyleLabel.clean(getCustomClientTitleRaw());
        if (!TextUtils.isEmpty(custom)) {
            return custom;
        }
        if (org.telegram.messenger.BuildConfig.PERSONAL_BUILD) return "Luma";
        String appName = LocaleController.getString(R.string.AppName);
        return !TextUtils.isEmpty(appName) ? appName : "Fork Client";
    }

    public static String getCustomClientTitleRaw() {
        return optionalHomeString(PREF_CLIENT_TITLE);
    }

    public static void setClientTitle(String title) {
        SharedPreferences p = prefs();
        if (p == null) return;
        String trimmed = LocalStyleLabel.clean(title);
        SharedPreferences.Editor ed = p.edit();
        if (TextUtils.isEmpty(trimmed)) {
            ed.remove(PREF_CLIENT_TITLE);
        } else {
            ed.putString(PREF_CLIENT_TITLE, trimmed);
        }
        ed.apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
    }

    public static boolean isCrossWindowBlurSupported(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context == null) {
            return false;
        }
        try {
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (RuntimeException e) {
            FileLog.e(e);
            return false;
        }
    }

    /**
     * Centralized window lifecycle manager for System Live Wallpaper passthrough.
     * Strictly guarantees opaque window format whenever the Chats main screen is not sole foreground.
     */
    public static void syncSystemWallpaperWindow(Activity activity, boolean enable, int blurStep) {
        if (activity == null || activity.getWindow() == null) {
            return;
        }
        Window window = activity.getWindow();
        if (enable) {
            boolean hasFlag = (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER) != 0;
            boolean hasTransparentBg = window.getDecorView() != null
                    && window.getDecorView().getBackground() instanceof ColorDrawable
                    && ((ColorDrawable) window.getDecorView().getBackground()).getColor() == Color.TRANSPARENT;
            if (!systemWallpaperWindowActive || !hasFlag || !hasTransparentBg) {
                systemWallpaperWindowActive = true;
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setFormat(PixelFormat.TRANSLUCENT);
                if (window.getDecorView() != null) {
                    window.getDecorView().invalidate();
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    int radius = (blurStep > 0 && isCrossWindowBlurSupported(activity)) ? AndroidUtilities.dp(blurStep * 8f) : 0;
                    window.setBackgroundBlurRadius(radius);
                } catch (RuntimeException e) {
                    FileLog.e(e);
                }
            }
        } else {
            boolean hasFlag = (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER) != 0;
            if (systemWallpaperWindowActive || hasFlag) {
                systemWallpaperWindowActive = false;
                window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                window.setBackgroundDrawable(new ActivityWindowEmptyBackgroundDrawable());
                window.setFormat(PixelFormat.OPAQUE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        window.setBackgroundBlurRadius(0);
                    } catch (RuntimeException e) {
                        FileLog.e(e);
                    }
                }
                if (window.getDecorView() != null) {
                    window.getDecorView().invalidate();
                }
            }
        }
    }

    private static final Object LOCK = new Object();
    private static final class BackdropCache {
        Bitmap bitmap;
        BackdropRenderKey key, pending;
        java.util.ArrayList<Runnable> pendingCallbacks;
    }
    private static final BackdropCache home = new BackdropCache();
    private static final BackdropCache chat = new BackdropCache();
    private static final BackdropCache settings = new BackdropCache();
    private static final Paint drawPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final class DrawScratch {
        final Rect src = new Rect();
        final Rect dstRect = new Rect();
        final RectF dst = new RectF();
        final Matrix matrix = new Matrix();
    }
    private static final ThreadLocal<DrawScratch> DRAW_SCRATCH = new ThreadLocal<DrawScratch>() {
        @Override
        protected DrawScratch initialValue() {
            return new DrawScratch();
        }
    };

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext == null ? null : MessagesController.getGlobalMainSettings();
    }

    public static int clampStep(int step) {
        return Math.max(0, Math.min(MAX_STEP, step));
    }

    public static File getCustomPhotoFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), FILE_NAME);
    }

    public static File getDraftPhotoFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), DRAFT_FILE_NAME);
    }

    public static boolean hasCustomPhotoFile() {
        return getCustomPhotoFile().exists();
    }

    public static File getLiveVideoFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), LIVE_VIDEO_FILE_NAME);
    }

    public static File getDraftLiveVideoFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), DRAFT_LIVE_VIDEO_FILE_NAME);
    }

    public static boolean hasLiveVideoFile() {
        File f = getLiveVideoFile();
        return f.exists() && f.length() > 0;
    }

    public static boolean isLiveWallpaper() {
        return isLiveWallpaper(getSource());
    }

    public static boolean isLiveWallpaper(int source) {
        return isLiveVideo(source) || isSystemLiveWallpaper(source) || isProceduralLive(source);
    }

    public static boolean isLiveVideo() {
        return isLiveVideo(getSource());
    }

    public static boolean isLiveVideo(int source) {
        return source == SOURCE_LIVE_VIDEO;
    }

    public static boolean isProceduralLive() {
        return isProceduralLive(getSource());
    }

    public static boolean isProceduralLive(int source) {
        return isOrbitalScene(source);
    }

    public static boolean isOrbitalScene(int source) {
        return source == SOURCE_LIVE_BLACK_HOLE || source == SOURCE_LIVE_SUPER_MARS
                || source == SOURCE_LIVE_SUPER_SATURN;
    }

    public static boolean isSystemLiveWallpaper() {
        return isSystemLiveWallpaper(getSource());
    }

    public static boolean isSystemLiveWallpaper(int source) {
        return source == SOURCE_SYSTEM_LIVE;
    }

    // Source IDs are persisted. Preserve imported media and migrate retired presets in place.
    static int resolveSource(int raw) {
        if (raw >= 3 && raw <= 7) return SOURCE_PRESET_MOUNTAINS;
        if ((raw >= 9 && raw <= 11) || raw == 14 || (raw >= 16 && raw <= 25) || raw == 27) {
            return SOURCE_LIVE_SUPER_SATURN;
        }
        return raw;
    }

    public static int getSource() {
        int s = resolveSource(optionalHomeInt(PREF_SOURCE, SOURCE_NONE));
        switch (s) {
            case SOURCE_CUSTOM_PHOTO: case SOURCE_PRESET_MOUNTAINS: case SOURCE_LIVE_VIDEO:
            case SOURCE_LIVE_SUPER_SATURN: case SOURCE_LIVE_SUPER_MARS:
            case SOURCE_SYSTEM_LIVE: case SOURCE_LIVE_BLACK_HOLE:
            case SOURCE_PRESET_WINTER_AURORA: case SOURCE_PRESET_WINTER_CABIN:
                break;
            default:
                // A wallpaper from a newer client must not expose a blank or transparent screen.
                // Keep the stored source and imported wallpaper for a future compatible version.
                return SOURCE_NONE;
        }
        if (s == SOURCE_CUSTOM_PHOTO && !hasCustomPhotoFile()) {
            return SOURCE_NONE;
        }
        if (s == SOURCE_LIVE_VIDEO && !hasLiveVideoFile()) {
            return SOURCE_NONE;
        }
        return s;
    }

    public static boolean isActive() {
        return getSource() != SOURCE_NONE;
    }

    private static String scopePrefKey(int scope) {
        switch (scope) {
            case SCOPE_HOME: return PREF_SHOW_ON_HOME;
            case SCOPE_SETTINGS: return PREF_SHOW_ON_SETTINGS;
            case SCOPE_PROFILE: return PREF_SHOW_ON_PROFILE;
            case SCOPE_MOD: return PREF_SHOW_ON_MOD;
            case SCOPE_CONTACTS: return PREF_SHOW_ON_CONTACTS;
            default: return null;
        }
    }

    public static boolean isEnabledOnScope(int scope) {
        final String key = scopePrefKey(scope);
        SharedPreferences p = prefs();
        if (key == null || p == null) return true;
        try {
            return p.getBoolean(key, true);
        } catch (ClassCastException ignored) {
            return true;
        }
    }

    public static void setEnabledOnScope(int scope, boolean enabled) {
        final String key = scopePrefKey(scope);
        SharedPreferences p = prefs();
        if (key == null || p == null) return;
        p.edit().putBoolean(key, enabled).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static int getSourceForScope(int scope) {
        return isEnabledOnScope(scope) ? getSource() : SOURCE_NONE;
    }

    public static int getBlurStep() {
        return clampStep(optionalHomeInt(PREF_BLUR, 0));
    }

    public static int getTransparencyStep() {
        return clampStep(optionalHomeInt(PREF_TRANSPARENCY, 3));
    }

    public static int getStyle() {
        int style = optionalHomeInt(PREF_STYLE, STYLE_NORMAL);
        return Math.max(STYLE_NORMAL, Math.min(STYLE_LIQUID, style));
    }

    public static boolean isZoom() {
        return optionalHomeSwitch(PREF_ZOOM);
    }

    private static int optionalHomeInt(String key, int fallback) {
        SharedPreferences p = prefs();
        if (p == null) return fallback;
        try { return p.getInt(key, fallback); }
        catch (ClassCastException oldType) { return fallback; }
    }

    private static String optionalHomeString(String key) {
        SharedPreferences p = prefs();
        if (p == null) return "";
        try {
            String result = p.getString(key, "");
            return result == null ? "" : result;
        } catch (ClassCastException oldType) { return ""; }
    }

    private static boolean optionalHomeSwitch(String key) {
        SharedPreferences p = prefs();
        if (p == null) return false;
        try {
            return p.getBoolean(key, false);
        } catch (ClassCastException oldOrMalformedValue) {
            return false;
        }
    }

    public static boolean isFolderCarouselEnabled() {
        return optionalHomeSwitch(PREF_FOLDER_CAROUSEL);
    }

    public static void setFolderCarouselEnabled(boolean enabled) {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().putBoolean(PREF_FOLDER_CAROUSEL, enabled).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static boolean isAutoHideBarsEnabled() {
        return optionalHomeSwitch(PREF_AUTO_HIDE_BARS);
    }

    public static void setAutoHideBarsEnabled(boolean enabled) {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().putBoolean(PREF_AUTO_HIDE_BARS, enabled).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setTransparencyStep(int step) {
        SharedPreferences p = prefs();
        if (p == null) return;
        int clamped = clampStep(step);
        if (clamped == getTransparencyStep() && isActive()) return;
        SharedPreferences.Editor ed = p.edit().putInt(PREF_TRANSPARENCY, clamped);
        if (getSource() == SOURCE_NONE) {
            ed.putInt(PREF_SOURCE, SOURCE_PRESET_MOUNTAINS);
        }
        ed.apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setBlurStep(int step) {
        SharedPreferences p = prefs();
        if (p == null) return;
        int clamped = clampStep(step);
        if (clamped == getBlurStep() && isActive()) return;
        SharedPreferences.Editor ed = p.edit().putInt(PREF_BLUR, clamped);
        if (getSource() == SOURCE_NONE) {
            ed.putInt(PREF_SOURCE, SOURCE_PRESET_MOUNTAINS);
        }
        ed.apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    // Quick adjustments in the studio must leave the editor's draft media alone.
    public static void setPreset(int source) {
        SharedPreferences p = prefs();
        if (p == null) return;
        if ((!isOrbitalScene(source) && !isStaticPreset(source)) || source == getSource()) return;
        p.edit().putInt(PREF_SOURCE, source).putLong(PREF_VERSION, System.currentTimeMillis()).apply();
        invalidateCache();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setStyle(int style) {
        SharedPreferences p = prefs();
        if (p == null) return;
        style = Math.max(STYLE_NORMAL, Math.min(STYLE_LIQUID, style));
        if (style == getStyle()) return;
        p.edit().putInt(PREF_STYLE, style).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static Bitmap getCachedMainBitmap() {
        synchronized (LOCK) {
            return home.bitmap != null && !home.bitmap.isRecycled() ? home.bitmap : null;
        }
    }

    public static void loadAmbientBackdropAsync(int outW, int outH, Utilities.Callback<Bitmap> onLoaded) {
        if (onLoaded == null) {
            return;
        }
        int src = getSource();
        int effectiveSource = src == SOURCE_NONE ? SOURCE_PRESET_MOUNTAINS : src;
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap result = null;
            try {
                Bitmap base = loadBaseBitmap(effectiveSource, false, Math.max(160, outW), Math.max(240, outH));
                if (base != null) {
                    result = renderWallpaperBase(base, Math.max(120, outW), Math.max(180, outH), 5, STYLE_NORMAL, true);
                    if (result != base && !base.isRecycled()) {
                        base.recycle();
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            Bitmap finalBmp = result;
            AndroidUtilities.runOnUIThread(() -> onLoaded.run(finalBmp));
        });
    }

    public static long getVersion() {
        SharedPreferences p = prefs();
        if (p == null) return 0L;
        try { return p.getLong(PREF_VERSION, 0L); }
        catch (ClassCastException oldType) { return 0L; }
    }

    public static int getSurfaceAlpha() {
        return getSurfaceAlpha(getTransparencyStep());
    }

    public static int getSurfaceAlpha(int transparencyStep) {
        boolean dark = Theme.isCurrentThemeDark();
        int step = clampStep(transparencyStep);
        return dark ? SURFACE_ALPHAS_DARK[step] : SURFACE_ALPHAS_LIGHT[step];
    }

    public static int getAdaptiveScrimAlpha(Context context, boolean darkTheme, int transparencyStep, int blurStep, boolean systemLive) {
        int step = clampStep(transparencyStep);
        int base = darkTheme ? SURFACE_ALPHAS_DARK[step] : SURFACE_ALPHAS_LIGHT[step];
        if (systemLive && blurStep > 0 && !isCrossWindowBlurSupported(context)) {
            base = Math.min(238, base + clampStep(blurStep) * 10);
        }
        return base;
    }

    public static float getUiAlpha() {
        return getUiAlpha(getTransparencyStep());
    }

    public static float getUiAlpha(int transparencyStep) {
        return UI_ALPHAS[clampStep(transparencyStep)];
    }

    public static float getTransparencyFraction() {
        return clampStep(getTransparencyStep()) / (float) MAX_STEP;
    }

    public static boolean saveConfig(int source, int blurStep, int transparencyStep, int style, boolean zoom, boolean hasNewMedia) {
        return saveConfig(source, blurStep, transparencyStep, style, zoom, isFolderCarouselEnabled(), hasNewMedia);
    }

    public static boolean saveConfig(int source, int blurStep, int transparencyStep, int style, boolean zoom, boolean folderCarousel, boolean hasNewMedia) {
        return saveConfig(source, blurStep, transparencyStep, style, zoom, folderCarousel, isAutoHideBarsEnabled(), hasNewMedia);
    }

    public static boolean saveConfig(int source, int blurStep, int transparencyStep, int style, boolean zoom, boolean folderCarousel, boolean autoHideBars, boolean hasNewMedia) {
        if (hasNewMedia && source == SOURCE_CUSTOM_PHOTO) {
            if (!WallpaperDraftCommit.replace(getDraftPhotoFile(), getCustomPhotoFile())) return false;
            discardDraftVideo();
        } else if (hasNewMedia && source == SOURCE_LIVE_VIDEO) {
            if (!WallpaperDraftCommit.replace(getDraftLiveVideoFile(), getLiveVideoFile())) return false;
            discardDraftPhoto();
        }
        // A settings-only save can be made from a different editor. Its
        // close handler cleans up only the files belonging to that editor.
        SharedPreferences p = prefs();
        if (p == null) return false;
        long newVersion = System.currentTimeMillis();
        p.edit()
                .putInt(PREF_SOURCE, resolveSource(source))
                .putInt(PREF_BLUR, clampStep(blurStep))
                .putInt(PREF_TRANSPARENCY, clampStep(transparencyStep))
                .putInt(PREF_STYLE, Math.max(STYLE_NORMAL, Math.min(STYLE_LIQUID, style)))
                .putBoolean(PREF_ZOOM, zoom)
                .putBoolean(PREF_FOLDER_CAROUSEL, folderCarousel)
                .putBoolean(PREF_AUTO_HIDE_BARS, autoHideBars)
                .putLong(PREF_VERSION, newVersion)
                .apply();
        invalidateCache();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        return true;
    }

    public static void invalidateCache() {
        synchronized (LOCK) {
            home.bitmap = chat.bitmap = settings.bitmap = null;
            home.key = chat.key = settings.key = null;
            home.pending = chat.pending = settings.pending = null;
            home.pendingCallbacks = chat.pendingCallbacks = settings.pendingCallbacks = null;
        }
    }

    public interface DraftImportOwner {
        boolean isCurrent();
    }

    // Only the UI thread can decide which preview still belongs to the editor.
    // Keep each worker's bytes separate until the matching preview can be shown.
    private static void deliverDraftImport(File part, File draft, Bitmap preview,
                                           DraftImportOwner owner, Utilities.Callback<Bitmap> onLoaded) {
        AndroidUtilities.runOnUIThread(() -> {
            boolean published = false;
            try {
                if (onLoaded == null || !owner.isCurrent()) return;
                published = preview != null && part != null && WallpaperDraftCommit.replace(part, draft);
                onLoaded.run(published ? preview : null);
            } finally {
                if (!published && part != null) part.delete();
            }
        });
    }

    public static void saveDraftPhotoFromUri(Uri uri, DraftImportOwner owner, Utilities.Callback<Bitmap> onLoaded) {
        Utilities.globalQueue.postRunnable(() -> {
            File draft = getDraftPhotoFile();
            File part = null;
            Bitmap loaded = null;
            try {
                loaded = ImageLoader.loadBitmap(null, uri, 1440, 1440, true);
                if (loaded != null) {
                    File parent = draft.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    part = File.createTempFile("lw_photo_", ".jpg", parent);
                    try (FileOutputStream out = new FileOutputStream(part)) {
                        // A failed encoder may have produced partial bytes.
                        if (!loaded.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                            if (!loaded.isRecycled()) loaded.recycle();
                            loaded = null;
                        }
                        out.flush();
                    }
                }
            } catch (IOException | RuntimeException e) {
                FileLog.e(e);
                if (loaded != null && !loaded.isRecycled()) loaded.recycle();
                loaded = null;
            }
            deliverDraftImport(part, draft, loaded, owner, onLoaded);
        });
    }

    public static void discardDraftPhoto() {
        File draft = getDraftPhotoFile();
        if (draft.exists()) {
            draft.delete();
        }
    }

    public static void discardDraftVideo() {
        File draft = getDraftLiveVideoFile();
        if (draft.exists()) {
            draft.delete();
        }
    }

    public static boolean isVideoUri(Context context, Uri uri) {
        if (uri == null) {
            return false;
        }
        try {
            if (context != null) {
                ContentResolver cr = context.getContentResolver();
                String mime = cr != null ? cr.getType(uri) : null;
                if (!TextUtils.isEmpty(mime)) {
                    return mime.startsWith("video/");
                }
            }
        } catch (SecurityException | IllegalArgumentException e) {
            FileLog.e(e);
        }
        String path = uri.toString().toLowerCase();
        return path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mov") || path.endsWith(".mkv") || path.endsWith(".m4v");
    }

    public static void saveDraftVideoFromUri(Context context, Uri uri, DraftImportOwner owner, Utilities.Callback<Bitmap> onLoaded) {
        Utilities.globalQueue.postRunnable(() -> {
            File draft = getDraftLiveVideoFile();
            File part = null;
            Bitmap thumb = null;
            try {
                ContentResolver cr = (context != null ? context : ApplicationLoader.applicationContext).getContentResolver();
                part = File.createTempFile("lw_video_", ".mp4", draft.getParentFile());
                long total = 0;
                try (InputStream in = cr.openInputStream(uri);
                     OutputStream out = new FileOutputStream(part)) {
                    if (in != null) {
                        byte[] buf = new byte[32768];
                        int len;
                        while ((len = in.read(buf)) != -1) {
                            if (len == 0) throw new IOException("Incomplete video stream");
                            total += len;
                            if (total > MAX_VIDEO_IMPORT_BYTES) {
                                throw new IllegalStateException("Video exceeds limit");
                            }
                            out.write(buf, 0, len);
                        }
                        out.flush();
                    }
                }
                // A failed decode must leave the currently selected draft untouched.
                if (total > 0) thumb = extractVideoFirstFrame(part);
            } catch (Throwable e) {
                FileLog.e(e);
                thumb = null;
            }
            deliverDraftImport(part, draft, thumb, owner, onLoaded);
        });
    }

    public static Bitmap extractVideoFirstFrame(File file) {
        if (file == null || !file.exists()) {
            return null;
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            Bitmap frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) {
                frame = retriever.getFrameAtTime(-1);
            }
            return frame;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        } finally {
            try {
                retriever.release();
            } catch (IOException | RuntimeException e) {
                FileLog.e(e);
            }
        }
    }

    public static void drawBackground(Canvas canvas, int width, int height, int source, Runnable invalidateCallback) {
        drawBackgroundWithParallax(canvas, width, height, source, 0f, 0f, invalidateCallback);
    }

    /** A separate shared cache keeps differently sized settings and chat surfaces from invalidating each other. */
    public static void drawSettingsBackground(Canvas canvas, int width, int height, int source, float scrollParallax, Runnable invalidateCallback) {
        drawPhoto(canvas, width, height, source, 0f, scrollParallax, invalidateCallback, getStyle(), getBlurStep(), settings);
    }

    /** Keep a fixed crop while a swipe settles, with enough space to pan in either direction. */
    public static void positionBackground(Rect source, RectF target, int width, int height, float px, float py) {
        if (source == null || target == null || source.width() <= 0 || source.height() <= 0
                || width <= 0 || height <= 0) {
            if (target != null) target.setEmpty();
            return;
        }
        float rawGain = CustomUiConfig.getWallpaperSwipeScale();
        float gain = Float.isNaN(rawGain) ? 0f : Math.min(1.8f, Math.max(0f, rawGain));
        float extra = gain * .045f;
        float fill = Math.max(width / (float) source.width(), height / (float) source.height()) * (1f + 2f * extra);
        float w = source.width() * fill, h = source.height() * fill;
        float safePx = Float.isNaN(px) ? 0f : Math.max(-1f, Math.min(1f, px));
        float safePy = Float.isNaN(py) ? 0f : Math.max(-1f, Math.min(1f, py));
        float x = (width - w) * .5f - width * extra * safePx;
        float y = (height - h) * .5f - height * extra * safePy;
        target.set(x, y, x + w, y + h);
    }

    public static void drawBackgroundWithParallax(Canvas canvas, int width, int height, int source, float parallaxX, float parallaxY, Runnable invalidateCallback) {
        drawPhoto(canvas, width, height, source, parallaxX, parallaxY, invalidateCallback, getStyle(), getBlurStep(), home);
    }

    /** The chat transition can show both surfaces; their size-dependent render jobs must not cancel each other. */
    public static void drawInheritedChatWallpaper(Canvas canvas, int width, int height, int source,
                                                   float px, float py, Runnable ready) {
        final int style = getStyle();
        drawPhoto(canvas, width, height, source, px, py, ready, style, getBlurStep(), chat);
        if (isPhoto(source)) positionGlass(canvas, width, height, style, px, py);
    }

    public static boolean isWinterPreset(int source) {
        return source == SOURCE_PRESET_WINTER_AURORA || source == SOURCE_PRESET_WINTER_CABIN;
    }

    public static boolean isStaticPreset(int source) {
        return source == SOURCE_PRESET_MOUNTAINS || isWinterPreset(source);
    }

    public static boolean isPhoto(int source) {
        return source == SOURCE_CUSTOM_PHOTO || isStaticPreset(source);
    }

    private static void drawPhoto(Canvas canvas, int width, int height, int source, float parallaxX, float parallaxY,
                                  Runnable invalidateCallback, int style, int blur, BackdropCache cache) {
        if (canvas == null || width <= 0 || height <= 0 || source == SOURCE_NONE) return;
        boolean zoom = isZoom();
        long version = getVersion();

        int maxDim = style != STYLE_NORMAL ? GLASS_MAX_EDGE
                : source == SOURCE_PRESET_MOUNTAINS && blur <= 1 ? 1600 : 768;
        float scale = Math.min(1f, maxDim / (float) Math.max(width, height));
        int renderW = Math.max(64, Math.round(width * scale));
        int renderH = Math.max(64, Math.round(height * scale));

        Bitmap bmpToDraw;
        BackdropRenderKey request = null;
        synchronized (LOCK) {
            // The chat slot is shared by adjacent dialogs. A resize may borrow a matching frame,
            // but never show an old refraction (e.g. Liquid while the user now selected Normal).
            bmpToDraw = cache != chat || BackdropRenderKey.sameAppearance(cache.key, source, version, blur, style, zoom)
                    ? cache.bitmap : null;
            if (cache != chat) {
                // Borrow a matching frame across Home <-> Settings so switching screens never flashes blank or stale.
                BackdropCache peer = cache == settings ? home : settings;
                boolean cacheMatches = BackdropRenderKey.sameAppearance(cache.key, source, version, blur, style, zoom);
                if ((!cacheMatches || bmpToDraw == null) && peer.bitmap != null && !peer.bitmap.isRecycled()
                        && BackdropRenderKey.sameAppearance(peer.key, source, version, blur, style, zoom)) {
                    bmpToDraw = peer.bitmap;
                }
            }
            if (BackdropRenderKey.matches(cache.key, source, version, blur, style, zoom, renderW, renderH)) {
                cache.pending = null;
                cache.pendingCallbacks = null;
            } else {
                if (!BackdropRenderKey.matches(cache.pending, source, version, blur, style, zoom, renderW, renderH)) {
                    request = new BackdropRenderKey(source, version, blur, style, zoom, renderW, renderH);
                    cache.pending = request;
                    cache.pendingCallbacks = null;
                }
                if (invalidateCallback != null) {
                    if (cache.pendingCallbacks == null) cache.pendingCallbacks = new java.util.ArrayList<>();
                    if (cache.pendingCallbacks.size() < 32 && !cache.pendingCallbacks.contains(invalidateCallback)) {
                        cache.pendingCallbacks.add(invalidateCallback);
                    }
                }
            }
        }

        if (request != null) {
            final BackdropRenderKey key = request;
            Utilities.globalQueue.postRunnable(() -> {
                // The key instance also identifies this particular request, including A → B → A.
                synchronized (LOCK) {
                    if (cache.pending != key) return;
                }
                Bitmap rendered = null;
                try {
                    Bitmap base = loadBaseBitmap(source, false, renderW, renderH);
                    if (base != null) {
                        rendered = renderWallpaperBase(base, renderW, renderH, blur, style, zoom);
                        if (rendered != base) {
                            base.recycle();
                        }
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final java.util.ArrayList<Runnable> callbacks;
                synchronized (LOCK) {
                    if (cache.pending != key) return;
                    callbacks = cache.pendingCallbacks;
                    cache.pendingCallbacks = null;
                    if (rendered != null) {
                        cache.bitmap = rendered;
                        cache.key = key;
                    }
                    cache.pending = null;
                }
                if (rendered != null) {
                    if (callbacks != null) {
                        AndroidUtilities.runOnUIThread(() -> {
                            for (Runnable callback : callbacks) callback.run();
                        });
                    } else if (invalidateCallback != null) {
                        AndroidUtilities.runOnUIThread(invalidateCallback);
                    }
                }
            });
        }

        if (bmpToDraw != null && !bmpToDraw.isRecycled()) {
            DrawScratch scratch = DRAW_SCRATCH.get();
            scratch.src.set(0, 0, bmpToDraw.getWidth(), bmpToDraw.getHeight());
            positionBackground(scratch.src, scratch.dst, width, height, parallaxX, parallaxY);
            canvas.drawBitmap(bmpToDraw, scratch.src, scratch.dst, drawPaint);
        } else if (cache != settings) {
            // Settings already drew a theme-colored fallback below this layer.
            canvas.drawColor(0xFF10131C);
        }
    }

    /** Returns only the real local still, never an unlabeled preset substituted for an unavailable file. */
    public static Bitmap loadLiveWallpaperStill(int source, boolean useDraftIfAvailable, int targetW, int targetH) {
        if (source == SOURCE_LIVE_VIDEO) {
            File video = useDraftIfAvailable && getDraftLiveVideoFile().isFile() ? getDraftLiveVideoFile() : getLiveVideoFile();
            return extractVideoFirstFrame(video);
        }
        return null;
    }

    public static Bitmap loadBaseBitmap(int source, boolean useDraftIfAvailable, int targetW, int targetH) {
        if (source == SOURCE_CUSTOM_PHOTO) {
            File file = useDraftIfAvailable && getDraftPhotoFile().exists() ? getDraftPhotoFile() : getCustomPhotoFile();
            if (file.exists()) {
                Bitmap b = ImageLoader.loadBitmap(file.getAbsolutePath(), null, Math.max(targetW, 720), Math.max(targetH, 720), true);
                if (b != null) {
                    return b;
                }
            }
            return createPresetBitmap(SOURCE_PRESET_MOUNTAINS, Math.max(240, targetW), Math.max(240, targetH));
        } else if (source == SOURCE_LIVE_VIDEO) {
            Bitmap frame = loadLiveWallpaperStill(source, useDraftIfAvailable, targetW, targetH);
            if (frame != null) {
                return frame;
            }
            return createPresetBitmap(SOURCE_PRESET_MOUNTAINS, Math.max(240, targetW), Math.max(240, targetH));
        } else if (isOrbitalScene(source)) {
            return createPresetBitmap(source, Math.max(240, targetW), Math.max(240, targetH));
        } else if (source == SOURCE_SYSTEM_LIVE) {
            return createNeutralStyleSampleBitmap(Math.max(160, targetW), Math.max(160, targetH));
        } else if (isStaticPreset(source)) {
            return createPresetBitmap(source, Math.max(240, targetW), Math.max(240, targetH));
        }
        return null;
    }

    public static Bitmap createNeutralStyleSampleBitmap(int w, int h) {
        int safeW = Math.max(8, w);
        int safeH = Math.max(8, h);
        Bitmap bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        boolean dark = Theme.isCurrentThemeDark();
        p.setShader(new LinearGradient(0, 0, safeW, safeH,
                dark ? new int[]{0xFF141D2E, 0xFF233856, 0xFF2E496E, 0xFF141B29}
                        : new int[]{0xFFDBE8F8, 0xFFB8D2F0, 0xFFCFE0F4, 0xFFE8F0FA},
                new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, safeW, safeH, p);
        p.setShader(new RadialGradient(safeW * 0.72f, safeH * 0.28f, Math.max(safeW, safeH) * 0.62f,
                dark ? new int[]{0x6670B8FF, 0x264D86D8, 0x00000000}
                        : new int[]{0x77FFFFFF, 0x2C9FC4F2, 0x00FFFFFF},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, safeW, safeH, p);
        // Opposing warm rim gives refraction previews visible chromatic contrast across ridges and bevels.
        p.setShader(new RadialGradient(safeW * 0.22f, safeH * 0.80f, Math.max(safeW, safeH) * 0.52f,
                dark ? new int[]{0x389B7CFF, 0x00000000} : new int[]{0x38FFD9B0, 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, safeW, safeH, p);
        GlassMaterial.drawDitherGrain(c, safeW, safeH);
        return bmp;
    }

    /** Render or decode only the requested preset. Call on the background queue. */
    public static Bitmap createPresetBitmap(int source, int w, int h) {
        int safeW = Math.max(1, w);
        int safeH = Math.max(1, h);
        if (isOrbitalScene(source)) return OrbitalScene.still(source, safeW, safeH);
        if (isWinterPreset(source)) {
            return WinterWallpaperArt.createBitmap(source == SOURCE_PRESET_WINTER_AURORA, safeW, safeH);
        }
        if (ApplicationLoader.applicationContext == null) {
            return createNeutralStyleSampleBitmap(safeW, safeH);
        }
        try (InputStream input = ApplicationLoader.applicationContext.getAssets().open("wallpapers/matterhorn.webp")) {
            BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(input, false);
            if (decoder == null) throw new IOException("Unable to decode Matterhorn");
            try {
                int width = decoder.getWidth(), height = decoder.getHeight();
                if (width <= 0 || height <= 0) throw new IOException("Invalid wallpaper bounds");
                float scale = Math.min(width / (float) safeW, height / (float) safeH);
                int cropW = Math.min(width, Math.max(1, Math.round(safeW * scale)));
                int cropH = Math.min(height, Math.max(1, Math.round(safeH * scale)));
                int left = (width - cropW) / 2;
                // Keep the summit above the center, including in the wide gallery tile.
                int top = Math.round((height - cropH) * .34f);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = Math.max(1, Integer.highestOneBit((int) scale));
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap region = decoder.decodeRegion(new Rect(left, top, left + cropW, top + cropH), options);
                if (region == null) throw new IOException("Unable to decode wallpaper region");
                Bitmap output = null;
                boolean complete = false;
                try {
                    output = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(output);
                    DrawScratch scratch = DRAW_SCRATCH.get();
                    scratch.src.set(0, 0, region.getWidth(), region.getHeight());
                    scratch.dstRect.set(0, 0, safeW, safeH);
                    canvas.drawBitmap(region, scratch.src, scratch.dstRect, drawPaint);
                    // Whisper-light zenith/base depth framing + ordered dither keep the twilight sky banding-free.
                    Paint glaze = new Paint(Paint.DITHER_FLAG);
                    glaze.setShader(new LinearGradient(0f, 0f, 0f, safeH,
                            new int[]{0x16050B16, 0x00050B16, 0x00000000, 0x12050A14},
                            new float[]{0f, 0.24f, 0.74f, 1f}, Shader.TileMode.CLAMP));
                    canvas.drawRect(0f, 0f, safeW, safeH, glaze);
                    GlassMaterial.drawDitherGrain(canvas, safeW, safeH);
                    complete = true;
                } finally {
                    if (!region.isRecycled()) region.recycle();
                    if (!complete && output != null && !output.isRecycled()) output.recycle();
                }
                return output;
            } finally {
                decoder.recycle();
            }
        } catch (IOException e) {
            FileLog.e(e);
            return createNeutralStyleSampleBitmap(safeW, safeH);
        }
    }

    public static Bitmap renderStyleSample(Bitmap source, int style) {
        int size = GlassPattern.SAMPLE_SIZE;
        Bitmap sample = renderWallpaperBase(source, size, size, 0, STYLE_NORMAL, false);
        if (sample != null) GlassMaterial.styleSample(sample, style);
        return sample;
    }

    public static Bitmap renderWallpaperBase(Bitmap sourceBitmap, int outW, int outH, int blurStep, int style, boolean zoom) {
        if (sourceBitmap == null || sourceBitmap.isRecycled() || sourceBitmap.getWidth() <= 0
                || sourceBitmap.getHeight() <= 0 || outW <= 1 || outH <= 1) {
            return null;
        }
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        float srcW = sourceBitmap.getWidth();
        float srcH = sourceBitmap.getHeight();
        float baseScale = Math.max(outW / srcW, outH / srcH);
        if (zoom) {
            baseScale *= 1.15f;
        }
        float dx = (outW - srcW * baseScale) * 0.5f;
        float dy = (outH - srcH * baseScale) * 0.5f;

        DrawScratch scratch = DRAW_SCRATCH.get();
        scratch.matrix.setScale(baseScale, baseScale);
        scratch.matrix.postTranslate(dx, dy);
        canvas.drawBitmap(sourceBitmap, scratch.matrix, drawPaint);

        // Blur the photo before refraction. The highlights are drawn at display resolution.
        int clampedBlur = clampStep(blurStep);
        if (clampedBlur > 0) {
            int maxDim = Math.max(outW, outH);
            if (maxDim > 380 && clampedBlur >= 2) {
                int sw = Math.max(64, outW / 2);
                int sh = Math.max(64, outH / 2);
                Bitmap small = Bitmap.createScaledBitmap(out, sw, sh, true);
                int smallRadius = Math.max(3, Math.round(Math.max(sw, sh) * BLUR_FRACTIONS[clampedBlur]));
                Utilities.stackBlurBitmap(small, smallRadius);
                scratch.src.set(0, 0, sw, sh);
                scratch.dstRect.set(0, 0, outW, outH);
                canvas.drawBitmap(small, scratch.src, scratch.dstRect, drawPaint);
                if (!small.isRecycled() && small != out) {
                    small.recycle();
                }
            } else {
                int radius = Math.max(2, Math.round(maxDim * BLUR_FRACTIONS[clampedBlur]));
                Utilities.stackBlurBitmap(out, radius);
            }
            // Bake faint ordered grain into blurred backdrops once so cached frames show zero banding.
            GlassMaterial.drawDitherGrain(canvas, outW, outH);
        }

        if (style != STYLE_NORMAL) GlassMaterial.refract(out, style);
        return out;
    }

    /** Draw glass at display resolution, after the wallpaper tint, before controls or text. */
    public static void drawWallpaperFinish(Canvas canvas, Context context, int width, int height,
                                           int surface, boolean dark, int transparency, int blur,
                                           int source, int style, float px, float py) {
        if (canvas == null || width <= 0 || height <= 0) return;
        int alpha = getAdaptiveScrimAlpha(context, dark, transparency, blur, isSystemLiveWallpaper(source));
        canvas.drawColor((surface & 0x00ffffff) | (alpha << 24));
        // The live scene already includes camera motion. Only photos are cropped after refraction.
        if (isPhoto(source)) positionGlass(canvas, width, height, style, px, py);
        else drawGlassMaterialOverlay(canvas, width, height, style);
    }

    public static void positionGlass(Canvas canvas, int width, int height, int style, float px, float py) {
        if (canvas == null || style == STYLE_NORMAL || width <= 0 || height <= 0) return;
        DrawScratch scratch = DRAW_SCRATCH.get();
        scratch.src.set(0, 0, width, height);
        positionBackground(scratch.src, scratch.dst, width, height, px, py);
        int save = canvas.save();
        canvas.clipRect(0, 0, width, height);
        canvas.translate(scratch.dst.left, scratch.dst.top);
        drawGlassMaterialOverlay(canvas, Math.round(scratch.dst.width()), Math.round(scratch.dst.height()), style);
        canvas.restoreToCount(save);
    }

    public static void drawGlassMaterialOverlay(Canvas canvas, int w, int h, int style) {
        GlassMaterial.draw(canvas, w, h, style);
    }
}
