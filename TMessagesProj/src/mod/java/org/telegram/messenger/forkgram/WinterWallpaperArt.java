package org.telegram.messenger.forkgram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Original local winter illustrations. The background queue renders one still at the requested size. */
final class WinterWallpaperArt {
    private static final float MAX_EDGE = 1600f;
    private static final float LOGICAL_WIDTH = 360f;
    private static final float LOGICAL_HEIGHT = 640f;

    private WinterWallpaperArt() { }

    static Bitmap createBitmap(boolean aurora, int requestedWidth, int requestedHeight) {
        float scale = Math.min(1f, MAX_EDGE / Math.max(1, Math.max(requestedWidth, requestedHeight)));
        int width = Math.max(1, Math.round(requestedWidth * scale));
        int height = Math.max(1, Math.round(requestedHeight * scale));
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(width / LOGICAL_WIDTH, height / LOGICAL_HEIGHT);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (aurora) drawAurora(canvas, paint);
        else drawCabin(canvas, paint, (height / LOGICAL_HEIGHT) / (width / LOGICAL_WIDTH));
        return bitmap;
    }

    private static void drawAurora(Canvas canvas, Paint paint) {
        sky(canvas, paint, 0xff081321, 0xff193654, 0xff0a2634);
        glow(canvas, paint, 226, 214, 230, 0x7740a69e);
        specks(canvas, paint, 155, 312, 0xffd5efff, 27);
        ribbon(canvas, paint, 150, 40, 0xc049e6c1, 0x883889bf);
        ribbon(canvas, paint, 212, 56, 0x906ceac3, 0x8c4f96d4);
        ribbon(canvas, paint, 128, 24, 0x6046bcaa, 0x305e88de);

        polygon(canvas, paint, 0xff4c6982, -8, 456, 56, 348, 87, 390, 142, 288, 172, 350,
                202, 389, 232, 339, 297, 415, 342, 360, 368, 395, 368, 535, -8, 535);
        polygon(canvas, paint, 0xff8ca6b7, 111, 344, 142, 288, 172, 350, 158, 341, 144, 348, 139, 324, 127, 348);
        polygon(canvas, paint, 0xff718c9e, 211, 374, 232, 339, 257, 369, 244, 363, 237, 368, 227, 357);
        polygon(canvas, paint, 0xff304c64, -8, 438, 31, 400, 79, 442, 122, 415, 180, 472,
                242, 439, 287, 453, 328, 426, 370, 466, 370, 546, -8, 546);
        terrain(canvas, paint, 484, 461, 549, 514, 0xff688b9c, 0xff2a4b64);
        terrain(canvas, paint, 542, 601, 495, 565, 0xffc7dce5, 0xff5d7e96);
        terrain(canvas, paint, 600, 554, 615, 595, 0xffa4c4d2, 0xff25475f);

        pine(canvas, paint, 28, 590, 102, 0xff173c4a, 0xff8eb1be);
        pine(canvas, paint, 51, 570, 63, 0xff204957, 0xff8eb1be);
        pine(canvas, paint, 337, 570, 89, 0xff163949, 0xff8eb1be);
        pine(canvas, paint, 308, 560, 49, 0xff2a5160, 0xff9fbbc5);
    }

    private static void drawCabin(Canvas canvas, Paint paint, float aspectScale) {
        sky(canvas, paint, 0xff281b35, 0xff725167, 0xffac7664);
        glow(canvas, paint, 115, 214, 199, 0xaafcb382);
        paint.setColor(0xfff9cd91);
        // The illustration fills both thumbnail and portrait frames; the moon remains round.
        float moonX = 28f * Math.min(1f, aspectScale);
        float moonY = 28f * Math.min(1f, 1f / aspectScale);
        canvas.drawOval(112f - moonX, 195f - moonY, 112f + moonX, 195f + moonY, paint);
        specks(canvas, paint, 124, 319, 0xffffead3, 43);
        polygon(canvas, paint, 0xff68596d, -5, 402, 63, 321, 121, 378, 168, 327, 209, 367,
                263, 286, 302, 354, 334, 341, 365, 399, 365, 540, -5, 540);
        polygon(canvas, paint, 0xffaa8c93, 231, 336, 263, 286, 287, 327, 273, 320, 262, 327, 254, 314);
        terrain(canvas, paint, 455, 383, 427, 450, 0xffb7a3a9, 0xff775c76);
        terrain(canvas, paint, 457, 516, 435, 489, 0xffe6ccd0, 0xffa587a0);
        terrain(canvas, paint, 541, 502, 575, 495, 0xffead5d5, 0xffb096ab);
        pine(canvas, paint, 321, 520, 99, 0xff493c50, 0xffcdb2bb);
        pine(canvas, paint, 30, 502, 72, 0xff544552, 0xffd6b7bd);
        pine(canvas, paint, 50, 512, 46, 0xff5d4c59, 0xffdabcc1);
        drawHouse(canvas, paint);
        terrain(canvas, paint, 577, 551, 639, 576, 0xffe5ccd1, 0xff8b758f);
        pine(canvas, paint, 12, 610, 112, 0xff514456, 0xffd4bdc8);
        pine(canvas, paint, 345, 612, 123, 0xff4a3f51, 0xffd4bdc8);
    }

    private static void sky(Canvas canvas, Paint paint, int top, int center, int bottom) {
        paint.setShader(new LinearGradient(0, 0, 0, LOGICAL_HEIGHT, new int[]{top, center, bottom},
                new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, LOGICAL_WIDTH, LOGICAL_HEIGHT, paint);
        paint.setShader(null);
    }

    private static void glow(Canvas canvas, Paint paint, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color, color & 0x00ffffff, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, LOGICAL_WIDTH, LOGICAL_HEIGHT, paint);
        paint.setShader(null);
    }

    private static void ribbon(Canvas canvas, Paint paint, float center, float depth, int lit, int shadow) {
        Path path = new Path();
        path.moveTo(-15, center + 48);
        path.cubicTo(72, center - 56, 112, center + 76, 195, center + 6);
        path.cubicTo(266, center - 53, 302, center - 64, 377, center - 34);
        path.lineTo(377, center - 12);
        path.cubicTo(306, center - 44, 260, center - 20, 193, center + depth);
        path.cubicTo(108, center + depth + 42, 70, center - 12, -15, center + depth + 62);
        path.close();
        paint.setShader(new LinearGradient(10, center + depth, 300, center - 30,
                new int[]{shadow & 0x00ffffff, lit, shadow, lit & 0x00ffffff},
                new float[]{0f, .29f, .64f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private static void terrain(Canvas canvas, Paint paint, float left, float leftCurve, float rightCurve,
                                float right, int start, int end) {
        Path path = new Path();
        path.moveTo(0, left);
        path.cubicTo(110, leftCurve, 263, rightCurve, 360, right);
        path.lineTo(360, LOGICAL_HEIGHT);
        path.lineTo(0, LOGICAL_HEIGHT);
        path.close();
        paint.setShader(new LinearGradient(0, Math.min(left, right) - 25, 0, LOGICAL_HEIGHT,
                start, end, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private static void pine(Canvas canvas, Paint paint, float x, float y, float h, int color, int snow) {
        paint.setColor(color);
        canvas.drawRect(x - h * .027f, y - h * .38f, x + h * .027f, y, paint);
        for (int i = 0; i < 3; i++) {
            float top = y - h * (1f - .19f * i), bottom = top + h * (.40f + i * .02f),
                    half = h * (.115f + .047f * i);
            polygon(canvas, paint, color, x, top, x - half, bottom, x + half, bottom - h * .015f);
            polygon(canvas, paint, snow, x, top + h * .028f, x - half * .68f, bottom - h * .09f,
                    x - half * .22f, bottom - h * .14f, x + half * .24f, bottom - h * .07f);
        }
    }

    private static void drawHouse(Canvas canvas, Paint paint) {
        glow(canvas, paint, 200, 516, 53, 0x7affbd75);
        polygon(canvas, paint, 0xff614452, 161, 500, 198, 467, 238, 500, 238, 547, 161, 547);
        polygon(canvas, paint, 0xff412e42, 198, 467, 238, 500, 263, 500, 226, 465);
        polygon(canvas, paint, 0xff775064, 238, 500, 263, 500, 263, 540, 238, 547);
        polygon(canvas, paint, 0xffe7cbd0, 151, 506, 192, 461, 228, 461, 269, 500, 257, 501,
                226, 475, 197, 474, 164, 505);
        paint.setColor(0xff483142);
        canvas.drawRect(195, 517, 209, 547, paint);
        paint.setColor(0xffffd990);
        canvas.drawRoundRect(169, 511, 187, 527, 1.5f, 1.5f, paint);
        canvas.drawRoundRect(216, 511, 230, 527, 1.5f, 1.5f, paint);
        paint.setColor(0xff99654d);
        canvas.drawRect(177, 512, 179, 526, paint);
        canvas.drawRect(222, 512, 224, 526, paint);
    }

    private static void specks(Canvas canvas, Paint paint, int count, float height, int color, int seed) {
        for (int i = 0; i < count; i++) {
            int value = ((i + seed) * 7919) ^ (i * 1779033703);
            float x = ((value & 0xffff) % 1201) * LOGICAL_WIDTH / 1201,
                    y = (((value >>> 16) & 0xffff) % 1009) * height / 1009;
            int alpha = 45 + ((value >>> 20) & 127);
            paint.setColor((color & 0x00ffffff) | (alpha << 24));
            canvas.drawCircle(x, y, i % 23 == 0 ? 1.45f : i % 5 == 0 ? 0.94f : 0.48f, paint);
        }
    }

    private static void polygon(Canvas canvas, Paint paint, int color, float... xy) {
        Path path = new Path();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }
}
