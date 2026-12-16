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
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Clean Android Live Wallpaper APK importer:
 * - Always clears stale cached APKs before importing so PackageManager reads fresh metadata
 * - Reads real APK label, packageName, icon, and WallpaperService via PackageManager.getPackageArchiveInfo
 * - Extracts embedded video loop if present; otherwise prepares clean native APK installation
 *   (with canRequestPackageInstalls check) and system Live Wallpaper chooser.
 */
public class LiveWallpaperApkImporter {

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
        public File savedApkFile;
    }

    public static void importApkFromUri(Context context, Uri uri, Utilities.Callback<ImportResult> callback) {
        Utilities.globalQueue.postRunnable(() -> {
            ImportResult res = new ImportResult();
            Context ctx = context != null ? context : ApplicationLoader.applicationContext;
            res.fileName = queryDisplayName(ctx, uri);

            // Always wipe old temporary APKs first so PackageManager never returns stale cached info
            MainScreenBackground.clearApkCacheDir();
            File apkTarget = new File(MainScreenBackground.getApkCacheDir(), "lw_" + System.currentTimeMillis() + ".apk");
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
                if (!tmp.renameTo(apkTarget)) {
                    copyFile(tmp, apkTarget);
                    tmp.delete();
                }
                res.savedApkFile = apkTarget;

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
                            if ("android.permission.BIND_WALLPAPER".equals(si.permission)
                                    || (si.name != null && si.name.toLowerCase(Locale.US).contains("wallpaper"))) {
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
                ZipEntry bestVideo = null;
                long bestVideoSize = 0L;
                try (ZipFile zip = new ZipFile(apkTarget)) {
                    Enumeration<? extends ZipEntry> entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry e = entries.nextElement();
                        if (e.isDirectory()) {
                            continue;
                        }
                        String name = e.getName().toLowerCase(Locale.US);
                        long sz = e.getSize();
                        if ((name.endsWith(".mp4") || name.endsWith(".webm") || name.endsWith(".mkv") || name.endsWith(".m4v") || name.endsWith(".mov"))
                                && sz > 60_000L && sz > bestVideoSize) {
                            bestVideo = e;
                            bestVideoSize = sz;
                        }
                    }

                    if (bestVideo != null) {
                        File videoDraft = MainScreenBackground.getDraftLiveVideoFile();
                        extractZipEntry(zip, bestVideo, videoDraft);
                        Bitmap thumb = MainScreenBackground.extractVideoFirstFrame(videoDraft);
                        if (thumb == null) {
                            thumb = MainScreenBackground.createNeutralStyleSampleBitmap(360, 640);
                        }
                        res.success = true;
                        res.hasEmbeddedVideo = true;
                        res.detectedSource = MainScreenBackground.SOURCE_LIVE_VIDEO;
                        res.previewBitmap = thumb;
                    } else if (pkgInfo != null) {
                        // Valid Android APK (native WallpaperService / Unity / OpenGL) -> install & use System Live Wallpaper
                        res.success = true;
                        res.hasEmbeddedVideo = false;
                        res.detectedSource = MainScreenBackground.SOURCE_SYSTEM_LIVE;
                        res.previewBitmap = MainScreenBackground.createNeutralStyleSampleBitmap(360, 640);
                    }
                }

                if (res.success) {
                    MainScreenBackground.saveApkMetadata(
                            res.appLabel,
                            res.packageName,
                            res.wallpaperServiceName,
                            apkTarget.getAbsolutePath()
                    );
                }
            } catch (Throwable e) {
                FileLog.e(e);
                res.success = false;
                if (tmp.exists()) {
                    tmp.delete();
                }
                if (apkTarget.exists()) {
                    apkTarget.delete();
                }
            }

            ImportResult finalRes = res;
            AndroidUtilities.runOnUIThread(() -> {
                if (callback != null) {
                    callback.run(finalRes);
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

    private static void extractZipEntry(ZipFile zip, ZipEntry entry, File outFile) throws Exception {
        File tmp = new File(outFile.getParentFile(), outFile.getName() + ".part");
        try (InputStream in = zip.getInputStream(entry);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[32768];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
        if (outFile.exists()) {
            outFile.delete();
        }
        if (!tmp.renameTo(outFile)) {
            copyFile(tmp, outFile);
            tmp.delete();
        }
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
