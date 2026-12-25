"""Exercise the shared card paints with a recording canvas, without an Android device."""
from pathlib import Path
import subprocess
import tempfile
import unittest


DRAW = (Path(__file__).resolve().parents[2] /
        "TMessagesProj/src/mod/java/org/telegram/ui/Components/CustomUiDrawHelper.java").read_text()


def method(signature):
    start = DRAW.rindex("    " + signature)
    return DRAW[start:DRAW.index("\n    }", start) + len("\n    }")]


class SurfacePaintTest(unittest.TestCase):
    def test_opacity_is_local_to_each_surface(self):
        methods = "".join(method(signature) for signature in (
            "private static int surfaceAlpha(", "private static void solid(",
            "private static void gradient(", "public static void drawAvatarRing(",
            "public static void drawChatRowSurface(",
            "public static void drawGlassCardSurface("))
        code = """
class Check {
    @interface NonNull {}
    static class Matrix {
        void setScale(float x, float y) {}
        void postTranslate(float x, float y) {}
    }
    static class LinearGradient { void setLocalMatrix(Matrix m) {} }
    static class Paint {
        int alpha;
        float width;
        LinearGradient shader;
        void setColor(int c) { alpha = c >>> 24; }
        void setAlpha(int a) { alpha = a; }
        void setStrokeWidth(float w) { width = w; }
        void setShader(LinearGradient s) { shader = s; }
    }
    static class RectF {
        float left = 10, top = 2, right = 310, bottom = 60;
        float width() { return right - left; }
        float height() { return bottom - top; }
        boolean isEmpty() { return width() <= 0 || height() <= 0; }
    }
    static class Canvas {
        int shadows, fills, alpha, outlines;
        float outlineLeft;
        void drawRoundRect(float l,float t,float r,float b,float x,float y,Paint p) {
            if (p == shadowPaint) shadows++;
            if (p == strokePaint) {
                assert p.shader == null;
                outlines++;
                outlineLeft = l + p.width / 2;
            }
        }
        void drawRoundRect(RectF r,float x,float y,Paint p) {
            assert p.shader == null;
            fills++;
            alpha = p.alpha;
        }
    }
    static class Color { static final int WHITE = 0xffffffff, BLACK = 0xff000000; }
    static class ColorUtils {
        static int setAlphaComponent(int c,int a) { return (c & 0xffffff) | (a << 24); }
        static int blendARGB(int a,int b,float t) { return a; }
    }
    static class CustomUiConfig {
        static final int ROW_STYLE_OUTLINED_CARDS = 2, ROW_STYLE_SOFT_CARDS = 3;
        static boolean isChatRowShadow() { return true; }
        static int width;
        static boolean isRingUnreadOnly() { return true; }
        static int getRingWidthDp() { return width; }
        static boolean isCustomMode() { return true; }
        static boolean isTonalCards() { return false; }
        static int getEffectiveAccent(int a) { return a; }
    }
    static class AuraPalette {
        static int surface(int a,int b,boolean dark,boolean pinned) { throw new AssertionError(); }
    }
    static final Paint fillPaint = new Paint(), strokePaint = new Paint(), shadowPaint = new Paint();
    static final Matrix shaderMatrix = new Matrix();
    static float dpf2(float v) { return v; }
    static void drawGlassFinish(Canvas c,RectF r,float radius,int accent,boolean dark,float alpha) {}
    static void drawEdge(Canvas c,RectF r,float radius,float width) {}
""" + methods + """
    public static void main(String[] args) {
        RectF rect = new RectF();
        LinearGradient shader = new LinearGradient();
        for (int width = 1; width <= 3; width++) {
            CustomUiConfig.width = width;
            for (float scale : new float[]{1f, .56f}) {
                Canvas avatar = new Canvas();
                gradient(strokePaint, shader, rect, 90);
                drawAvatarRing(avatar, rect, 12, false, 0, true, scale);
                assert avatar.outlines == 0;
                drawAvatarRing(avatar, rect, 12, true, 0, true, scale);
                assert avatar.outlines == 1;
                assert strokePaint.width == width * scale;
                assert Math.abs(rect.left - avatar.outlineLeft - .9f * scale) < .001f;
            }
        }
        for (int style = 1; style <= 3; style++) {
            for (int pct : new int[]{20, 55, 100}) {
                Canvas row = new Canvas(), panel = new Canvas();
                drawChatRowSurface(row, rect, 12, 0x11000000, pct, false, 0, true, style);
                assert row.shadows == 1 && row.fills == 1;
                assert row.alpha == Math.round(pct * 255f / 100);
                gradient(fillPaint, shader, rect, 255);
                assert fillPaint.shader == shader && fillPaint.alpha == 255;
                drawGlassCardSurface(panel, rect, 12, Color.WHITE, pct, false, false, 0, false, style);
                assert panel.shadows == 0 && panel.fills == 1 && panel.alpha == row.alpha;
            }
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            runner = Path(work) / "Check.java"
            runner.write_text(code)
            result = subprocess.run(["java", "-ea", str(runner)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
