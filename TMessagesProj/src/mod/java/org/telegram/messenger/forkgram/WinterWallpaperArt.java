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
        // Deep arctic midnight gradient with subtle teal horizon glow
        paint.setShader(new LinearGradient(0, 0, 0, LOGICAL_HEIGHT,
                new int[]{0xff040a16, 0xff0a1f38, 0xff11384f, 0xff081e2c},
                new float[]{0f, 0.34f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, LOGICAL_WIDTH, LOGICAL_HEIGHT, paint);
        paint.setShader(null);

        // Ambient aurora sky glow
        glow(canvas, paint, 200, 185, 250, 0x6634d6b5);
        glow(canvas, paint, 95, 140, 190, 0x385e7ce2);
        glow(canvas, paint, 290, 220, 160, 0x4445b8e8);

        // Crisp multi-scale starfield with soft glow on bright stars
        specks(canvas, paint, 175, 330, 0xffdff4ff, 29);
        brightStar(canvas, paint, 52, 74, 2.2f, 0xffeefaff);
        brightStar(canvas, paint, 286, 62, 2.5f, 0xffeefaff);
        brightStar(canvas, paint, 182, 46, 1.8f, 0xffc8f0ff);
        brightStar(canvas, paint, 326, 128, 2.0f, 0xffe8f8ff);

        // Multi-layered shimmering aurora borealis curtains + delicate vertical rays
        curtain(canvas, paint, 118, 92, 0x002de6b4, 0x703ff0c4, 0x386996ff);
        curtain(canvas, paint, 152, 110, 0x0046e8b8, 0xa84bf5c8, 0x4c4ab8e6);
        curtain(canvas, paint, 208, 86, 0x0052c4e8, 0x7259e8d2, 0x308b78f0);
        auroraRays(canvas, paint);
        ribbon(canvas, paint, 146, 36, 0xc864ffd6, 0x7838a2d8);
        ribbon(canvas, paint, 204, 48, 0x8a7df5d4, 0x685b86ea);

        // Atmospheric valley mist before mountain range
        glow(canvas, paint, 180, 395, 240, 0x3a6cc2d4);

        // Distant faceted alpine ridge
        polygon(canvas, paint, 0xff2b4760, -8, 460, 48, 352, 86, 392, 144, 284, 178, 348,
                208, 386, 238, 330, 294, 408, 340, 356, 370, 394, 370, 540, -8, 540);
        // Moonlit snow faces on peaks
        polygon(canvas, paint, 0xff8bb4cb, 118, 332, 144, 284, 178, 348, 160, 338, 146, 346, 138, 322, 128, 346);
        polygon(canvas, paint, 0xff75a0ba, 214, 374, 238, 330, 263, 366, 248, 360, 240, 365, 229, 352);
        polygon(canvas, paint, 0xff628ca8, 22, 402, 48, 352, 69, 374, 56, 372, 45, 380);

        // Midground ridge + mist haze
        polygon(canvas, paint, 0xff1e3850, -8, 438, 32, 396, 82, 440, 128, 412, 184, 468,
                244, 434, 288, 452, 328, 424, 370, 464, 370, 555, -8, 555);
        paint.setShader(new LinearGradient(0, 410, 0, 515,
                new int[]{0x004ea4b8, 0x365eb4c8, 0x00102838},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 410, LOGICAL_WIDTH, 515, paint);
        paint.setShader(null);

        // Layered snowdrifts with cool twilight shading
        terrain(canvas, paint, 486, 462, 544, 512, 0xff5a8298, 0xff1f3c52);
        terrain(canvas, paint, 540, 596, 498, 560, 0xffa6cad8, 0xff41637a);
        terrain(canvas, paint, 596, 556, 614, 590, 0xff8bb2c4, 0xff162f44);

        // Snow-laden evergreen silhouettes
        pine(canvas, paint, 26, 592, 108, 0xff0f2b38, 0xff8ab6c6);
        pine(canvas, paint, 56, 574, 68, 0xff143645, 0xff8ab6c6);
        pine(canvas, paint, 80, 586, 46, 0xff1a404f, 0xff9ec5d2);
        pine(canvas, paint, 336, 576, 98, 0xff0d2836, 0xff86b2c2);
        pine(canvas, paint, 304, 566, 56, 0xff183c4b, 0xff96bcc9);

        // Subtle falling snow motes
        specks(canvas, paint, 48, LOGICAL_HEIGHT, 0xc8eefaff, 97);
    }

    private static void drawCabin(Canvas canvas, Paint paint, float aspectScale) {
        // Rich twilight indigo-plum-peach gradient
        paint.setShader(new LinearGradient(0, 0, 0, LOGICAL_HEIGHT,
                new int[]{0xff18142b, 0xff3b2a4d, 0xff7c5166, 0xffb87c68},
                new float[]{0f, 0.32f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, LOGICAL_WIDTH, LOGICAL_HEIGHT, paint);
        paint.setShader(null);

        // Atmospheric moon halo (multi-ring warm glow)
        glow(canvas, paint, 114, 198, 225, 0x88fcb584);
        glow(canvas, paint, 114, 198, 105, 0x80ffe2b4);
        glow(canvas, paint, 114, 198, 52, 0x60fff5de);

        // Keep moon circular regardless of thumbnail vs portrait aspect ratio
        float moonX = 27f * Math.min(1f, aspectScale);
        float moonY = 27f * Math.min(1f, 1f / aspectScale);
        paint.setColor(0xffffe2b0);
        canvas.drawOval(114f - moonX, 198f - moonY, 114f + moonX, 198f + moonY, paint);
        paint.setColor(0xfffdf0d5);
        canvas.drawOval(114f - moonX * 0.86f, 198f - moonY * 0.86f, 114f + moonX * 0.86f, 198f + moonY * 0.86f, paint);

        // Twinkling starfield
        specks(canvas, paint, 145, 325, 0xffffeed6, 47);
        brightStar(canvas, paint, 268, 72, 2.3f, 0xfffff4e0);
        brightStar(canvas, paint, 54, 96, 1.9f, 0xffffead0);
        brightStar(canvas, paint, 314, 146, 1.7f, 0xffffead0);

        // Distant mountain range with warm twilight rim
        polygon(canvas, paint, 0xff5a4860, -5, 405, 62, 322, 120, 376, 168, 326, 208, 366,
                264, 282, 304, 352, 336, 338, 366, 398, 366, 545, -5, 545);
        polygon(canvas, paint, 0xffc69a94, 232, 334, 264, 282, 288, 326, 274, 318, 262, 326, 254, 312);
        polygon(canvas, paint, 0xffb48e94, 42, 346, 62, 322, 82, 344, 68, 342, 58, 349);

        // Valley haze between peaks and snow slopes
        paint.setShader(new LinearGradient(0, 355, 0, 465,
                new int[]{0x00dca690, 0x42dba492, 0x00523d58},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 355, LOGICAL_WIDTH, 465, paint);
        paint.setShader(null);

        terrain(canvas, paint, 456, 384, 428, 450, 0xffbda8b0, 0xff6d526e);
        terrain(canvas, paint, 458, 514, 438, 488, 0xffead1d4, 0xff9a7b96);
        terrain(canvas, paint, 540, 502, 574, 494, 0xfff0dada, 0xffa68ba2);

        pine(canvas, paint, 320, 520, 102, 0xff3d3147, 0xffd2b6be);
        pine(canvas, paint, 288, 516, 62, 0xff4c3d52, 0xffd9bec4);
        pine(canvas, paint, 30, 502, 76, 0xff48394a, 0xffd8babf);
        pine(canvas, paint, 54, 514, 48, 0xff544354, 0xffdec2c6);

        drawHouse(canvas, paint);

        terrain(canvas, paint, 576, 550, 636, 574, 0xffead2d6, 0xff77607b);
        pine(canvas, paint, 14, 612, 114, 0xff3c3044, 0xffd2bac6);
        pine(canvas, paint, 346, 614, 126, 0xff382d41, 0xffd2bac6);

        // Soft drifting snowflakes across the twilight scene
        specks(canvas, paint, 55, LOGICAL_HEIGHT, 0xddfff4e8, 113);
    }

    private static void auroraRays(Canvas canvas, Paint paint) {
        for (int i = 0; i < 18; i++) {
            float x = 10f + i * 20f + ((i * 7) % 9);
            float w = 4f + (i % 4) * 3.2f;
            float top = 64f + (float) Math.sin(i * 0.65) * 28f;
            float bot = 225f + (float) Math.cos(i * 0.5) * 36f;
            int mid = i % 3 == 0 ? 0x266affd6 : i % 3 == 1 ? 0x1e58d8ff : 0x1a827eff;
            paint.setShader(new LinearGradient(x, top, x, bot,
                    new int[]{0x00000000, mid, mid & 0x18ffffff, 0x00000000},
                    new float[]{0f, 0.35f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(x, top, x + w, bot, paint);
        }
        paint.setShader(null);
    }

    private static void curtain(Canvas canvas, Paint paint, float topY, float depth, int topCol, int midCol, int botCol) {
        Path path = new Path();
        path.moveTo(-20, topY + 26);
        path.cubicTo(65, topY - 48, 130, topY + 58, 205, topY - 8);
        path.cubicTo(275, topY - 62, 325, topY - 48, 380, topY - 22);
        path.lineTo(380, topY + depth);
        path.lineTo(-20, topY + depth + 40);
        path.close();
        paint.setShader(new LinearGradient(0, topY - 50, 0, topY + depth,
                new int[]{topCol, midCol, botCol, 0x00000000},
                new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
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
        canvas.drawRect(x - h * .026f, y - h * .38f, x + h * .026f, y, paint);
        for (int i = 0; i < 4; i++) {
            float top = y - h * (1f - .16f * i), bottom = top + h * (.34f + i * .018f),
                    half = h * (.10f + .042f * i);
            polygon(canvas, paint, color, x, top, x - half, bottom, x + half, bottom - h * .014f);
            polygon(canvas, paint, snow, x, top + h * .025f, x - half * .68f, bottom - h * .09f,
                    x - half * .22f, bottom - h * .14f, x + half * .26f, bottom - h * .07f);
        }
    }

    private static void drawHouse(Canvas canvas, Paint paint) {
        // Warm golden window glow spilling out onto snow + gentle path reflection
        glow(canvas, paint, 200, 524, 82, 0x78ffc070);
        glow(canvas, paint, 198, 560, 58, 0x4effb86c);
        Path lightPath = new Path();
        lightPath.moveTo(169, 546);
        lightPath.lineTo(224, 546);
        lightPath.lineTo(206, 608);
        lightPath.lineTo(134, 608);
        lightPath.close();
        paint.setShader(new LinearGradient(192, 546, 170, 608,
                new int[]{0x4affd28a, 0x1affbe76, 0x00ffbe76},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(lightPath, paint);
        paint.setShader(null);

        // Chimney + gentle drifting smoke puffs
        paint.setColor(0xff4a3346);
        canvas.drawRect(228, 456, 239, 482, paint);
        paint.setColor(0x36fff0e6);
        canvas.drawCircle(235, 446, 5.5f, paint);
        canvas.drawCircle(241, 434, 7.2f, paint);
        paint.setColor(0x22fff0e6);
        canvas.drawCircle(248, 421, 9.0f, paint);

        // Cabin walls
        polygon(canvas, paint, 0xff5a3e4f, 161, 500, 198, 467, 238, 500, 238, 547, 161, 547);
        polygon(canvas, paint, 0xff3b283c, 198, 467, 238, 500, 263, 500, 226, 465);
        polygon(canvas, paint, 0xff6e495e, 238, 500, 263, 500, 263, 540, 238, 547);

        // Snow-blanketed roof
        polygon(canvas, paint, 0xfff0d7db, 150, 506, 192, 460, 229, 460, 270, 500, 257, 501,
                226, 474, 197, 473, 164, 505);

        // Door
        paint.setColor(0xff442c3e);
        canvas.drawRoundRect(195, 517, 209, 547, 2f, 2f, paint);

        // Glowing warm windows
        paint.setColor(0xffffe29e);
        canvas.drawRoundRect(169, 511, 187, 527, 2f, 2f, paint);
        canvas.drawRoundRect(216, 511, 230, 527, 2f, 2f, paint);
        paint.setColor(0xff99624a);
        canvas.drawRect(177, 512, 179, 526, paint);
        canvas.drawRect(222, 512, 224, 526, paint);
        paint.setColor(0xffffefc8);
        canvas.drawCircle(173, 515, 1.5f, paint);
        canvas.drawCircle(219, 515, 1.3f, paint);
    }

    private static void brightStar(Canvas canvas, Paint paint, float x, float y, float r, int color) {
        paint.setColor((color & 0x00ffffff) | 0x44000000);
        canvas.drawCircle(x, y, r * 3.0f, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, r * 0.58f, paint);
        canvas.drawRect(x - r * 1.4f, y - r * 0.2f, x + r * 1.4f, y + r * 0.2f, paint);
        canvas.drawRect(x - r * 0.2f, y - r * 1.4f, x + r * 0.2f, y + r * 1.4f, paint);
    }

    private static void specks(Canvas canvas, Paint paint, int count, float height, int color, int seed) {
        for (int i = 0; i < count; i++) {
            int value = ((i + seed) * 7919) ^ (i * 1779033703);
            float x = ((value & 0xffff) % 1201) * LOGICAL_WIDTH / 1201,
                    y = (((value >>> 16) & 0xffff) % 1009) * height / 1009;
            int alpha = 45 + ((value >>> 20) & 127);
            paint.setColor((color & 0x00ffffff) | (alpha << 24));
            canvas.drawCircle(x, y, i % 23 == 0 ? 1.55f : i % 5 == 0 ? 0.96f : 0.50f, paint);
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
