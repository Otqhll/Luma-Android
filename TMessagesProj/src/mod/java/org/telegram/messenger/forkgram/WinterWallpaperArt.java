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

        // Twinkling multi-scale starfield with delicate concave diamond glints
        specks(canvas, paint, 190, 330, 0xffdff4ff, 29);
        brightStar(canvas, paint, 52, 74, 3.6f, 0xffeefaff);
        brightStar(canvas, paint, 286, 62, 4.2f, 0xffeefaff);
        brightStar(canvas, paint, 182, 46, 3.0f, 0xffc8f0ff);
        brightStar(canvas, paint, 326, 128, 3.2f, 0xffe8f8ff);

        // Multi-layered shimmering aurora borealis curtains + soft feathered light shafts
        curtain(canvas, paint, 112, 108, 0x002de6b4, 0x5c3ff0c4, 0x2e6996ff);
        curtain(canvas, paint, 148, 126, 0x0046e8b8, 0x864bf5c8, 0x3e4ab8e6);
        curtain(canvas, paint, 204, 102, 0x0052c4e8, 0x5c59e8d2, 0x288b78f0);
        auroraRays(canvas, paint);
        ribbon(canvas, paint, 146, 44, 0xa864ffd6, 0x5838a2d8);
        ribbon(canvas, paint, 204, 52, 0x747df5d4, 0x4c5b86ea);

        // Atmospheric valley mist before mountain range
        glow(canvas, paint, 180, 395, 250, 0x426cc2d4);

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

        // Snow-laden evergreen silhouettes (fuller boughs for tall portrait screens)
        pine(canvas, paint, 26, 592, 108, 0xff0f2b38, 0xff8ab6c6, 1.18f);
        pine(canvas, paint, 58, 574, 68, 0xff143645, 0xff8ab6c6, 1.18f);
        pine(canvas, paint, 82, 586, 46, 0xff1a404f, 0xff9ec5d2, 1.18f);
        pine(canvas, paint, 336, 576, 98, 0xff0d2836, 0xff86b2c2, 1.18f);
        pine(canvas, paint, 302, 566, 56, 0xff183c4b, 0xff96bcc9, 1.18f);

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
        canvas.drawOval(114f - moonX * 0.88f, 198f - moonY * 0.88f, 114f + moonX * 0.88f, 198f + moonY * 0.88f, paint);
        // Subtle atmospheric moon shading for depth
        paint.setColor(0x1fd8a882);
        canvas.drawOval(114f - moonX * 0.35f, 198f - moonY * 0.25f, 114f + moonX * 0.85f, 198f + moonY * 0.85f, paint);
        paint.setColor(0x18e0b892);
        canvas.drawOval(114f - moonX * 0.56f, 198f - moonY * 0.42f, 114f - moonX * 0.12f, 198f - moonY * 0.04f, paint);

        // Twinkling starfield with delicate diamond glints
        specks(canvas, paint, 160, 325, 0xffffeed6, 47);
        brightStar(canvas, paint, 268, 72, 3.8f, 0xfffff4e0);
        brightStar(canvas, paint, 54, 96, 3.1f, 0xffffead0);
        brightStar(canvas, paint, 314, 146, 2.8f, 0xffffead0);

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

        float pineWidth = Math.max(0.95f, Math.min(1.28f, aspectScale));
        // Subtle distant ridge pines for atmospheric depth
        pine(canvas, paint, 112, 464, 34, 0xff624b64, 0xffc6aeb6, pineWidth);
        pine(canvas, paint, 128, 468, 26, 0xff6e5470, 0xffd0b8be, pineWidth);
        pine(canvas, paint, 252, 466, 30, 0xff5a455d, 0xffc2a9b2, pineWidth);

        pine(canvas, paint, 320, 520, 102, 0xff3d3147, 0xffd2b6be, pineWidth);
        pine(canvas, paint, 288, 516, 62, 0xff4c3d52, 0xffd9bec4, pineWidth);
        pine(canvas, paint, 30, 502, 76, 0xff48394a, 0xffd8babf, pineWidth);
        pine(canvas, paint, 54, 514, 48, 0xff544354, 0xffdec2c6, pineWidth);

        drawHouse(canvas, paint);

        terrain(canvas, paint, 576, 550, 636, 574, 0xffead2d6, 0xff77607b);
        pine(canvas, paint, 14, 612, 114, 0xff3c3044, 0xffd2bac6, pineWidth);
        pine(canvas, paint, 346, 614, 126, 0xff382d41, 0xffd2bac6, pineWidth);

        // Soft drifting snowflakes across the twilight scene
        specks(canvas, paint, 55, LOGICAL_HEIGHT, 0xddfff4e8, 113);
    }

    private static void auroraRays(Canvas canvas, Paint paint) {
        // Soft tapered light shafts with feathered horizontal & vertical falloff (no hard rect edges)
        for (int i = 0; i < 16; i++) {
            float cx = 14f + i * 22f + ((i * 7) % 11);
            float hw = 8f + (i % 4) * 5.5f;
            float cy = 145f + (float) Math.sin(i * 0.72) * 24f;
            float hh = 68f + (float) Math.cos(i * 0.55) * 26f;
            int col = i % 3 == 0 ? 0x1e6affd6 : i % 3 == 1 ? 0x1858d8ff : 0x15827eff;
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(hw, hh);
            paint.setShader(new RadialGradient(0f, 0f, 1f, col, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, 1f, paint);
            canvas.restore();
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

        // Luminous inner filament following the top crest of the aurora
        Path core = new Path();
        core.moveTo(-15, center + 50);
        core.cubicTo(72, center - 54, 112, center + 78, 195, center + 8);
        core.cubicTo(266, center - 51, 302, center - 62, 377, center - 32);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.6f);
        paint.setColor((lit & 0x00ffffff) | 0x48000000);
        paint.setShader(null);
        canvas.drawPath(core, paint);
        paint.setStyle(Paint.Style.FILL);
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

    private static void pine(Canvas canvas, Paint paint, float x, float y, float h, int color, int snow, float widthScale) {
        paint.setColor(color);
        canvas.drawRect(x - h * .028f * widthScale, y - h * .38f, x + h * .028f * widthScale, y, paint);
        for (int i = 0; i < 4; i++) {
            float top = y - h * (1f - .16f * i), bottom = top + h * (.35f + i * .018f),
                    half = h * (.115f + .046f * i) * widthScale;
            polygon(canvas, paint, color, x, top, x - half, bottom, x + half, bottom - h * .014f);
            polygon(canvas, paint, snow, x, top + h * .024f, x - half * .70f, bottom - h * .09f,
                    x - half * .22f, bottom - h * .14f, x + half * .28f, bottom - h * .07f);
        }
    }

    private static void drawHouse(Canvas canvas, Paint paint) {
        // Warm golden window glow spilling out onto snow + gentle curved doorstep light path
        glow(canvas, paint, 200, 524, 88, 0x7cffc070);
        glow(canvas, paint, 198, 560, 62, 0x52ffb86c);
        Path lightPath = new Path();
        lightPath.moveTo(192, 546);
        lightPath.lineTo(212, 546);
        lightPath.cubicTo(208, 570, 192, 588, 178, 608);
        lightPath.lineTo(148, 608);
        lightPath.cubicTo(164, 586, 184, 566, 192, 546);
        lightPath.close();
        paint.setShader(new LinearGradient(196, 546, 168, 608,
                new int[]{0x52ffd894, 0x20ffbe76, 0x00ffbe76},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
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

        // Cabin walls (clean gable front + balanced side plane)
        polygon(canvas, paint, 0xff5a3e4f, 160, 500, 198, 467, 236, 500, 236, 547, 160, 547);
        polygon(canvas, paint, 0xff463144, 236, 500, 260, 500, 260, 543, 236, 547);

        // Snow-blanketed roof with eaves shadow
        polygon(canvas, paint, 0xff3b283c, 198, 467, 236, 500, 264, 500, 226, 465);
        polygon(canvas, paint, 0xfff0d7db, 150, 506, 192, 460, 229, 460, 270, 500, 257, 501,
                226, 474, 197, 473, 164, 505);

        // Door
        paint.setColor(0xff442c3e);
        canvas.drawRoundRect(194, 517, 208, 547, 2f, 2f, paint);

        // Glowing warm windows + soft window halos + snow sills
        glow(canvas, paint, 178, 519, 22, 0x58ffd280);
        glow(canvas, paint, 222, 519, 20, 0x50ffd280);
        paint.setColor(0xffffe29e);
        canvas.drawRoundRect(169, 511, 187, 527, 2f, 2f, paint);
        canvas.drawRoundRect(215, 511, 229, 527, 2f, 2f, paint);
        paint.setColor(0xff99624a);
        canvas.drawRect(177, 512, 179, 526, paint);
        canvas.drawRect(221, 512, 223, 526, paint);
        paint.setColor(0xffe8cfd4);
        canvas.drawRoundRect(167, 526, 189, 529.5f, 1.5f, 1.5f, paint);
        canvas.drawRoundRect(213, 526, 231, 529.5f, 1.5f, 1.5f, paint);
        paint.setColor(0xfffff2d4);
        canvas.drawCircle(173, 515, 1.4f, paint);
        canvas.drawCircle(219, 515, 1.2f, paint);
    }

    private static void brightStar(Canvas canvas, Paint paint, float x, float y, float r, int color) {
        // Soft radial halo instead of a hard circle
        paint.setShader(new RadialGradient(x, y, r * 3.8f,
                (color & 0x00ffffff) | 0x48000000, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r * 3.8f, paint);
        paint.setShader(null);

        // Concave 4-point diamond sparkle star
        float w = r * 0.28f;
        Path sparkle = new Path();
        sparkle.moveTo(x, y - r * 1.45f);
        sparkle.quadTo(x + w * 0.45f, y - w * 0.45f, x + r * 1.45f, y);
        sparkle.quadTo(x + w * 0.45f, y + w * 0.45f, x, y + r * 1.45f);
        sparkle.quadTo(x - w * 0.45f, y + w * 0.45f, x - r * 1.45f, y);
        sparkle.quadTo(x - w * 0.45f, y - w * 0.45f, x, y - r * 1.45f);
        sparkle.close();
        paint.setColor(color);
        canvas.drawPath(sparkle, paint);
        paint.setColor(0xffffffff);
        canvas.drawCircle(x, y, Math.max(0.6f, r * 0.24f), paint);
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
