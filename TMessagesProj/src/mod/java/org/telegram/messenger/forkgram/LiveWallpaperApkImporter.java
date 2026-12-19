package org.telegram.messenger.forkgram;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Clean Android Live Wallpaper APK importer:
 * - Uses a unique private cache path per import so PackageManager reads fresh metadata
 * - Reads real APK label, packageName, icon, and WallpaperService via PackageManager.getPackageArchiveInfo
 * - Extracts embedded video loop if present; otherwise prepares clean native APK installation
 *   (with canRequestPackageInstalls check) and system Live Wallpaper chooser.
 */
public class LiveWallpaperApkImporter {

    private static boolean cachePruned;
    private static final long MAX_APK_BYTES = 360L * 1024L * 1024L;

    public static class ImportResult {
        public boolean success;
        public boolean hasEmbeddedVideo;
        public boolean hasWallpaperService;
        public int detectedSource = MainScreenBackground.SOURCE_SYSTEM_LIVE;
        public String fileName = "";
        public String appLabel = "";
        public String packageName = "";
        public String wallpaperServiceName = "";
        public Drawable appIcon;
        public Bitmap previewBitmap;
        private File pendingApk;
    }

    /** Clearing a dismissed draft must never touch the previously confirmed APK. */
    public static void discardPendingApk(ImportResult result) {
        if (result == null || result.pendingApk == null) return;
        File draft = result.pendingApk;
        result.pendingApk = null;
        draft.delete();
    }

    /** Keep the APK only after the user requests installation and its handoff starts. */
    public static boolean installPendingApk(Activity activity, ImportResult result) {
        if (result == null || !result.success || !result.hasWallpaperService || result.pendingApk == null) return false;
        File selected = result.pendingApk;
        if (!launchApkInstaller(activity, selected)) return false;
        File previous = MainScreenBackground.getImportedApkFile();
        MainScreenBackground.saveApkMetadata(result.appLabel, result.packageName, result.wallpaperServiceName,
                selected.getAbsolutePath());
        result.pendingApk = null;
        if (!previous.equals(selected) && MainScreenBackground.getApkCacheDir().equals(previous.getParentFile())) {
            previous.delete();
        }
        return true;
    }

    /** The global queue serializes this with imports, so current-process dialog files stay untouched. */
    public static void scheduleCachePrune() {
        Utilities.globalQueue.postRunnable(LiveWallpaperApkImporter::pruneCacheOnce);
    }

    private static void pruneCacheOnce() {
        if (cachePruned) return;
        try {
            MainScreenBackground.pruneApkCacheDir();
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        cachePruned = true;
    }

    public static void importApkFromUri(Context context, Uri uri, MainScreenBackground.DraftImportOwner owner,
                                        Utilities.Callback<ImportResult> callback) {
        Utilities.globalQueue.postRunnable(() -> {
            pruneCacheOnce();
            ImportResult res = new ImportResult();
            Context ctx = context != null ? context : ApplicationLoader.applicationContext;
            res.fileName = queryDisplayName(ctx, uri);

            File apkTarget = null;
            File stagedVideo = null;
            File tmp = new File(MainScreenBackground.getApkCacheDir(), "lw_tmp.part");

            try {
                ContentResolver cr = ctx.getContentResolver();
                long copied = 0L;
                try (InputStream in = cr.openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) {
                        throw new IllegalStateException("Cannot open APK stream");
                    }
                    byte[] buf = new byte[65536];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        copied += len;
                        if (copied > MAX_APK_BYTES) {
                            throw new IllegalStateException("APK exceeds 360 MB limit");
                        }
                        out.write(buf, 0, len);
                    }
                    out.flush();
                }
                if (copied < 4096) {
                    throw new IllegalStateException("File too small for APK");
                }
                apkTarget = File.createTempFile("lw_", ".apk", MainScreenBackground.getApkCacheDir());
                if (!tmp.renameTo(apkTarget)) {
                    copyFile(tmp, apkTarget);
                    tmp.delete();
                }

                // 1. Read REAL metadata directly from the freshly imported APK
                PackageManager pm = ctx.getPackageManager();
                PackageInfo pkgInfo = pm.getPackageArchiveInfo(apkTarget.getAbsolutePath(), PackageManager.GET_SERVICES);
                if (pkgInfo != null) {
                    res.packageName = pkgInfo.packageName != null ? pkgInfo.packageName : "";
                    if (pkgInfo.applicationInfo != null) {
                        pkgInfo.applicationInfo.sourceDir = apkTarget.getAbsolutePath();
                        pkgInfo.applicationInfo.publicSourceDir = apkTarget.getAbsolutePath();
                        try {
                            CharSequence lbl = pkgInfo.applicationInfo.loadLabel(pm);
                            if (!TextUtils.isEmpty(lbl)) {
                                res.appLabel = lbl.toString().trim();
                            }
                        } catch (Throwable ignored) {
                        }
                        try {
                            res.appIcon = pkgInfo.applicationInfo.loadIcon(pm);
                        } catch (Throwable ignored) {
                        }
                    }
                    if (pkgInfo.services != null) {
                        for (ServiceInfo si : pkgInfo.services) {
                            if (si == null) {
                                continue;
                            }
                            if (si.enabled && !TextUtils.isEmpty(si.name)
                                    && "android.permission.BIND_WALLPAPER".equals(si.permission)) {
                                res.wallpaperServiceName = si.name;
                                res.hasWallpaperService = true;
                                break;
                            }
                        }
                    }
                }

                // Prefer real APK label; fall back to clean file name (strip .apk) or packageName
                if (TextUtils.isEmpty(res.appLabel) || res.appLabel.equals(res.packageName)) {
                    if (!TextUtils.isEmpty(res.fileName)) {
                        res.appLabel = res.fileName.replaceFirst("(?i)\\.apk$", "");
                    } else if (!TextUtils.isEmpty(res.packageName)) {
                        res.appLabel = res.packageName;
                    } else {
                        res.appLabel = "Live Wallpaper APK";
                    }
                }

                // 2. Scan APK ZIP ONLY for genuine embedded video loops (no fake hardcoded planet substitution!)
                try (ZipFile zip = new ZipFile(apkTarget)) {
                    ZipEntry bestVideo = WallpaperVideoImport.select(zip.entries());
                    if (bestVideo != null) {
                        File videoDraft = MainScreenBackground.getDraftLiveVideoFile();
                        stagedVideo = File.createTempFile("lw_loop_", ".mp4", videoDraft.getParentFile());
                        WallpaperVideoImport.extract(zip, bestVideo, stagedVideo);
                        Bitmap thumb = MainScreenBackground.extractVideoFirstFrame(stagedVideo);
                        if (thumb != null) {
                            res.success = true;
                            res.hasEmbeddedVideo = true;
                            res.detectedSource = MainScreenBackground.SOURCE_LIVE_VIDEO;
                            res.previewBitmap = thumb;
                        }
                    }
                    if (!res.success && res.hasWallpaperService) {
                        // A normal installable APK is not necessarily a system wallpaper.
                        res.success = true;
                        res.detectedSource = MainScreenBackground.SOURCE_SYSTEM_LIVE;
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                res.success = false;
            } finally {
                if (tmp.isFile()) tmp.delete();
            }

            File selected = apkTarget;
            File pending = stagedVideo;
            AndroidUtilities.runOnUIThread(() -> {
                boolean transferred = false;
                try {
                    // A newer selection or a closed editor must not publish the loop.
                    if (callback == null || !owner.isCurrent()) return;
                    res.success = res.success && selected != null && selected.isFile();
                    if (res.success && res.hasEmbeddedVideo) {
                        res.success = pending != null && res.previewBitmap != null
                                && WallpaperDraftCommit.replace(pending, MainScreenBackground.getDraftLiveVideoFile());
                    } else if (res.success && res.hasWallpaperService) {
                        res.pendingApk = selected;
                    }
                    callback.run(res);
                    // An open install dialog owns this file; its dismissal discards it unless confirmed.
                    transferred = res.pendingApk != null;
                } finally {
                    if (pending != null) pending.delete();
                    if (!transferred && selected != null) selected.delete();
                }
            });
        });
    }

    /**
     * Launches the native Android Package Installer cleanly using FileProvider, explicit
     * application/vnd.android.package-archive MIME, FLAG_GRANT_READ_URI_PERMISSION,
     * and Android 8+ canRequestPackageInstalls() verification.
     */
    public static boolean launchApkInstaller(Activity activity, @Nullable File apkFile) {
        if (activity == null || apkFile == null || !apkFile.exists()) {
            return false;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(activity, LocaleController.getString(R.string.MainBgApkAllowInstallHint), Toast.LENGTH_LONG).show();
                Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(permIntent);
                return false;
            }

            Uri uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? FileProvider.getUriForFile(activity, ApplicationLoader.getApplicationId() + ".provider", apkFile)
                    : Uri.fromFile(apkFile);

            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(uri, "application/vnd.android.package-archive");
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (installIntent.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(installIntent);
                return true;
            }

            // Fallback: ACTION_INSTALL_PACKAGE
            Intent legacy = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            legacy.setData(uri);
            legacy.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(legacy);
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    /**
     * Opens the system Live Wallpaper picker cleanly via ACTION_LIVE_WALLPAPER_CHOOSER
     * (with fallback to ACTION_SET_WALLPAPER), avoiding the broken single-component black preview.
     */
    public static boolean openSystemLiveWallpaperChooser(Activity activity) {
        if (activity == null) {
            return false;
        }
        try {
            Intent chooser = new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER);
            if (chooser.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(chooser);
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            Intent setWallpaper = new Intent(Intent.ACTION_SET_WALLPAPER);
            activity.startActivity(Intent.createChooser(setWallpaper, LocaleController.getString(R.string.MainBgSystemLiveTitle)));
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    private static String queryDisplayName(Context ctx, Uri uri) {
        if (ctx == null || uri == null) {
            return "";
        }
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = c.getString(idx);
                    if (!TextUtils.isEmpty(name)) {
                        return name;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        String last = uri.getLastPathSegment();
        return last != null ? last : "";
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (InputStream in = new java.io.FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[32768];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
    }
}
