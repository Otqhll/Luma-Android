"""Exercise the actual winter hooks with a recording Canvas (no Android or account needed)."""
from pathlib import Path
import re
import subprocess
import tempfile
import unittest


SOURCE = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
MOD = SOURCE / "mod/java/org/telegram/ui"
TABS = SOURCE / "main/java/org/telegram/ui/Components/glass/GlassTabView.java"


def method(path, declaration):
    source = path.read_text()
    start = source.index("    " + declaration)
    return source[start:source.index("\n    }", start) + len("\n    }")]


FIXTURES = """
class Canvas {
    float x, y, w, h, dx, dy;
    int saves, restores, art, draws;
    void save() { saves++; }
    void restore() { restores++; dx = dy = 0; }
    void translate(float x, float y) { dx = x; dy = y; }
}
class LumaWinterLights {
    static boolean enabled;
    static java.util.List<Runnable> watchers = new java.util.ArrayList<>();
    static boolean isEnabled() { return enabled; }
    static Runnable observe(Runnable listener) { watchers.add(listener); return () -> watchers.remove(listener); }
    static void change(boolean value) {
        enabled = value;
        for (Runnable listener : java.util.List.copyOf(watchers)) listener.run();
    }
    static void draw(Canvas c, float w, float h) {
        c.art++; c.x=c.dx; c.y=c.dy; c.w=w; c.h=h;
    }
}
"""


class WinterMusicDockTest(unittest.TestCase):
    def run_java(self, body):
        with tempfile.TemporaryDirectory() as work:
            runner = Path(work) / "Check.java"
            runner.write_text(body + FIXTURES)
            result = subprocess.run(["java", str(runner)], text=True, capture_output=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_player_keeps_layout_and_cleans_up_its_preference_listener(self):
        panel = re.sub(r"^(package|import) .*;\n", "",
                       (MOD / "WinterMusicPanel.java").read_text(), flags=re.M)
        self.run_java("""
class Check {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        for (boolean rtl : new boolean[]{false,true}) {
            LocaleController.isRTL = rtl;
            WinterMusicPanel panel = new WinterMusicPanel(new Context());
            check(panel.direction == (rtl ? 1 : 0) && panel.orientation == 9);
            check(LumaWinterLights.watchers.isEmpty());
            panel.onAttachedToWindow();
            panel.onAttachedToWindow();
            check(LumaWinterLights.watchers.size() == 1);
            Canvas off = new Canvas();
            panel.dispatchDraw(off);
            check(off.art == 0 && off.draws == 1 && off.saves == 0);
            LumaWinterLights.change(true);
            check(panel.invalidated == 1);
            Canvas on = new Canvas();
            panel.dispatchDraw(on);
            check(on.art == 1 && on.draws == 1 && on.saves == on.restores);
            check(on.x == 54 && on.y == 1 && on.w == 92 && on.y + on.h < panel.getPaddingTop());
            panel.width = 48;
            Canvas narrow = new Canvas();
            panel.dispatchDraw(narrow);
            check(narrow.art == 0 && narrow.draws == 1);
            panel.onDetachedFromWindow();
            check(LumaWinterLights.watchers.isEmpty());
            LumaWinterLights.change(false);
            check(panel.invalidated == 1);
            panel.onAttachedToWindow();
            check(LumaWinterLights.watchers.size() == 1);
            panel.onDetachedFromWindow();
        }
    }
}
class Context {}
class LocaleController { static boolean isRTL; }
class LinearLayout {
    static final int VERTICAL=9, LAYOUT_DIRECTION_RTL=1, LAYOUT_DIRECTION_LTR=0;
    int width=200, orientation, direction, invalidated;
    LinearLayout(Context c) {}
    void setOrientation(int v) { orientation=v; }
    void setLayoutDirection(int v) { direction=v; }
    float dpf2(float v) { return v; }
    int getWidth() { return width; }
    int getPaddingLeft() { return 10; }
    int getPaddingRight() { return 10; }
    int getPaddingTop() { return 8; }
    void onAttachedToWindow() {}
    void onDetachedFromWindow() {}
    void invalidate() { invalidated++; }
    void dispatchDraw(Canvas canvas) { canvas.draws++; }
}
""" + panel)

    def test_dock_mini_art_never_covers_labels_or_style_none(self):
        detail = method(MOD / "Components/glass/DockSelectionPainter.java", "void drawWinterDetail(")
        bottom = method(TABS, "private static float winterContentBottom(")
        self.run_java("""
class Check {
    static float dpf2(float v) { return v; }
    static final int VISIBLE=0;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static class CustomUiConfig { static final int TAB_IND_NONE=9, TAB_IND_GLOW_DOT=2; }
    static class View {
        int visibility = VISIBLE; float alpha = 1;
        int getVisibility() { return visibility; }
        float getAlpha() { return alpha; }
        float getY() { return 20; }
        float getHeight() { return 15; }
        float getPivotY() { return 7; }
        float getScaleY() { return 1.5f; }
    }
""" + detail + bottom + """
    public static void main(String[] args) {
        Check c = new Check();
        Canvas normal = new Canvas();
        c.drawWinterDetail(normal, 0, 60, 56, 44);
        check(normal.art == 1 && normal.x == 21 && normal.y == 47 && normal.h == 4);
        check(normal.saves == normal.restores && normal.y > 44);
        Canvas dot = new Canvas();
        c.drawWinterDetail(dot, 2, 60, 56, 44);
        check(dot.art == 1 && dot.y + dot.h == 49);
        Canvas crowded = new Canvas();
        c.drawWinterDetail(crowded, 0, 60, 56, 50);
        c.drawWinterDetail(crowded, 0, 35, 56, 20);
        c.drawWinterDetail(crowded, 9, 60, 56, 20);
        c.drawWinterDetail(crowded, 0, 60, 35, 20);
        check(crowded.art == 0 && crowded.saves == 0);
        View label = new View();
        check(winterContentBottom(label) == 39);
        label.alpha = 0;
        check(winterContentBottom(label) == 0);
    }
}
""")

    def test_dock_detail_only_runs_for_selected_custom_primary_tabs(self):
        draw = method(TABS, "protected void dispatchDraw(")
        self.assertIn("drawSelection && primaryNavigationTab && CustomUiConfig.isCustomMode()", draw)
        self.assertIn("if (isTabSelected() && LumaWinterLights.isEnabled())", draw)
        self.assertLess(draw.index("dockSelection.drawWinterDetail("), draw.index("} else if (drawSelection)"))
        self.assertLess(draw.index("dockSelection.drawWinterDetail("), draw.index("super.dispatchDraw(canvas)"))
        self.assertNotIn("LumaWinterLights", method(TABS, "public void onInitializeAccessibilityNodeInfo("))
        self.assertIn("primaryNavigationTab && isAttachedToWindow() && removeWinterDockObserver == null",
                      method(TABS, "private void attachWinterDock("))
        self.assertIn("removeWinterDockObserver.run()", method(TABS, "protected void onDetachedFromWindow("))


if __name__ == "__main__":
    unittest.main()
