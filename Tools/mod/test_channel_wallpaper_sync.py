"""Exercise the actual presentation routing with synthetic Home, regular chat, and broadcast state."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
MOD = ROOT / "TMessagesProj/src/mod/java/org/telegram"
FRAME = MAIN / "Components/SizeNotifierFrameLayout.java"
CHAT = MAIN / "ChatActivity.java"
FORK = MOD / "messenger/forkgram"


class ChannelWallpaperTest(unittest.TestCase):
    def method(self, source, signature):
        method = re.search(rf"    {signature}.*?\n    \}}", source, re.S)
        self.assertIsNotNone(method, signature)
        return method.group()

    def run_java(self, name, java):
        with tempfile.TemporaryDirectory() as work:
            test = Path(work) / f"{name}.java"
            test.write_text(java, encoding="utf-8")
            result = subprocess.run(["java", str(test)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_inheritance_uses_one_home_pass_for_channels_and_regular_chats(self):
        src = FRAME.read_text(encoding="utf-8")
        names = ("selectedWallpaper", "usesHomeWallpaper", "wallpaperStyle", "legacyBackgroundBlur")
        methods = [self.method(src, rf"private (?:int|boolean) {name}\(") for name in names]
        fixtures = """
class WallpaperRouteCheck {
    static class MainScreenBackground {
        static final int SOURCE_NONE = 0, STYLE_NORMAL = 0;
        static int homeSource = 1, homeStyle = 0;
        static int getSource() { return homeSource; }
        static int getStyle() { return homeStyle; }
    }
    static class ChatGlassStyle {
        static int getStyle() { return 5; } // A stale Liquid preference cannot override linked Home Normal.
        static int getBlurStep() { return 4; }
    }
    enum PersonalOption {
        CHANNEL_WALLPAPER;
        static boolean channelSync = true;
        boolean enabled() { return channelSync; }
    }
    static class CustomUiConfig {
        static boolean chatSync = true;
        static boolean isWallpaperSyncToChats() { return chatSync; }
    }
    boolean chatGlassStyleEnabled = true, nativeOnly, channel = true, chatWallpaperStylingAllowed;
    int syncedSource;
    boolean isWallpaperChannel() { return channel; }
    boolean mayStyleChatWallpaper() { return !nativeOnly; }
    void refresh() {
        chatWallpaperStylingAllowed = chatGlassStyleEnabled && mayStyleChatWallpaper();
        syncedSource = selectedWallpaper();
    }
    static void require(boolean value) {
        if (!value) throw new AssertionError("incorrect wallpaper routing");
    }
"""
        scenarios = """
    void verify() {
        for (boolean broadcast : new boolean[]{true, false}) {
            channel = broadcast;
            for (int source : new int[]{3, 5, 6, 14, 15, 26}) { // photos, video, and both kinds of live wallpaper
                MainScreenBackground.homeSource = source;
                MainScreenBackground.homeStyle = 0;
                refresh();
                require(syncedSource == source && usesHomeWallpaper());
                require(wallpaperStyle() == 0 && legacyBackgroundBlur() == 0);
                MainScreenBackground.homeStyle = 2;
                require(wallpaperStyle() == 2 && legacyBackgroundBlur() == 0);
            }
            if (channel) PersonalOption.channelSync = false;
            else CustomUiConfig.chatSync = false;
            refresh();
            require(!usesHomeWallpaper() && legacyBackgroundBlur() == 4 && wallpaperStyle() == 5);
            PersonalOption.channelSync = CustomUiConfig.chatSync = true;
            nativeOnly = true; // Secret, preview, protected, native per-dialog wallpaper.
            refresh();
            require(!usesHomeWallpaper() && legacyBackgroundBlur() == 0 && wallpaperStyle() == 0);
            nativeOnly = false;
        }
        MainScreenBackground.homeSource = 0;
        refresh();
        require(!usesHomeWallpaper() && legacyBackgroundBlur() == 4 && wallpaperStyle() == 5);
        chatGlassStyleEnabled = false;
        MainScreenBackground.homeSource = 3;
        refresh();
        require(!usesHomeWallpaper() && legacyBackgroundBlur() == 0 && wallpaperStyle() == 0);
    }
    public static void main(String[] args) { new WallpaperRouteCheck().verify(); }
}
"""
        self.run_java("WallpaperRouteCheck", fixtures + "\n".join(methods) + scenarios)
        self.assertIn("MainScreenBackground.isZoom(), 0f, !paused, sceneReady", src)
        self.assertIn("MainScreenBackground.drawInheritedChatWallpaper(canvas", src)
        self.assertIn("video.setVideoConfig(MainScreenBackground.getLiveVideoFile(), MainScreenBackground.isZoom(), MainScreenBackground.getBlurStep())", src)
        self.assertIn("finishedPhoto ? MainScreenBackground.STYLE_NORMAL : wallpaperStyle()", src)
        self.assertNotIn("drawChatPhoto(", src)

    def test_native_protected_and_dialog_wallpapers_win(self):
        source = CHAT.read_text(encoding="utf-8")
        block = source.split("protected boolean mayStyleChatWallpaper() {", 1)[1].split("\n        }", 1)[0]
        self.assertIn("currentEncryptedChat != null", block)
        self.assertIn("isInPreviewMode()", block)
        self.assertIn("isPeerNoForwards()", block)
        self.assertIn("!themeDelegate.hasOwnWallpaper()", block)
        self.assertIn("return wallpaper != null || backgroundDrawable != null", source)
        self.assertIn("boolean fwdChanged = isPeerNoForwards() != fwdBefore;\n                if (fwdChanged) refreshConversationWallpaper();", source)
        self.assertIn("if (isPeerNoForwards() != fwdBefore) refreshConversationWallpaper();", source)
        self.assertIn("if (conversationWallpaperWindow)", source)

    def test_home_and_chat_transition_do_not_overwrite_pending_render_slots(self):
        src = (FORK / "MainScreenBackground.java").read_text(encoding="utf-8")
        signatures = (r"public static void drawBackgroundWithParallax\(", r"public static void drawInheritedChatWallpaper\(")
        methods = [self.method(src, signature) for signature in signatures]
        fixtures = """
class WallpaperCacheCheck {
    static final class Canvas {}
    static final class Cache { int width, blur, style; }
    static final Cache home = new Cache(), chat = new Cache();
    static int style = 5, blur = 3, photoFinishes;
    static int getStyle() { return style; }
    static int getBlurStep() { return blur; }
    static boolean isPhoto(int source) { return source == 1; }
    static void drawPhoto(Canvas canvas, int w, int h, int source, float x, float y, Runnable ready,
                          int style, int blur, Cache cache) {
        cache.width = w;
        cache.blur = blur;
        cache.style = style;
    }
    static void positionGlass(Canvas canvas, int w, int h, int style, float x, float y) {
        if (style != 0) photoFinishes++;
    }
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
        require(chat.style == 5 && chat.blur == 3 && photoFinishes == 1);
        drawInheritedChatWallpaper(canvas, 710, 1600, 5, 0, 0, null);
        require(photoFinishes == 1); // Video/live finishes are added by the container once.
        style = 0;
        blur = 1;
        drawInheritedChatWallpaper(canvas, 720, 1600, 1, 0, 0, null);
        require(home.width == 1000 && chat.width == 720);
        require(chat.style == 0 && chat.blur == 1 && photoFinishes == 1);
    }
}
"""
        self.run_java("WallpaperCacheCheck", fixtures + "\n".join(methods) + scenarios)
        self.assertIn("cache != chat || BackdropRenderKey.sameAppearance", src)

    def test_default_links_do_not_overwrite_explicit_off_and_studio_uses_linked_style(self):
        ui_config = (FORK / "CustomUiConfig.java").read_text(encoding="utf-8")
        channel_option = (FORK / "PersonalOption.java").read_text(encoding="utf-8")
        studio = (MOD / "ui/CustomInterfaceStudioActivity.java").read_text(encoding="utf-8")
        self.assertIn("p.getBoolean(P_WP_SYNC_TO_CHATS, true)", ui_config)
        self.assertIn("putBoolean(P_WP_SYNC_TO_CHATS, enabled)", ui_config)
        self.assertIn("getBoolean(key, this == CHANNEL_WALLPAPER)", channel_option)
        self.assertIn("style = chat && !inheritsHome ? ChatGlassStyle.getStyle() : MainScreenBackground.getStyle();", studio)
