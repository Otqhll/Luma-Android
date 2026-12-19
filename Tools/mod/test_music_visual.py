"""Music interface checks without a Telegram session, media file, network, or Android device."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


UI = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram/ui"


class MusicVisualTest(unittest.TestCase):
    def test_clock_recovers_both_values_when_the_window_grows(self):
        stack = (UI / "MusicTextStack.java").read_text()
        clock = re.search(r"    static final class Clock.+?^    }", stack, re.M | re.S)
        self.assertIsNotNone(clock)
        source = """
class MusicClockFixture {
    static class Context {}
    static class MeasureSpec {
        static final int UNSPECIFIED = -1;
        static int getMode(int spec) { return spec < 0 ? UNSPECIFIED : 1; }
        static int getSize(int spec) { return spec; }
    }
    static class TextUtils {
        static boolean equals(CharSequence a, CharSequence b) { return java.util.Objects.equals(a, b); }
        static class TruncateAt { static final Object END = new Object(); }
    }
    static class Paint { float measureText(String word) { return word.length() * 6f; } }
    static class TextView {
        CharSequence value, description;
        int width, changes;
        TextView(Context c) {}
        protected void onMeasure(int measureWidth, int measureHeight) { width = measureWidth; }
        Paint getPaint() { return new Paint(); }
        int getWidth() { return width; }
        int getCompoundPaddingLeft() { return 2; } int getCompoundPaddingRight() { return 2; }
        void setTextSize(int s) {} void setSingleLine(boolean b) {} void setEllipsize(Object o) {}
        CharSequence getText() { return value; }
        CharSequence getContentDescription() { return description; }
        void setContentDescription(CharSequence next) { description = next; }
        void setText(CharSequence next) { changes++; value = next; }
    }

    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        Clock view = new Clock(new Context());
        view.bind("1:23", "98:00", null);
        expect(view.getContentDescription().equals("1:23 / 98:00"));
        view.onMeasure(40, 16); expect(view.getText().equals("1:23"));
        int n = view.changes;
        view.bind("1:23", "98:00", null); expect(view.changes == n);
        view.onMeasure(100, 16); expect(view.getText().equals("1:23 / 98:00"));
        view.bind("1:23", "98:00", "Loading");
        expect(view.getText().equals("Loading") && view.getContentDescription().equals("Loading"));
        view.bind("0:00", "3:07", null);
        expect(view.getText().equals("0:00 / 3:07"));
        view.onMeasure(72, 16); expect(view.getText().equals("0:00 / 3:07"));
        view.onMeasure(68, 16); expect(view.getText().equals("0:00"));
    }
""" + clock.group() + "\n}\n"
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "MusicClockFixture.java"
            f.write_text(source)
            subprocess.run(["java", str(f)], check=True, capture_output=True, text=True)

    def test_wallpaper_surface_wraps_only_the_existing_screen(self):
        music = (UI / "MusicFolderActivity.java").read_text()
        self.assertIn("FrameLayout surface = LumaSettingsSurface.wrap(this, root);", music)
        self.assertIn("fragmentView = surface;", music)
        self.assertNotIn("v.setBackgroundColor(p.page())", music)
        self.assertNotIn("new LiveWallpaperRenderer", music)
        self.assertIn("insetMusicCard(v, roundedAction(12, p.surface(), p), 1)", music)
        self.assertIn("v.setTextColor(v.isActivated() ? p.surfaceAccent() : p.surfaceText())", music)

    def test_queue_keeps_click_safety_and_marks_current_in_words(self):
        music = (UI / "MusicFolderActivity.java").read_text()
        self.assertIn("if (labelPress.matchesTrack()) play(track);", music)
        self.assertIn("labelPress.matchesTrack() && edit(track)", music)
        self.assertIn("label.setOnTouchListener(labelPress);", music)
        self.assertIn('getString(R.string.ModMusicQueueCurrent) + ": " + name', music)
        self.assertIn("label.setSelected(current);", music)

    def test_welcome_is_only_for_an_empty_unfiltered_library(self):
        music = (UI / "MusicFolderActivity.java").read_text()
        self.assertIn("boolean emptyLibrary = !loading && playlist == null && shelf == Shelf.ALL\n"
                      "                && query.trim().isEmpty() && library.tracks.isEmpty();", music)
        self.assertIn("libraryWelcome.setVisibility(emptyLibrary ? View.VISIBLE : View.GONE);", music)
        self.assertIn("R.drawable.msg_add, v -> pickAudio()", music)
        self.assertIn("R.drawable.msg_bot, v -> bot.open()", music)


if __name__ == "__main__":
    unittest.main()
