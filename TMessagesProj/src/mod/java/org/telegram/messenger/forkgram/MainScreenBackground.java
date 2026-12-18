package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.BitmapShader;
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
    public static final int SOURCE_LIVE_APK_ART = 14;
    public static final int SOURCE_SYSTEM_LIVE = 15;
    public static final int SOURCE_LIVE_BLACK_HOLE = 26;

    public static final int STYLE_NORMAL = 0;
    public static final int STYLE_NARROW_STRIPES = 1;
    public static final int STYLE_WIDE_STRIPES = 2;
    public static final int STYLE_LIGHT = 3;
    public static final int STYLE_GRID = 4;
    public static final int STYLE_LIQUID = 5;

    public static final int MAX_STEP = 5;

    private static final String PREF_VERSION = "fork_main_bg_version";
    private static final String PREF_APK_LABEL = "fork_main_apk_label";
    private static final String PREF_APK_PACKAGE = "fork_main_apk_pkg";
    private static final String PREF_APK_SERVICE = "fork_main_apk_srv";

    private static final String FILE_NAME = "fork_main_bg.jpg";
    private static final String DRAFT_FILE_NAME = "fork_main_bg_draft.jpg";
    private static final String LIVE_VIDEO_FILE_NAME = "fork_main_live_bg.mp4";
    private static final String DRAFT_LIVE_VIDEO_FILE_NAME = "fork_main_live_bg_draft.mp4";
    private static final String APK_ART_FILE_NAME = "fork_main_apk_art.png";
    private static final String DRAFT_APK_ART_FILE_NAME = "fork_main_apk_art_draft.png";
    private static final long MAX_VIDEO_IMPORT_BYTES = WallpaperVideoImport.MAX_BYTES;

    private static final int[] SURFACE_ALPHAS_DARK = {244, 214, 186, 160, 136, 114};
    private static final int[] SURFACE_ALPHAS_LIGHT = {248, 226, 204, 184, 166, 148};
    private static final float[] UI_ALPHAS = {1.0f, 1.0f, 0.99f, 0.97f, 0.94f, 0.90f};
    private static final float[] BLUR_FRACTIONS = {0f, 0.015f, 0.032f, 0.055f, 0.082f, 0.118f};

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
        String trimmed = LocalStyleLabel.clean(title);
        SharedPreferences.Editor ed = prefs().edit();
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
        } catch (Throwable ignored) {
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
                } catch (Throwable ignored) {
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
                    } catch (Throwable ignored) {
                    }
                }
                if (window.getDecorView() != null) {
                    window.getDecorView().invalidate();
                }
            }
        }
    }

    private static final Object LOCK = new Object();
    private static Bitmap cachedMainBitmap;
    private static String cachedMainKey;
    private static String pendingMainKey;
    private static final Paint drawPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final Rect srcRect = new Rect();
    private static final RectF dstRect = new RectF();

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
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

    public static File getApkArtFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), APK_ART_FILE_NAME);
    }

    public static File getDraftApkArtFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), DRAFT_APK_ART_FILE_NAME);
    }

    public static boolean hasApkArtFile() {
        File f = getApkArtFile();
        return f.exists() && f.length() > 0;
    }

    public static File getApkCacheDir() {
        File dir = new File(ApplicationLoader.getFilesDirFixed(), "cache/live_apks");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    /** Preserve only the last accepted item in this private cache until its replacement succeeds. */
    static File pruneApkCacheDir() {
        File dir = getApkCacheDir();
        File previous = getImportedApkFile();
        if (!dir.equals(previous.getParentFile()) || !previous.isFile()) previous = null;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file != null && !file.equals(previous) && file.isFile()) file.delete();
            }
        }
        return previous;
    }

    public static File getImportedApkFile() {
        String path = optionalHomeString("fork_main_apk_path");
        if (!TextUtils.isEmpty(path)) {
            File f = new File(path);
            if (f.exists()) {
                return f;
            }
        }
        return new File(getApkCacheDir(), "fork_live_wallpaper.apk");
    }

    public static void saveApkMetadata(String label, String pkg, String service, String apkPath) {
        prefs().edit()
                .putString(PREF_APK_LABEL, label != null ? label : "")
                .putString(PREF_APK_PACKAGE, pkg != null ? pkg : "")
                .putString(PREF_APK_SERVICE, service != null ? service : "")
                .putString("fork_main_apk_path", apkPath != null ? apkPath : "")
                .apply();
    }

    public static String getApkLabel() {
        return optionalHomeString(PREF_APK_LABEL);
    }

    public static String getApkPackage() {
        return optionalHomeString(PREF_APK_PACKAGE);
    }

    public static String getApkService() {
        return optionalHomeString(PREF_APK_SERVICE);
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
        return isOrbitalScene(source) || source == SOURCE_LIVE_APK_ART;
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
        if ((raw >= 9 && raw <= 11) || (raw >= 16 && raw <= 25) || raw == 27) {
            return SOURCE_LIVE_SUPER_SATURN;
        }
        return raw;
    }

    public static int getSource() {
        int s = resolveSource(optionalHomeInt(PREF_SOURCE, SOURCE_NONE));
        switch (s) {
            case SOURCE_CUSTOM_PHOTO: case SOURCE_PRESET_MOUNTAINS: case SOURCE_LIVE_VIDEO:
            case SOURCE_LIVE_SUPER_SATURN: case SOURCE_LIVE_SUPER_MARS: case SOURCE_LIVE_APK_ART:
            case SOURCE_SYSTEM_LIVE: case SOURCE_LIVE_BLACK_HOLE:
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
        if (s == SOURCE_LIVE_APK_ART && !hasApkArtFile()) {
            return SOURCE_LIVE_SUPER_SATURN;
        }
        return s;
    }

    public static boolean isActive() {
        return getSource() != SOURCE_NONE;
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
        try { return prefs().getInt(key, fallback); }
        catch (ClassCastException oldType) { return fallback; }
    }

    private static String optionalHomeString(String key) {
        try {
            String result = prefs().getString(key, "");
            return result == null ? "" : result;
        } catch (ClassCastException oldType) { return ""; }
    }

    private static boolean optionalHomeSwitch(String key) {
        try {
            return prefs().getBoolean(key, false);
        } catch (ClassCastException oldOrMalformedValue) {
            return false;
        }
    }

    public static boolean isFolderCarouselEnabled() {
        return optionalHomeSwitch(PREF_FOLDER_CAROUSEL);
    }

    public static void setFolderCarouselEnabled(boolean enabled) {
        prefs().edit().putBoolean(PREF_FOLDER_CAROUSEL, enabled).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static boolean isAutoHideBarsEnabled() {
        return optionalHomeSwitch(PREF_AUTO_HIDE_BARS);
    }

    public static void setAutoHideBarsEnabled(boolean enabled) {
        prefs().edit().putBoolean(PREF_AUTO_HIDE_BARS, enabled).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setTransparencyStep(int step) {
        int clamped = clampStep(step);
        if (clamped == getTransparencyStep() && isActive()) return;
        SharedPreferences.Editor ed = prefs().edit().putInt(PREF_TRANSPARENCY, clamped);
        if (getSource() == SOURCE_NONE) {
            ed.putInt(PREF_SOURCE, SOURCE_PRESET_MOUNTAINS);
        }
        ed.apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setBlurStep(int step) {
        int clamped = clampStep(step);
        if (clamped == getBlurStep() && isActive()) return;
        SharedPreferences.Editor ed = prefs().edit().putInt(PREF_BLUR, clamped);
        if (getSource() == SOURCE_NONE) {
            ed.putInt(PREF_SOURCE, SOURCE_PRESET_MOUNTAINS);
        }
        ed.apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    // Quick adjustments in the studio must leave the editor's draft media alone.
    public static void setPreset(int source) {
        if ((!isOrbitalScene(source) && source != SOURCE_PRESET_MOUNTAINS) || source == getSource()) return;
        prefs().edit().putInt(PREF_SOURCE, source).putLong(PREF_VERSION, System.currentTimeMillis()).apply();
        invalidateCache();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static void setStyle(int style) {
        style = Math.max(STYLE_NORMAL, Math.min(STYLE_LIQUID, style));
        if (style == getStyle()) return;
        prefs().edit().putInt(PREF_STYLE, style).apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
    }

    public static Bitmap getCachedMainBitmap() {
        synchronized (LOCK) {
            return (cachedMainBitmap != null && !cachedMainBitmap.isRecycled()) ? cachedMainBitmap : null;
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
                    result = renderStyledBitmap(base, Math.max(120, outW), Math.max(180, outH), 5, STYLE_NORMAL, true);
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
        try { return prefs().getLong(PREF_VERSION, 0L); }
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

    /**
     * Contrast-safe scrim alpha guaranteeing text readability (>= 4.5:1) over bright wallpapers
     * and compensating smoothly when system cross-window blur is unavailable on a ROM.
     */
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
            discardDraftApkArt();
        } else if (hasNewMedia && source == SOURCE_LIVE_VIDEO) {
            if (!WallpaperDraftCommit.replace(getDraftLiveVideoFile(), getLiveVideoFile())) return false;
            discardDraftPhoto();
            discardDraftApkArt();
        } else if (hasNewMedia && source == SOURCE_LIVE_APK_ART) {
            if (!WallpaperDraftCommit.replace(getDraftApkArtFile(), getApkArtFile())) return false;
            discardDraftPhoto();
            discardDraftVideo();
        }
        // A settings-only save can be made from a different editor. Its
        // close handler cleans up only the files belonging to that editor.
        long newVersion = System.currentTimeMillis();
        prefs().edit()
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
            cachedMainBitmap = null;
            cachedMainKey = null;
            pendingMainKey = null;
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
                    part = File.createTempFile("lw_photo_", ".jpg", draft.getParentFile());
                    try (FileOutputStream out = new FileOutputStream(part)) {
                        // A failed encoder may have produced partial bytes.
                        if (!loaded.compress(Bitmap.CompressFormat.JPEG, 92, out)) loaded = null;
                        out.flush();
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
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

    public static void discardDraftApkArt() {
        File draft = getDraftApkArtFile();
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
        } catch (Throwable ignored) {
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
                if (total > 0) {
                    thumb = extractVideoFirstFrame(part);
                    if (thumb == null) {
                        thumb = createPresetBitmap(SOURCE_PRESET_MOUNTAINS, 360, 640);
                    }
                }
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
            } catch (Throwable ignored) {
            }
        }
    }

    public static void drawBackground(Canvas canvas, int width, int height, Runnable invalidateCallback) {
        drawBackgroundWithParallax(canvas, width, height, 0f, 0f, invalidateCallback);
    }

    /** Keep a fixed crop while a swipe settles, with enough space to pan in either direction. */
    public static void positionBackground(Rect source, RectF target, int width, int height, float px, float py) {
        float gain = Math.min(1.8f, Math.max(0f, CustomUiConfig.getWallpaperSwipeScale()));
        float extra = gain * .045f;
        float fill = Math.max(width / (float) source.width(), height / (float) source.height()) * (1f + 2f * extra);
        float w = source.width() * fill, h = source.height() * fill;
        float x = (width - w) * .5f - width * extra * Math.max(-1f, Math.min(1f, px));
        float y = (height - h) * .5f - height * extra * Math.max(-1f, Math.min(1f, py));
        target.set(x, y, x + w, y + h);
    }

    public static void drawBackgroundWithParallax(Canvas canvas, int width, int height, float parallaxX, float parallaxY, Runnable invalidateCallback) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int source = getSource();
        if (source == SOURCE_NONE) {
            return;
        }
        int blur = getBlurStep();
        int style = getStyle();
        boolean zoom = isZoom();
        long version = getVersion();

        int maxDim = source == SOURCE_PRESET_MOUNTAINS && blur <= 1 ? 1600 : 768;
        float scale = Math.min(1f, maxDim / (float) Math.max(width, height));
        int renderW = Math.max(64, Math.round(width * scale));
        int renderH = Math.max(64, Math.round(height * scale));

        String key = source + "_" + version + "_" + blur + "_" + style + "_" + zoom + "_" + renderW + "x" + renderH;
        Bitmap bmpToDraw;
        boolean needRender = false;
        synchronized (LOCK) {
            bmpToDraw = cachedMainBitmap;
            if (key.equals(cachedMainKey)) {
                pendingMainKey = null;
            } else if (!key.equals(pendingMainKey)) {
                pendingMainKey = key;
                needRender = true;
            }
        }

        if (needRender) {
            Utilities.globalQueue.postRunnable(() -> {
                // The key instance also identifies this particular request, including A → B → A.
                synchronized (LOCK) {
                    if (pendingMainKey != key) return;
                }
                Bitmap rendered = null;
                try {
                    Bitmap base = loadBaseBitmap(source, false, renderW, renderH);
                    if (base != null) {
                        rendered = renderStyledBitmap(base, renderW, renderH, blur, style, zoom);
                        if (rendered != base) {
                            base.recycle();
                        }
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                synchronized (LOCK) {
                    if (pendingMainKey != key) return;
                    if (rendered != null) {
                        cachedMainBitmap = rendered;
                        cachedMainKey = key;
                    }
                    pendingMainKey = null;
                }
                if (invalidateCallback != null && rendered != null) {
                    AndroidUtilities.runOnUIThread(invalidateCallback);
                }
            });
        }

        if (bmpToDraw != null && !bmpToDraw.isRecycled()) {
            srcRect.set(0, 0, bmpToDraw.getWidth(), bmpToDraw.getHeight());
            positionBackground(srcRect, dstRect, width, height, parallaxX, parallaxY);
            canvas.drawBitmap(bmpToDraw, srcRect, dstRect, drawPaint);
        } else {
            canvas.drawColor(0xFF10131C);
        }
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
            File file = useDraftIfAvailable && getDraftLiveVideoFile().exists() ? getDraftLiveVideoFile() : getLiveVideoFile();
            Bitmap frame = extractVideoFirstFrame(file);
            if (frame != null) {
                return frame;
            }
            return createPresetBitmap(SOURCE_PRESET_MOUNTAINS, Math.max(240, targetW), Math.max(240, targetH));
        } else if (isOrbitalScene(source)) {
            return createPresetBitmap(source, Math.max(240, targetW), Math.max(240, targetH));
        } else if (source == SOURCE_LIVE_APK_ART) {
            File f = useDraftIfAvailable && getDraftApkArtFile().exists() ? getDraftApkArtFile() : getApkArtFile();
            if (f.exists()) {
                Bitmap b = ImageLoader.loadBitmap(f.getAbsolutePath(), null, Math.max(targetW, 720), Math.max(targetH, 720), true);
                if (b != null) {
                    return b;
                }
            }
            return createPresetBitmap(SOURCE_LIVE_SUPER_SATURN, Math.max(240, targetW), Math.max(240, targetH));
        } else if (source == SOURCE_SYSTEM_LIVE) {
            return createNeutralStyleSampleBitmap(Math.max(160, targetW), Math.max(160, targetH));
        } else if (source == SOURCE_PRESET_MOUNTAINS) {
            return createPresetBitmap(source, Math.max(240, targetW), Math.max(240, targetH));
        }
        return null;
    }

    public static Bitmap createNeutralStyleSampleBitmap(int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(8, w), Math.max(8, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean dark = Theme.isCurrentThemeDark();
        p.setShader(new LinearGradient(0, 0, w, h,
                dark ? new int[]{0xFF1F2B3E, 0xFF2E4360, 0xFF1A2332}
                        : new int[]{0xFFD6E4F5, 0xFFB8D0EE, 0xFFE3ECF8},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.7f, h * 0.3f, Math.max(w, h) * 0.65f,
                dark ? new int[]{0x4464A8FF, 0x00000000} : new int[]{0x55FFFFFF, 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        return bmp;
    }

    /** Decode only the required part of the landscape. Call on the background queue. */
    public static Bitmap createPresetBitmap(int source, int w, int h) {
        if (isOrbitalScene(source)) return OrbitalScene.still(source, w, h);
        try (InputStream input = ApplicationLoader.applicationContext.getAssets().open("wallpapers/matterhorn.webp")) {
            BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(input, false);
            if (decoder == null) throw new IOException("Unable to decode Matterhorn");
            try {
                int width = decoder.getWidth(), height = decoder.getHeight();
                float scale = Math.min(width / (float) w, height / (float) h);
                int cropW = Math.min(width, Math.max(1, Math.round(w * scale)));
                int cropH = Math.min(height, Math.max(1, Math.round(h * scale)));
                int left = (width - cropW) / 2;
                // Keep the summit above the center, including in the wide gallery tile.
                int top = Math.round((height - cropH) * .34f);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = Math.max(1, Integer.highestOneBit((int) scale));
                Bitmap region = decoder.decodeRegion(new Rect(left, top, left + cropW, top + cropH), options);
                if (region == null) throw new IOException("Unable to decode wallpaper region");
                Bitmap output = Bitmap.createScaledBitmap(region, w, h, true);
                if (output != region) region.recycle();
                return output;
            } finally {
                decoder.recycle();
            }
        } catch (IOException e) {
            FileLog.e(e);
            return createNeutralStyleSampleBitmap(w, h);
        }
    }

    public static Bitmap renderStyledBitmap(Bitmap sourceBitmap, int outW, int outH, int blurStep, int style, boolean zoom) {
        if (sourceBitmap == null || sourceBitmap.isRecycled() || outW <= 1 || outH <= 1) {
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

        Matrix matrix = new Matrix();
        matrix.setScale(baseScale, baseScale);
        matrix.postTranslate(dx, dy);
        canvas.drawBitmap(sourceBitmap, matrix, drawPaint);

        // Blur the background FIRST so glass textures (fluted stripes, grid, light, liquid)
        // stay crisp in front of the blurred wallpaper at every blur level (0%..100%).
        int clampedBlur = clampStep(blurStep);
        if (clampedBlur > 0) {
            int maxDim = Math.max(outW, outH);
            if (maxDim > 380 && clampedBlur >= 2) {
                int sw = Math.max(64, outW / 2);
                int sh = Math.max(64, outH / 2);
                Bitmap small = Bitmap.createScaledBitmap(out, sw, sh, true);
                int smallRadius = Math.max(3, Math.round(Math.max(sw, sh) * BLUR_FRACTIONS[clampedBlur]));
                Utilities.stackBlurBitmap(small, smallRadius);
                Rect sRect = new Rect(0, 0, sw, sh);
                Rect dRect = new Rect(0, 0, outW, outH);
                canvas.drawBitmap(small, sRect, dRect, drawPaint);
                if (!small.isRecycled() && small != out) {
                    small.recycle();
                }
            } else {
                int radius = Math.max(2, Math.round(maxDim * BLUR_FRACTIONS[clampedBlur]));
                Utilities.stackBlurBitmap(out, radius);
            }
        }

        if (style != STYLE_NORMAL) {
            applyStyleEffect(out, canvas, outW, outH, style);
        }

        return out;
    }

    private static void applyStyleEffect(Bitmap out, Canvas canvas, int w, int h, int style) {
        if (style == STYLE_LIGHT) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(w * 0.72f, h * 0.28f, Math.max(w, h) * 0.75f,
                    new int[]{0x66FFF4DC, 0x2299C8FF, 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, p);

            p.setShader(new LinearGradient(0, 0, w, h,
                    new int[]{0x28FFFFFF, 0x00FFFFFF, 0x22000000},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, p);
            return;
        }

        int[] src = new int[w * h];
        int[] dst = new int[w * h];
        out.getPixels(src, 0, w, 0, 0, w, h);

        if (style == STYLE_NARROW_STRIPES || style == STYLE_WIDE_STRIPES) {
            int stripW = style == STYLE_NARROW_STRIPES ? Math.max(6, w / 28) : Math.max(16, w / 11);
            int[] xLookup = new int[w];
            int[] shadeLookup = new int[w];
            for (int x = 0; x < w; x++) {
                float phase = (x % stripW) / (float) stripW;
                int offset = Math.round((phase - 0.5f) * stripW * 0.82f);
                xLookup[x] = Math.max(0, Math.min(w - 1, x + offset));
                // Authentic fluted glass rib: crisp bright leading edge + smooth concave shadow
                float rib = phase < 0.14f ? (1f - phase / 0.14f) * 44f
                        : (0.48f - phase) * 34f;
                shadeLookup[x] = Math.round(rib);
            }
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int pixel = src[row + xLookup[x]];
                    dst[row + x] = adjustBrightness(pixel, shadeLookup[x]);
                }
            }
            out.setPixels(dst, 0, w, 0, 0, w, h);
        } else if (style == STYLE_GRID) {
            int tile = Math.max(16, w / 8);
            int[] xLookup = new int[w];
            int[] yLookup = new int[h];
            float[] xPhase = new float[w];
            float[] yPhase = new float[h];
            for (int x = 0; x < w; x++) {
                float p = (x % tile) / (float) tile;
                xPhase[x] = p;
                xLookup[x] = Math.max(0, Math.min(w - 1, x + Math.round((p - 0.5f) * tile * 0.48f)));
            }
            for (int y = 0; y < h; y++) {
                float p = (y % tile) / (float) tile;
                yPhase[y] = p;
                yLookup[y] = Math.max(0, Math.min(h - 1, y + Math.round((p - 0.5f) * tile * 0.48f)));
            }
            for (int y = 0; y < h; y++) {
                int srcRow = yLookup[y] * w;
                int dstRow = y * w;
                float yp = yPhase[y];
                for (int x = 0; x < w; x++) {
                    int pixel = src[srcRow + xLookup[x]];
                    float xp = xPhase[x];
                    int shade = 0;
                    if (xp < 0.08f || yp < 0.08f) {
                        shade = 20;
                    } else if (xp > 0.92f || yp > 0.92f) {
                        shade = -16;
                    } else {
                        shade = Math.round((0.5f - (xp + yp) * 0.5f) * 14f);
                    }
                    dst[dstRow + x] = adjustBrightness(pixel, shade);
                }
            }
            out.setPixels(dst, 0, w, 0, 0, w, h);
        } else if (style == STYLE_LIQUID) {
            float ampX = Math.max(4f, w * 0.036f);
            float ampY = Math.max(4f, h * 0.022f);
            double freqX = (Math.PI * 2.0) / Math.max(32f, w * 0.42f);
            double freqY = (Math.PI * 2.0) / Math.max(32f, h * 0.28f);
            int[] sinY = new int[h];
            int[] cosX = new int[w];
            for (int y = 0; y < h; y++) {
                sinY[y] = (int) Math.round(Math.sin(y * freqY) * ampX);
            }
            for (int x = 0; x < w; x++) {
                cosX[x] = (int) Math.round(Math.cos(x * freqX) * ampY);
            }
            for (int y = 0; y < h; y++) {
                int dstRow = y * w;
                int waveX = sinY[y];
                for (int x = 0; x < w; x++) {
                    int sx = Math.max(0, Math.min(w - 1, x + waveX + (cosX[x] >> 1)));
                    int sy = Math.max(0, Math.min(h - 1, y + cosX[x]));
                    int pixel = src[sy * w + sx];
                    int sheen = (waveX + cosX[x]) >> 1;
                    dst[dstRow + x] = adjustBrightness(pixel, sheen);
                }
            }
            out.setPixels(dst, 0, w, 0, 0, w, h);
        }
    }

    private static int adjustBrightness(int color, int delta) {
        if (delta == 0) {
            return color;
        }
        int a = (color >>> 24) & 0xFF;
        int r = Math.max(0, Math.min(255, ((color >>> 16) & 0xFF) + delta));
        int g = Math.max(0, Math.min(255, ((color >>> 8) & 0xFF) + delta));
        int b = Math.max(0, Math.min(255, (color & 0xFF) + delta));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int cachedOverlayStyle = -1;
    private static int lightWidth, lightHeight;
    private static final Paint overlayShaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint overlayLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public static void drawGlassMaterialOverlay(Canvas canvas, int w, int h, int style) {
        if (style <= STYLE_NORMAL || w <= 0 || h <= 0) {
            return;
        }
        if (style == STYLE_LIGHT) {
            if (lightWidth != w || lightHeight != h) {
                lightWidth = w;
                lightHeight = h;
                overlayLightPaint.setShader(new RadialGradient(w * 0.75f, h * 0.22f, Math.max(w, h) * 0.72f,
                        new int[]{0x44FFF2D8, 0x1E8CC2FF, 0x00000000},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, w, h, overlayLightPaint);
            return;
        }
        if (cachedOverlayStyle != style || overlayShaderPaint.getShader() == null) {
            Bitmap pattern = buildOverlayTile(style);
            if (pattern != null) {
                overlayShaderPaint.setShader(new BitmapShader(pattern, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                cachedOverlayStyle = style;
            }
        }
        if (overlayShaderPaint.getShader() != null) {
            canvas.drawRect(0, 0, w, h, overlayShaderPaint);
        }
    }

    private static Bitmap buildOverlayTile(int style) {
        if (style == STYLE_NARROW_STRIPES || style == STYLE_WIDE_STRIPES) {
            int tw = style == STYLE_NARROW_STRIPES ? Math.max(9, AndroidUtilities.dp(10)) : Math.max(20, AndroidUtilities.dp(25));
            int th = 16;
            Bitmap tile = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(tile);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, tw, 0,
                    new int[]{0x44FFFFFF, 0x16FFFFFF, 0x00000000, 0x18000000, 0x3E000000},
                    new float[]{0f, 0.14f, 0.48f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, tw, th, p);
            return tile;
        } else if (style == STYLE_GRID) {
            int ts = Math.max(24, AndroidUtilities.dp(34));
            Bitmap tile = Bitmap.createBitmap(ts, ts, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(tile);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, ts, ts,
                    new int[]{0x30FFFFFF, 0x08FFFFFF, 0x2C000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, ts, ts, p);
            p.setShader(null);
            p.setColor(0x40FFFFFF);
            c.drawRect(0, 0, ts, 1.5f, p);
            c.drawRect(0, 0, 1.5f, ts, p);
            p.setColor(0x34000000);
            c.drawRect(0, ts - 1.5f, ts, ts, p);
            c.drawRect(ts - 1.5f, 0, ts, ts, p);
            return tile;
        } else if (style == STYLE_LIQUID) {
            int ts = Math.max(48, AndroidUtilities.dp(72));
            Bitmap tile = Bitmap.createBitmap(ts, ts, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(tile);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(ts * 0.35f, ts * 0.35f, ts * 0.65f,
                    new int[]{0x38FFFFFF, 0x168AB8FF, 0x2C000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, ts, ts, p);
            return tile;
        }
        return null;
    }
}
