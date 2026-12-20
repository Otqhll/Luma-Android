"""Exercise the actual preview snow clock with a synthetic frame scheduler."""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram/ui"
SNOW = ROOT / "WinterPreviewSnow.java"
EDITOR = ROOT / "MainScreenStyleActivity.java"


class WinterPreviewSnowTest(unittest.TestCase):
    def test_feature_is_a_guarded_editor_only_preview(self):
        src = EDITOR.read_text()
        self.assertIn("addWinterPreviewControls(context, panel);", src)
        self.assertIn("winterGallery.select(draft.source);", src)
        self.assertIn("if (!applying && isWallpaperEditorActive() && MainScreenBackground.isWinterPreset(draft.source)", src)
        self.assertIn("previewCard.snowPreview.startPreview();", src)
        self.assertIn("if (MainScreenBackground.isWinterPreset(draft.source)) snowPreview.draw(canvas, w, h);", src)
        self.assertIn("if (!active && snowPreview != null) snowPreview.stopPreview();", src)
        self.assertIn("snowPreview.stopPreview();\n            finishSwipe(false);", src)
        self.assertNotIn("SharedPreferences", SNOW.read_text())

    def test_animation_static_fallback_expiry_restart_and_detach(self):
        imports = SNOW.read_text().split("import org.telegram.ui.Components.LiveWallpaperRenderer;\n", 1)[1]
        fixture = """
class Check {
    static void expect(boolean v, String why) { if (!v) throw new AssertionError(why); }
    public static void main(String[] args) {
        View view = new View(); Canvas canvas = new Canvas();
        var snow = new WinterPreviewSnow(view);
        snow.draw(canvas, 320, 600);
        expect(canvas.circles == 0, "inactive view drew snow");
        snow.startPreview();
        expect(view.queued == null, "detached view queued a frame");
        view.attached = true;
        snow.startPreview();
        expect(view.delay == 42 && view.queued != null, "animated preview does not bound the frame rate");
        snow.draw(canvas, 320, 600);
        expect(canvas.circles == 70, "unexpected visual density");
        float firstY = canvas.y;
        SystemClock.now = 420;
        view.runNext();
        canvas.circles = 0;
        snow.draw(canvas, 320, 600);
        expect(canvas.circles == 70 && firstY != canvas.y, "animated preview did not move");
        LiveWallpaperRenderer.motion = false;
        view.runNext();
        expect(view.delay == 1980, "reduced motion still requests frames");
        canvas.circles = 0;
        snow.draw(canvas, 320, 600);
        expect(canvas.y == firstY, "fallback was not static");
        SystemClock.now = 2400;
        view.runNext();
        expect(view.queued == null, "expired preview left a callback");
        canvas.circles = 0;
        snow.draw(canvas, 320, 600);
        expect(canvas.circles == 0, "expired preview drew snow");
        snow.startPreview();
        expect(view.delay == 2400 && view.queued != null, "static preview should only clear once");
        snow.stopPreview();
        expect(view.queued == null, "manual stop ignored queued cleanup");
        LiveWallpaperRenderer.motion = true;
        snow.startPreview();
        view.shown = false;
        view.runNext();
        expect(view.queued == null, "invisible preview kept animating");
    }
}
class Canvas {
    int circles; float y;
    void drawCircle(float x, float y, float radius, Paint paint) { circles++; this.y = y; }
}
class Paint {
    static final int ANTI_ALIAS_FLAG = 1;
    Paint(int flags) {}
    void setColor(int color) {}
}
class SystemClock { static long now; static long uptimeMillis() { return now; } }
class AndroidUtilities { static float dpf2(float n) { return n; } }
class LiveWallpaperRenderer {
    static boolean motion = true;
    static boolean areMotionAnimationsEnabled() { return motion; }
}
class View {
    static final int VISIBLE = 0;
    boolean attached, shown = true;
    long delay; Runnable queued;
    boolean isAttachedToWindow() { return attached; }
    boolean isShown() { return shown; }
    int getWindowVisibility() { return VISIBLE; }
    void invalidate() {}
    void postDelayed(Runnable next, long delay) {
        Check.expect(queued == null, "queued duplicate tick");
        queued = next;
        this.delay = delay;
    }
    void removeCallbacks(Runnable next) { if (next == queued) queued = null; }
    void runNext() { Runnable next = queued; queued = null; next.run(); }
}
"""
        with tempfile.TemporaryDirectory() as work:
            fn = Path(work) / "Check.java"
            fn.write_text(fixture + imports)
            result = subprocess.run(["java", str(fn)], capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)


if __name__ == "__main__":
    unittest.main()
