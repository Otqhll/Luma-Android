"""Exercises the actual channel wallpaper source and style selectors with synthetic sources."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
FRAME = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/SizeNotifierFrameLayout.java"


class ChannelWallpaperTest(unittest.TestCase):
    def test_inherited_channel_uses_home_appearance_once(self):
        src = FRAME.read_text(encoding="utf-8")
        names = (
            "selectedWallpaper", "hasChatPhotoGlass", "usesHomeChannelWallpaper",
            "wallpaperStyle", "wallpaperBlur", "syncedVideoBlur", "legacyBackgroundBlur",
        )
        methods = []
        for name in names:
            match = re.search(rf"    private (?:int|boolean) {name}\([^)]*\) \{{.*?\n    \}}", src, re.S)
            self.assertIsNotNone(match, name)
            methods.append(match.group())
        fixtures = """
class ChannelWallpaperCheck {
    static class MainScreenBackground {
        static final int SOURCE_NONE = 0, STYLE_NORMAL = 0;
        static int homeSource = 1, homeStyle = 0, homeBlur = 2;
        static int getSource() { return homeSource; }
        static int getStyle() { return homeStyle; }
        static int getBlurStep() { return homeBlur; }
        static boolean isPhoto(int source) { return source == 1; }
        static boolean isProceduralLive(int source) { return source == 2; }
    }
    static class ChatGlassStyle {
        static int getStyle() { return 2; }
        static int getBlurStep() { return 5; }
    }
    enum PersonalOption {
        CHANNEL_WALLPAPER;
        static boolean channelSync = true;
        boolean enabled() { return channelSync; }
    }
    static class CustomUiConfig {
        static boolean isWallpaperSyncToChats() { return true; }
    }
    boolean chatGlassStyleEnabled = true, channel = true;
    int syncedSource;
    boolean isWallpaperChannel() { return channel; }
    static void require(boolean value) {
        if (!value) throw new AssertionError("incorrect wallpaper routing");
    }
"""
        scenarios = """
    void verify() {
        for (int source = 1; source <= 4; source++) {
            MainScreenBackground.homeSource = source;
            syncedSource = selectedWallpaper();
            require(syncedSource == source && usesHomeChannelWallpaper());
            require(wallpaperStyle(usesHomeChannelWallpaper()) == 0);
            require(wallpaperBlur(usesHomeChannelWallpaper()) == 2);
            require(syncedVideoBlur() == 2 && legacyBackgroundBlur() == 0);
        }
        MainScreenBackground.homeStyle = 1;
        require(wallpaperStyle(usesHomeChannelWallpaper()) == 1);
        PersonalOption.channelSync = false;
        syncedSource = selectedWallpaper();
        require(syncedSource == 0 && !usesHomeChannelWallpaper() && legacyBackgroundBlur() == 5);
        require(wallpaperStyle(usesHomeChannelWallpaper()) == 2);
        channel = false;
        syncedSource = selectedWallpaper();
        require(syncedSource != 0 && !usesHomeChannelWallpaper() && syncedVideoBlur() == 0);
        require(wallpaperBlur(usesHomeChannelWallpaper()) == 5);
        chatGlassStyleEnabled = false;
        syncedSource = selectedWallpaper();
        require(syncedSource == 0 && legacyBackgroundBlur() == 0);
    }
    public static void main(String[] args) { new ChannelWallpaperCheck().verify(); }
}
"""
        with tempfile.TemporaryDirectory() as work:
            test = Path(work) / "ChannelWallpaperCheck.java"
            test.write_text(fixtures + "\n".join(methods) + scenarios, encoding="utf-8")
            result = subprocess.run(["java", str(test)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("home ? 0f : AndroidUtilities.dpf2(blurStep * 7.2f)", src)
        self.assertIn("MainScreenBackground.drawInheritedChatWallpaper(canvas", src)
        self.assertIn("video.setVideoConfig(MainScreenBackground.getLiveVideoFile(), MainScreenBackground.isZoom(), syncedVideoBlur())", src)

    def test_home_and_chat_transition_do_not_overwrite_pending_render_slot(self):
        src = (ROOT / "TMessagesProj/src/mod/java/org/telegram/messenger/forkgram/MainScreenBackground.java").read_text(
            encoding="utf-8"
        )
        signatures = (
            r"public static void drawBackgroundWithParallax\(",
            r"public static void drawInheritedChatWallpaper\(",
            r"public static void drawChatPhoto\(Canvas canvas, int width, int height, int source,",
        )
        methods = []
        for pattern in signatures:
            match = re.search(rf"    {pattern}.*?\n    \}}", src, re.S)
            self.assertIsNotNone(match, pattern)
            methods.append(match.group())
        fixtures = """
class WallpaperCacheCheck {
    static final int STYLE_NORMAL = 0;
    static final class Canvas {}
    static final class Cache { int width, blur, style; }
    static final Cache home = new Cache(), chat = new Cache();
    static final class ChatGlassStyle {
        static int style;
        static int getStyle() { return style; }
        static int getBlurStep() { return 5; }
    }
    static int getStyle() { return 2; }
    static int getBlurStep() { return 3; }
    static boolean isPhoto(int source) { return source == 1; }
    static void drawPhoto(Canvas canvas, int w, int h, int source, float x, float y, Runnable ready,
                          int style, int blur, Cache cache) {
        cache.width = w;
        cache.blur = blur;
        cache.style = style;
    }
    static void positionGlass(Canvas canvas, int w, int h, int style, float x, float y) {}
"""
        scenarios = """
    static void require(boolean value) {
        if (!value) throw new AssertionError("home/chat rendition slots or inherited style collided");
    }
    public static void main(String[] args) {
        Canvas canvas = new Canvas();
        drawBackgroundWithParallax(canvas, 1000, 1700, 1, 0, 0, null);
        drawInheritedChatWallpaper(canvas, 700, 1600, 1, 0, 0, null);
        require(home.width == 1000 && chat.width == 700);
        require(chat.style == 2 && chat.blur == 3);
        drawChatPhoto(canvas, 720, 1600, 1, 0, 0, null);
        require(home.width == 1000 && chat.width == 720);
        require(chat.style == 2 && chat.blur == 3);
        ChatGlassStyle.style = 1;
        drawChatPhoto(canvas, 730, 1600, 1, 0, 0, null);
        require(home.width == 1000 && chat.width == 730);
        require(chat.style == 1 && chat.blur == 5);
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            test = Path(work) / "WallpaperCacheCheck.java"
            test.write_text(fixtures + "\n".join(methods) + scenarios, encoding="utf-8")
            result = subprocess.run(["java", str(test)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
