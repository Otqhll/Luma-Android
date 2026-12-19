package org.telegram.mod.homescreen;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.AtomicFile;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.mod.homescreen.HomeScreenSettings.Wallpaper;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;

/** The chat list and its preview share the same local image, independently of chat themes. */
public class HomeScreenWallpaper extends ImageView {
    private static final int MAX_SIDE = 1920;
    private static WeakReference<Bitmap> photo = new WeakReference<>(null);
    private static int photoVersion;
    private Wallpaper displayed;
    private int displayedVersion;

    public static void attachTo(FrameLayout root, Runnable refreshRows) {
        HomeScreenWallpaper wallpaper = new HomeScreenWallpaper(root.getContext());
        root.addView(wallpaper, LayoutHelper.createFrameMatchParent());
        NotificationCenter.getGlobalInstance().listen(root, NotificationCenter.homeScreenSettingsChanged, args -> {
            wallpaper.refresh();
            if ((boolean) args[0]) {
                refreshRows.run();
            }
        });
    }

    HomeScreenWallpaper(Context context) {
        super(context);
        setScaleType(ScaleType.CENTER_CROP);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        refresh();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }

    /** Returns true when the selected wallpaper changed, including a replacement photo. */
    boolean refresh() {
        Wallpaper wallpaper = HomeScreenSettings.wallpaper();
        setImageAlpha(HomeScreenSettings.imageAlpha(HomeScreenSettings.opacityStep()));
        if (displayed == wallpaper && displayedVersion == photoVersion) {
            return false;
        }
        displayed = wallpaper;
        final int version = displayedVersion = photoVersion;
        setVisibility(wallpaper == Wallpaper.NONE ? GONE : VISIBLE);
        switch (wallpaper) {
            case NONE:
                setImageDrawable(null);
                break;
            case AURORA:
                setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xff36d5ae, 0xff5096ee, 0xff9362df}));
                break;
            case SUNSET:
                setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                        new int[]{0xffffc45c, 0xfff87883, 0xff9958c6}));
                break;
            case PHOTO:
                Bitmap cached = photo.get();
                setImageBitmap(cached);
                if (cached == null) {
                    Utilities.themeQueue.postRunnable(() -> {
                        Bitmap bitmap = readPhoto();
                        AndroidUtilities.runOnUIThread(() -> {
                            if (version != photoVersion) {
                                return;
                            }
                            if (bitmap == null) {
                                // Settings can be restored on a device without the private photo.
                                selectPreset(Wallpaper.NONE);
                            } else {
                                photo = new WeakReference<>(bitmap);
                                setImageBitmap(bitmap);
                            }
                        });
                    });
                }
                break;
        }
        return true;
    }

    private static AtomicFile photoFile() {
        return new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "home_wallpaper.jpg"));
    }

    private static Bitmap readPhoto() {
        try (FileInputStream stream = photoFile().openRead()) {
            return BitmapFactory.decodeStream(stream);
        } catch (IOException e) {
            FileLog.e(e);
            return null;
        }
    }

    static void selectPreset(Wallpaper preset) {
        if (preset == Wallpaper.PHOTO || HomeScreenSettings.wallpaper() == preset) {
            return;
        }
        if (HomeScreenSettings.wallpaper() == Wallpaper.PHOTO) {
            photoVersion++;
            photo.clear();
            Utilities.themeQueue.postRunnable(() -> photoFile().delete());
        }
        HomeScreenSettings.setWallpaper(preset);
        notifyChanged();
    }

    static void notifyChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.homeScreenSettingsChanged, false);
    }

    static void importPhoto(Uri uri, Utilities.Callback<Boolean> done) {
        Utilities.themeQueue.postRunnable(() -> {
            Bitmap bitmap = savePhoto(uri);
            AndroidUtilities.runOnUIThread(() -> {
                if (bitmap != null) {
                    photoVersion++;
                    photo = new WeakReference<>(bitmap);
                    HomeScreenSettings.setWallpaper(Wallpaper.PHOTO);
                }
                done.run(bitmap != null);
                if (bitmap != null) {
                    notifyChanged();
                }
            });
        });
    }

    private static Bitmap savePhoto(Uri uri) {
        AtomicFile file = photoFile();
        FileOutputStream stream = null;
        try {
            if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()) || AndroidUtilities.isInternalUri(uri)) {
                return null;
            }
            Bitmap bitmap = ImageLoader.loadBitmap(null, uri, MAX_SIDE, MAX_SIDE, true);
            if (bitmap == null) {
                return null;
            }
            stream = file.startWrite();
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) {
                throw new IOException("Unable to encode home wallpaper");
            }
            file.finishWrite(stream);
            return bitmap;
        } catch (Exception e) {
            file.failWrite(stream);
            FileLog.e(e);
            return null;
        }
    }
}
