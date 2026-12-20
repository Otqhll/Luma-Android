"""Runs actual wallpaper gesture and installer ownership code with synthetic platform stubs."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
FRAME = ROOT / "main/java/org/telegram/ui/Components/SizeNotifierFrameLayout.java"
MOD = ROOT / "mod/java/org/telegram"


class WallpaperRegressionTest(unittest.TestCase):
    def run_java(self, name, source, methods, before, after):
        code = source.read_text(encoding="utf-8")
        selected = []
        for method in methods:
            match = re.search(rf"    [^\n]*?\b{method}\([^)]*?\) \{{.*?\n    \}}", code, re.S)
            self.assertIsNotNone(match, method)
            selected.append(match.group())
        with tempfile.TemporaryDirectory() as work:
            test = Path(work) / f"{name}.java"
            test.write_text(before + "\n".join(selected) + after, encoding="utf-8")
            result = subprocess.run(["java", str(test)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_native_motion_preferences_and_multitouch(self):
        self.run_java("WallpaperMotionCheck", FRAME, [
            "nativeWallpaperParallaxGain", "addChatWallpaperParallax", "cancelChatWallpaperGesture",
            "onChatTouchEvent", "relaxChatWallpaperParallax",
        ], """
class WallpaperMotionCheck {
    static class MainScreenBackground { static final int SOURCE_NONE = 0; }
    static class CustomUiConfig {
        static float gain = 1f;
        static boolean invert;
        static boolean isWallpaperChatParallaxEnabled() { return true; }
        static boolean isWallpaperSwipeEnabled() { return true; }
        static boolean isWallpaperTouchRipplesEnabled() { return true; }
        static boolean isWallpaperParallaxInvert() { return invert; }
        static float getWallpaperSwipeScale() { return gain; }
    }
    static class LiveWallpaperRenderer {
        static boolean animation = true;
        int swipes, taps, releases;
        float lastVx, lastVy;
        static boolean areMotionAnimationsEnabled() { return animation; }
        void addScrollParallaxY(float y) {}
        void onTouchSwipe(float x, float y, float vx, float vy) { swipes++; }
        void onTap(float x, float y) { taps++; }
        void onTouchRelease(float vx, float vy) { releases++; lastVx = vx; lastVy = vy; }
    }
    static class WallpaperMotion { static float release(float last, float v, long ms) { return v; } }
    static class AndroidUtilities { static int dp(float v) { return Math.round(v); } }
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2,
                ACTION_CANCEL = 3, ACTION_POINTER_DOWN = 5, ACTION_POINTER_UP = 6;
        int action, pointers, x, time;
        MotionEvent(int a, int p, int x, int t) { action=a; pointers=p; this.x=x; time=t; }
        int getActionMasked() { return action; }
        int getPointerCount() { return pointers; }
        float getX() { return x; }
        float getY() { return 100; }
        long getEventTime() { return time; }
    }
    boolean chatWallpaperStylingAllowed = true, chatTouchTracking, chatTouchMovedFar;
    int syncedSource;
    float chatParallaxTargetX, chatParallaxTargetY, chatTouchDownX, chatTouchDownY,
          chatTouchLastX, chatTouchLastY, swipeVx, swipeVy;
    long swipeTime;
    LiveWallpaperRenderer chatLiveRenderer;
    WallpaperMotionCheck backgroundView;
    int getHeight() { return 640; }
    int getWidth() { return 360; }
    void invalidate() {}
    static void require(boolean value) { if (!value) throw new AssertionError(); }
""", """
    void verify() {
        addChatWallpaperParallax(50, 50);
        float normal = chatParallaxTargetX;
        require(normal < 0);
        chatParallaxTargetX = chatParallaxTargetY = 0;
        CustomUiConfig.invert = true;
        addChatWallpaperParallax(50, 50);
        require(chatParallaxTargetX == -normal && chatParallaxTargetY > 0);
        chatParallaxTargetX = chatParallaxTargetY = 0;
        CustomUiConfig.gain = 0f;
        addChatWallpaperParallax(50, 50);
        require(chatParallaxTargetX == 0 && chatParallaxTargetY == 0);
        CustomUiConfig.gain = 1f;
        LiveWallpaperRenderer.animation = false;
        addChatWallpaperParallax(50, 50);
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 1, 30, 0));
        require(chatParallaxTargetX == 0 && !chatTouchTracking && chatLiveRenderer == null);
        LiveWallpaperRenderer.animation = true;
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 1, 10, 0));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, 1, 30, 16));
        require(chatLiveRenderer.swipes == 1 && chatTouchTracking);
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_POINTER_DOWN, 2, 30, 25));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_POINTER_UP, 2, 30, 27));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, 1, 300, 30));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, 1, 300, 40));
        require(chatLiveRenderer.swipes == 1 && chatLiveRenderer.taps == 0);
        require(chatLiveRenderer.releases == 1 && chatLiveRenderer.lastVx == 0 && chatLiveRenderer.lastVy == 0);
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 1, 50, 80));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, 1, 50, 90));
        require(chatLiveRenderer.taps == 1);
        chatWallpaperStylingAllowed = false;  // A protected route cannot create new synthetic ripples.
        int before = chatLiveRenderer.taps;
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 1, 120, 400));
        onChatTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, 1, 120, 401));
        require(chatLiveRenderer.taps == before && !chatTouchTracking);
    }
    public static void main(String[] args) { new WallpaperMotionCheck().verify(); }
}
""")

    def test_video_uses_still_until_rendering_and_pauses_when_motion_disabled(self):
        self.run_java("WallpaperVideoPlaybackCheck", MOD / "ui/Components/LiveVideoBackdropView.java", [
            "isShowingVideo", "canDrawVideo", "setPlaybackActive", "applyPlaybackSpeed",
        ], """
import java.io.File;
class WallpaperVideoPlaybackCheck {
    static class Build {
        static class VERSION { static final int SDK_INT = 23; }
        static class VERSION_CODES { static final int M = 23; }
    }
    static class LiveWallpaperRenderer {
        static boolean motion = true;
        static boolean areMotionAnimationsEnabled() { return motion; }
    }
    static class FileLog { static void e(Throwable error) { throw new AssertionError(error); } }
    static class CustomUiConfig { static float getWallpaperAnimSpeedScale() { return 1.5f; } }
    static class Params {
        float speed = 1f;
        Params setSpeed(float value) { speed = value; return this; }
    }
    static class MediaPlayer {
        boolean playing;
        Params params = new Params();
        boolean isPlaying() { return playing; }
        void start() { playing = true; }
        void pause() { playing = false; }
        Params getPlaybackParams() { return params; }
        void setPlaybackParams(Params updated) { params = updated; }
    }
    File currentFile = new File("test.mp4");
    boolean videoFrameReady, playbackActive, playbackFailed, playerPrepared = true;
    float appliedPlaybackSpeed = 1f;
    MediaPlayer mediaPlayer = new MediaPlayer();
    static void require(boolean value) { if (!value) throw new AssertionError(); }
""", """
    void verify() {
        setPlaybackActive(true);
        require(mediaPlayer.isPlaying() && canDrawVideo() && !isShowingVideo());
        require(mediaPlayer.params.speed == 1.5f);
        videoFrameReady = true;
        require(isShowingVideo());
        LiveWallpaperRenderer.motion = false;
        setPlaybackActive(true);
        require(!mediaPlayer.isPlaying() && !canDrawVideo() && !isShowingVideo());
        LiveWallpaperRenderer.motion = true;
        playbackFailed = true;
        require(!canDrawVideo() && !isShowingVideo());
    }
    public static void main(String[] args) { new WallpaperVideoPlaybackCheck().verify(); }
}
""")

    def test_renderer_inverts_kinetic_velocity(self):
        self.run_java("WallpaperVelocityCheck", MOD / "ui/Components/LiveWallpaperRenderer.java", [
            "getVelocityX", "getVelocityY",
        ], """
class WallpaperVelocityCheck {
    static class CustomUiConfig {
        static boolean invert;
        static boolean isWallpaperParallaxInvert() { return invert; }
    }
    static class Spring { float velocity() { return 0.6f; } }
    Spring springX = new Spring(), springY = new Spring();
    float impulseX = 0.8f, impulseY = 0.9f;
""", """
    public static void main(String[] args) {
        WallpaperVelocityCheck renderer = new WallpaperVelocityCheck();
        float x = renderer.getVelocityX(), y = renderer.getVelocityY();
        CustomUiConfig.invert = true;
        if (x == 0 || y == 0 || renderer.getVelocityX() != -x || renderer.getVelocityY() != -y) {
            throw new AssertionError("inverse positions and velocities must agree");
        }
    }
}
""")

    def test_undecodable_video_does_not_replace_selected_draft(self):
        self.run_java("WallpaperVideoInputCheck", MOD / "messenger/forkgram/MainScreenBackground.java", [
            "saveDraftVideoFromUri", "deliverDraftImport",
        ], """
import java.io.*;
import java.nio.file.*;
class WallpaperVideoInputCheck {
    static final long MAX_VIDEO_IMPORT_BYTES = 5000;
    static File draft;
    static boolean decodes;
    static class Bitmap {}
    static class Uri {}
    static class Context { ContentResolver getContentResolver() { return new ContentResolver(); } }
    static class ContentResolver { InputStream openInputStream(Uri uri) { return new ByteArrayInputStream(new byte[]{1, 2}); } }
    static class ApplicationLoader { static Context applicationContext = new Context(); }
    static class DraftImportOwner { boolean isCurrent() { return true; } }
    static class AndroidUtilities { static void runOnUIThread(Runnable r) { r.run(); } }
    static class Utilities {
        interface Callback<T> { void run(T value); }
        static class Queue { void postRunnable(Runnable r) { r.run(); } }
        static Queue globalQueue = new Queue();
    }
    static class FileLog { static void e(Throwable e) { throw new AssertionError(e); } }
    static class WallpaperDraftCommit {
        static boolean replace(File staged, File target) {
            try {
                Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException error) { throw new AssertionError(error); }
        }
    }
    static File getDraftLiveVideoFile() { return draft; }
    static Bitmap extractVideoFirstFrame(File f) { return decodes ? new Bitmap() : null; }
    static final int SOURCE_PRESET_MOUNTAINS = 0;
    static Bitmap createPresetBitmap(int src, int w, int h) { return new Bitmap(); }
    static void require(boolean value) { if (!value) throw new AssertionError(); }
""", """
    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("wallpaper-video-test").toFile();
        draft = new File(dir, "current.mp4");
        try {
            Files.write(draft.toPath(), new byte[]{42});
            saveDraftVideoFromUri(null, new Uri(), new DraftImportOwner(), preview -> require(preview == null));
            require(Files.readAllBytes(draft.toPath())[0] == 42 && dir.list().length == 1);
            decodes = true;
            saveDraftVideoFromUri(null, new Uri(), new DraftImportOwner(), preview -> require(preview != null));
            require(Files.readAllBytes(draft.toPath())[0] == 1 && dir.list().length == 1);
        } finally {
            for (File file : dir.listFiles()) file.delete();
            dir.delete();
        }
    }
}
""")

    def test_open_editor_refreshes_applied_media_without_replacing_draft(self):
        self.run_java("WallpaperEditorCheck", MOD / "ui/MainScreenStyleActivity.java", ["refreshDraft"], """
class WallpaperEditorCheck {
    static class MainScreenBackground {
        static final int SOURCE_CUSTOM_PHOTO = 1, SOURCE_LIVE_VIDEO = 2, SOURCE_LIVE_APK_ART = 3;
        static long version;
        static long getVersion() { return version; }
    }
    static class Draft {
        int source = 1, blur, style, transparency;
        boolean zoom, newMedia, folderCarousel, autoHideBars;
        void refresh(Object settings) {}
    }
    static class Control {
        void updateTitle() {}
        void setStep(int n, boolean animate) {}
        void setText(String x) {}
        void setChecked(boolean a, boolean b) {}
        void setSelectedStyle(int s, boolean animate) {}
        void invalidate() {}
    }
    Draft draft = new Draft();
    long observedWallpaperVersion;
    boolean refreshPending;
    Object fragmentView = new Object();
    Control previewCard = new Control(), transparencySlider = new Control(),
            transparencyPercentText = new Control(), blurSlider = new Control(), blurPercentText = new Control(),
            zoomSwitch = new Control(), carouselSwitch = new Control(), autoHideSwitch = new Control(),
            stylePicker = new Control();
    int reloads;
    Object savedSettings() { return null; }
    String percent(int step) { return ""; }
    void requestPreviewRender() {}
    void refreshScopeSwitches() {}
    void loadDraftBaseAndRefresh() { reloads++; }
""", """
    public static void main(String[] args) {
        WallpaperEditorCheck editor = new WallpaperEditorCheck();
        editor.refreshDraft();
        if (editor.reloads != 0) throw new AssertionError();
        MainScreenBackground.version++;
        editor.refreshDraft();
        editor.refreshDraft();
        if (editor.reloads != 1) throw new AssertionError("same-source committed replacement must load once");
        MainScreenBackground.version++;
        editor.draft.newMedia = true;
        editor.refreshDraft();
        if (editor.reloads != 1) throw new AssertionError("external commit discarded local draft");
    }
}
""")

    def test_apk_dismissal_and_failed_handoff_leave_prior_wallpaper_alone(self):
        self.run_java("WallpaperApkCheck", MOD / "messenger/forkgram/LiveWallpaperApkImporter.java", [
            "discardPendingApk", "installPendingApk",
        ], """
import java.io.File;
import java.nio.file.Files;
class WallpaperApkCheck {
    static class ImportResult {
        File pendingApk;
        boolean success = true, hasWallpaperService = true;
        String appLabel = "label", packageName = "pkg", wallpaperServiceName = "service";
    }
    static class Activity {}
    static class MainScreenBackground {
        static File imported, dir;
        static File getImportedApkFile() { return imported; }
        static File getApkCacheDir() { return dir; }
        static void saveApkMetadata(String label, String pack, String service, String path) { imported = new File(path); }
    }
    static boolean opened;
    static boolean launchApkInstaller(Activity agent, File file) { return opened && file.isFile(); }
    static void require(boolean value) { if (!value) throw new AssertionError(); }
""", """
    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("wallpaper-apk-test").toFile();
        MainScreenBackground.dir = dir;
        File previous = new File(dir, "previous.apk");
        File newer = new File(dir, "newer.apk");
        try {
            previous.createNewFile();
            newer.createNewFile();
            MainScreenBackground.imported = previous;
            ImportResult result = new ImportResult();
            result.pendingApk = newer;
            require(!installPendingApk(new Activity(), result));
            require(previous.isFile() && newer.isFile() && MainScreenBackground.imported.equals(previous));
            discardPendingApk(result);
            require(previous.isFile() && !newer.exists() && MainScreenBackground.imported.equals(previous));
            newer.createNewFile();
            result.pendingApk = newer;
            opened = true;
            result.hasWallpaperService = false;
            require(!installPendingApk(new Activity(), result) && previous.isFile());
            result.hasWallpaperService = true;
            require(installPendingApk(new Activity(), result));
            discardPendingApk(result);
            require(!previous.exists() && newer.isFile() && MainScreenBackground.imported.equals(newer));
        } finally {
            newer.delete();
            previous.delete();
            dir.delete();
        }
    }
}
""")


if __name__ == "__main__":
    unittest.main()
