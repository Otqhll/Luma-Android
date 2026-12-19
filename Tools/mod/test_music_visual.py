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

    def test_pairs_measure_and_mirror_the_same_controls_without_sdk(self):
        # Exercise the two actual ViewGroup methods. No Android SDK, album assets or media needed.
        pair = (UI / "MusicPairLayout.java").read_text()
        methods = re.findall(r"    @Override protected void on(?:Measure|Layout)\(.+?^    }", pair, re.M | re.S)
        self.assertEqual(len(methods), 2)
        fixture = """
import java.util.function.ToIntFunction;
class MusicPairFixture {
    static int dp(int d) { return d; }
    static class MeasureSpec {
        static final int UNSPECIFIED = 0, EXACTLY = 1 << 30;
        static int getMode(int s) { return s & ~0x3fffffff; }
        static int getSize(int s) { return s & 0x3fffffff; }
        static int makeMeasureSpec(int n, int mode) { return n | mode; }
    }
    static class LayoutParams { static final int WRAP_CONTENT = -2; }
    static class Box {
        int wanted, height, w, l, t, r, b;
        Box(int width, int height) { wanted = width; this.height = height; }
        void measure(int ws, int hs) { w = MeasureSpec.getSize(ws); }
        int getMeasuredState() { return 0; } int getMeasuredHeight() { return height; }
        int getMeasuredWidth() { return w; }
        void layout(int l, int t, int r, int b) { this.l=l; this.t=t; this.r=r; this.b=b; }
    }
    static class Group {
        int mw, mh; static final int MEASURED_HEIGHT_STATE_SHIFT = 16;
        protected void onMeasure(int ws,int hs) {} protected void onLayout(boolean c,int l,int t,int r,int b) {}
        void setMeasuredDimension(int w,int h) {mw=w;mh=h;}
        int getPaddingLeft(){return 3;} int getPaddingRight(){return 5;}
        int getPaddingTop(){return 7;} int getPaddingBottom(){return 9;}
        static int getChildMeasureSpec(int s,int p,int size){return MeasureSpec.UNSPECIFIED;}
        static int resolveSizeAndState(int n,int s,int st){return n;} static int combineMeasuredStates(int x,int y){return 0;}
    }
    static class Pair extends Group {
        Box first=new Box(120,54), second=new Box(132,60);
        boolean rtl, stacked; final int horizontalGap=10,verticalGap=8;
        final ToIntFunction<Box> required=b->b.wanted;
""" + "\n".join(methods) + """
        void at(int width){onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),0);
            onLayout(true,0,0,mw,mh);}
    }
    static void expect(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(boolean rtl:new boolean[]{false,true}){
            Pair p=new Pair();p.rtl=rtl;Box stable=p.second;
            p.at(282); expect(!p.stacked && p.first.w==132 && p.second.w==132);
            expect((rtl?p.first.l-p.second.r:p.second.l-p.first.r)==10 && p.mh==76);
            p.at(281); expect(p.stacked && p.first.w==273 && p.second.w==273);
            expect(p.second.t-p.first.b==8 && p.first.l==3 && p.second.r==276 && p.mh==138);
            p.at(283); expect(!p.stacked && p.first.w==132 && p.second.w==133 && p.second==stable);
            p.first.wanted=280; p.at(510); expect(p.stacked);
            p.onMeasure(MeasureSpec.UNSPECIFIED,0);expect(p.mw==578 && !p.stacked);
            p.at(0);expect(p.first.w==0 && p.second.w==0);
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "MusicPairFixture.java"
            f.write_text(fixture)
            subprocess.run(["java", str(f)], check=True, capture_output=True, text=True)

    def test_compact_queue_keeps_native_seek_and_existing_menu(self):
        music = (UI / "MusicFolderActivity.java").read_text()
        self.assertIn("if (queueShortcut.isShown() && queueShortcut.isEnabled() && player.fullTrack()) showQueue();", music)
        self.assertIn("case 0 -> showQueue();", music)
        self.assertIn("|| visibleQueue != null) return;", music)
        self.assertIn("seek.setAccessibilityDelegate(new View.AccessibilityDelegate()", music)
        self.assertIn("R.string.ModMusicVisualSeekTime, time.getContentDescription()", music)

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
        self.assertIn("current ? R.string.ModMusicVisualCurrentAt : R.string.ModMusicVisualQueueMeta", music)
        self.assertIn("LocaleController.formatString(format, number, name)", music)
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
