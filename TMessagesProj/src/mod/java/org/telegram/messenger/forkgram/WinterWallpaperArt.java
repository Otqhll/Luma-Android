package org.telegram.messenger.forkgram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Original local winter illustrations rendered once off the UI thread at the requested size. */
final class WinterWallpaperArt {
    private static final float MAX_EDGE = 1600f;
    private static final float LOGICAL_WIDTH = 360f;
    private static final float LOGICAL_HEIGHT = 640f;
    private static final float TAU = (float) (2.0 * Math.PI);
    private static final int SKY_CHUNK_ROWS = 64;

    private static final float[] AURORA_SKY_STOPS = {0f, 0.22f, 0.44f, 0.62f, 0.80f, 1f};
    private static final int[] AURORA_SKY_COLORS = {
            0xff020611, 0xff061329, 0xff0a2540, 0xff103a50, 0xff0c2a3b, 0xff04111c
    };

    private static final float[] CABIN_SKY_STOPS = {0f, 0.24f, 0.46f, 0.64f, 0.78f, 1f};
    private static final int[] CABIN_SKY_COLORS = {
            0xff0d0b1f, 0xff231a3e, 0xff543254, 0xff945360, 0xffc47864, 0xff5c3f50
    };

    private static final float[] INV_SQ_STOPS = {0f, 0.12f, 0.26f, 0.44f, 0.68f, 1f};
    private static final float[] RAY_STOPS = {0f, 0.08f, 0.24f, 0.48f, 0.74f, 0.90f, 1f};
    private static final int[] HERO_RAY_COLORS = {
            0x0048ffd0, 0xf052ffd0, 0xbc32e8d8, 0x6c3aa4f8, 0x429e52f0, 0x18d84cd4, 0x00b038c8
    };
    private static final int[] HIGH_RAY_COLORS = {
            0x0060d6ff, 0x9c5eeeff, 0x8056b0fa, 0x5c8c64f4, 0x3ac44cdc, 0x16de54b8, 0x00902cb4
    };
    private static final int[] LOW_RAY_COLORS = {
            0x003effc4, 0xd44affc8, 0x9636e4d2, 0x4a38a8f0, 0x288256e8, 0x0ec04cd0, 0x00802ca8
    };

    private static final int[] AURORA_STAR_PALETTE = {0xffd2ebff, 0xfff2faff, 0xffffefd6, 0xffe4d8ff};
    private static final int[] CABIN_STAR_PALETTE = {0xffffeed6, 0xffffe2d4, 0xffe8e8ff, 0xfffff6e8};
    private static final int[] ICE_GLINT_PALETTE = {0xffeefaff, 0xffc6fff2, 0xffcceaff, 0xfff8fdff};

    private WinterWallpaperArt() { }

    static Bitmap createBitmap(boolean aurora, int requestedWidth, int requestedHeight) {
        float scale = Math.min(1f, MAX_EDGE / Math.max(1, Math.max(requestedWidth, requestedHeight)));
        int width = Math.max(1, Math.round(requestedWidth * scale));
        int height = Math.max(1, Math.round(requestedHeight * scale));
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        paintDitheredSky(bitmap, width, height, aurora);
        Canvas canvas = new Canvas(bitmap);
        canvas.save();
        canvas.scale(width / LOGICAL_WIDTH, height / LOGICAL_HEIGHT);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        if (aurora) drawAurora(canvas, paint);
        else drawCabin(canvas, paint, (height / LOGICAL_HEIGHT) / (width / LOGICAL_WIDTH));
        canvas.restore();
        GlassMaterial.drawDitherGrain(canvas, width, height);
        return bitmap;
    }

    /** Multi-stop twilight sky gradient ordered-dithered at device resolution via GlassPattern.bayerDither. */
    private static void paintDitheredSky(Bitmap bitmap, int width, int height, boolean aurora) {
        float[] stops = aurora ? AURORA_SKY_STOPS : CABIN_SKY_STOPS;
        int[] colors = aurora ? AURORA_SKY_COLORS : CABIN_SKY_COLORS;
        int chunkHeight = Math.min(SKY_CHUNK_ROWS, height);
        int[] buffer = new int[width * chunkHeight];
        float invH = height > 1 ? 1f / (height - 1) : 0f;
        int segment = 0;

        for (int startY = 0; startY < height; startY += SKY_CHUNK_ROWS) {
            int rows = Math.min(SKY_CHUNK_ROWS, height - startY);
            for (int rowOffset = 0; rowOffset < rows; rowOffset++) {
                int y = startY + rowOffset;
                float t = y * invH;
                while (segment < stops.length - 2 && t > stops[segment + 1]) segment++;
                float s0 = stops[segment];
                float s1 = stops[segment + 1];
                float f = s1 > s0 ? clamp01((t - s0) / (s1 - s0)) : 0f;
                int c0 = colors[segment];
                int c1 = colors[segment + 1];
                float rBase = ((c0 >>> 16) & 0xff) + (((c1 >>> 16) & 0xff) - ((c0 >>> 16) & 0xff)) * f;
                float gBase = ((c0 >>> 8) & 0xff) + (((c1 >>> 8) & 0xff) - ((c0 >>> 8) & 0xff)) * f;
                float bBase = (c0 & 0xff) + ((c1 & 0xff) - (c0 & 0xff)) * f;

                // Bayer matrix is periodic every 4 pixels horizontally, so query 4 values per row.
                float d0 = (float) GlassPattern.bayerDither(0, y);
                float d1 = (float) GlassPattern.bayerDither(1, y);
                float d2 = (float) GlassPattern.bayerDither(2, y);
                float d3 = (float) GlassPattern.bayerDither(3, y);
                int p0 = 0xff000000 | (clampByte(Math.round(rBase + d0)) << 16)
                        | (clampByte(Math.round(gBase + d0)) << 8) | clampByte(Math.round(bBase + d0));
                int p1 = 0xff000000 | (clampByte(Math.round(rBase + d1)) << 16)
                        | (clampByte(Math.round(gBase + d1)) << 8) | clampByte(Math.round(bBase + d1));
                int p2 = 0xff000000 | (clampByte(Math.round(rBase + d2)) << 16)
                        | (clampByte(Math.round(gBase + d2)) << 8) | clampByte(Math.round(bBase + d2));
                int p3 = 0xff000000 | (clampByte(Math.round(rBase + d3)) << 16)
                        | (clampByte(Math.round(gBase + d3)) << 8) | clampByte(Math.round(bBase + d3));

                int baseIndex = rowOffset * width;
                for (int x = 0; x < width; x++) {
                    int phase = x & 3;
                    buffer[baseIndex + x] = phase == 0 ? p0 : phase == 1 ? p1 : phase == 2 ? p2 : p3;
                }
            }
            bitmap.setPixels(buffer, 0, width, 0, startY, width, rows);
        }
    }

    private static void drawAurora(Canvas canvas, Paint paint) {
        float aspectScale = safeAspect(canvas);
        float sx = Math.min(1f, aspectScale);
        float sy = Math.min(1f, 1f / aspectScale);
        Path path = new Path();

        // Faint diagonal Milky Way dust haze and cool galactic core
        drawMilkyWay(canvas, paint);

        // Ambient aurora atmospheric scattering
        glow(canvas, paint, 196f, 178f, 245f, 0x4c2ce0a8);
        glow(canvas, paint, 286f, 200f, 195f, 0x3638ccf2);
        glow(canvas, paint, 102f, 114f, 205f, 0x369c5cff);
        glow(canvas, paint, 180f, 342f, 260f, 0x3242b4ca);

        // Tinted multi-scale starfield with Milky Way density spine and crisp hero stars
        specks(canvas, paint, 185, 316f, AURORA_STAR_PALETTE, 29, sx, sy, true);
        brightStar(canvas, paint, path, 52f, 68f, 3.6f, 0xffd8f4ff, sx, sy);
        brightStar(canvas, paint, path, 286f, 56f, 4.1f, 0xfff6fcff, sx, sy);
        brightStar(canvas, paint, path, 176f, 40f, 3.0f, 0xffc8e8ff, sx, sy);
        brightStar(canvas, paint, path, 324f, 118f, 3.2f, 0xfffff0d4, sx, sy);
        brightStar(canvas, paint, path, 118f, 146f, 2.7f, 0xffe8dcff, sx, sy);

        // Multi-curtain vertical-ray aurora borealis (far violet-magenta, primary emerald, foreground aqua)
        auroraCurtain(canvas, paint, path, 146f, 112f, -22f, 22f, 10f, 0.40f, 2.15f,
                56, HIGH_RAY_COLORS, 0x2a6cd8ff, 0.68f, 17);
        auroraCurtain(canvas, paint, path, 198f, 138f, -26f, 28f, 13f, 1.05f, 0.55f,
                74, HERO_RAY_COLORS, 0x9c5affd4, 0.96f, 43);
        auroraCurtain(canvas, paint, path, 248f, 96f, 16f, 20f, 9f, 2.35f, 1.40f,
                58, LOW_RAY_COLORS, 0x7458ffd0, 0.80f, 71);

        // Valley haze separating the luminous sky from the distant peaks
        glow(canvas, paint, 180f, 376f, 255f, 0x3e58c8cc);

        // Far misty alpine ridge + aurora-lit glacier faces
        polygon(canvas, paint, path, 0xff22435b, -8, 466, 38, 356, 76, 392, 134, 282, 172, 344,
                206, 382, 244, 322, 294, 398, 336, 348, 370, 386, 370, 520, -8, 520);
        polygon(canvas, paint, path, 0xff62a4b8, 108, 332, 134, 282, 172, 344, 152, 334, 138, 344, 128, 318, 118, 342);
        polygon(canvas, paint, path, 0xff5294aa, 218, 366, 244, 322, 270, 362, 254, 354, 246, 362, 234, 346);
        polygon(canvas, paint, path, 0xff458298, 14, 404, 38, 356, 60, 378, 46, 376, 36, 385);
        polygon(canvas, paint, path, 0xff48889e, 316, 376, 336, 348, 356, 376, 342, 370, 332, 377);

        // Atmospheric mist layer 1
        mistBand(canvas, paint, 360f, 456f, 0x0046c4c6, 0x3e4ebcc8, 0x000a2030);

        // Midground faceted ridge with stronger contrast
        polygon(canvas, paint, path, 0xff142c42, -8, 444, 32, 378, 76, 422, 118, 382, 166, 442,
                214, 406, 258, 434, 306, 388, 346, 418, 370, 448, 370, 525, -8, 525);
        polygon(canvas, paint, path, 0xff3b7088, 14, 406, 32, 378, 52, 398, 40, 396, 30, 404);
        polygon(canvas, paint, path, 0xff34657d, 102, 404, 118, 382, 136, 406, 124, 402, 114, 408);
        polygon(canvas, paint, path, 0xff386a82, 286, 414, 306, 388, 324, 410, 312, 405, 302, 412);

        // Atmospheric mist layer 2 above the frozen lake
        mistBand(canvas, paint, 418f, 492f, 0x00349cb2, 0x3a3cb4c4, 0x00091c2a);

        // Dark rocky headlands hugging left and right edges behind the lake
        polygon(canvas, paint, path, 0xff091b29, -8, 458, 54, 444, 118, 474, -8, 488);
        polygon(canvas, paint, path, 0xff091a28, 368, 454, 304, 444, 240, 474, 368, 488);

        // Frozen glacial lake reflecting emerald, cyan, and violet aurora curtains
        drawFrozenLake(canvas, paint, path, sx, sy);

        // Framing snowdrifts opening a wide glacial lake basin with cool nocturnal tones
        terrain(canvas, paint, path, 518, 532, 574, 532, 0xff294d62, 0xff0d1f2e, 0x2c6ec4d8);
        terrain(canvas, paint, path, 566, 610, 534, 582, 0xff366076, 0xff12293a, 0x2a7cd2e2);
        terrain(canvas, paint, path, 612, 584, 628, 608, 0xff244458, 0xff071420, 0x2068b8cc);

        // Snow-laden boreal pines flanking the lake without obscuring the reflection
        pine(canvas, paint, path, 24f, 602f, 114f, 0xff0e2c3a, 0xff061722, 0xff548496, 0x2e58f0d8, 1.16f, 11);
        pine(canvas, paint, path, 56f, 586f, 74f, 0xff123646, 0xff091f2c, 0xff5c8ea0, 0x2658f0d8, 1.14f, 23);
        pine(canvas, paint, path, 84f, 594f, 48f, 0xff184050, 0xff0c2634, 0xff689cac, 0x2258f0d8, 1.10f, 37);
        pine(canvas, paint, path, 336f, 594f, 108f, 0xff0c2836, 0xff051520, 0xff508092, 0x2e58f0d8, 1.16f, 53);
        pine(canvas, paint, path, 302f, 578f, 66f, 0xff143848, 0xff0a202c, 0xff6092a4, 0x2458f0d8, 1.14f, 67);

        // Sparse crisp diamond-dust snow motes
        specks(canvas, paint, 46, LOGICAL_HEIGHT, AURORA_STAR_PALETTE, 97, sx, sy, false);
    }

    private static void drawCabin(Canvas canvas, Paint paint, float aspectScale) {
        float safe = safeAspect(aspectScale);
        float sx = Math.min(1f, safe);
        float sy = Math.min(1f, 1f / safe);
        Path path = new Path();
        Path helper = new Path();
        RectF rect = new RectF();
        int[] glowColors = new int[INV_SQ_STOPS.length];

        // Subtle warm alpenglow wash rising softly behind the mountain saddle
        inverseSquareGlow(canvas, paint, glowColors, 184f, 368f, 250f, 150f, 0xffe09474, 0.24f, 3.2f);

        // Twilight starfield fading gracefully before the warm horizon
        specks(canvas, paint, 155, 290f, CABIN_STAR_PALETTE, 47, sx, sy, false);
        brightStar(canvas, paint, path, 274f, 66f, 3.9f, 0xfffff4e0, sx, sy);
        brightStar(canvas, paint, path, 54f, 92f, 3.1f, 0xffffead0, sx, sy);
        brightStar(canvas, paint, path, 316f, 142f, 2.8f, 0xffffebd4, sx, sy);
        brightStar(canvas, paint, path, 198f, 44f, 2.6f, 0xffece8ff, sx, sy);

        // Soft multi-layer twilight crescent moon halo (kept circular regardless of aspect ratio)
        float moonCx = 108f;
        float moonCy = 180f;
        float moonRx = 25f * sx;
        float moonRy = 25f * sy;
        inverseSquareGlow(canvas, paint, glowColors, moonCx, moonCy, 225f * sx, 225f * sy, 0xfff8aa80, 0.34f, 5.2f);
        inverseSquareGlow(canvas, paint, glowColors, moonCx, moonCy, 104f * sx, 104f * sy, 0xffffdfb4, 0.46f, 6.2f);
        inverseSquareGlow(canvas, paint, glowColors, moonCx, moonCy, 48f * sx, 48f * sy, 0xfffff4df, 0.48f, 7.6f);
        drawCrescentMoon(canvas, paint, path, helper, moonCx, moonCy, moonRx, moonRy);

        // Far misty mountain ridge with warm rose-peach alpenglow faces
        inverseSquareGlow(canvas, paint, glowColors, 268f, 294f, 118f, 58f, 0xffe89e82, 0.22f, 4.0f);
        inverseSquareGlow(canvas, paint, glowColors, 168f, 336f, 96f, 44f, 0xffdc9886, 0.14f, 4.2f);
        polygon(canvas, paint, path, 0xff4c3c5c, -6, 404, 58, 316, 114, 368, 166, 318, 210, 358,
                268, 270, 308, 342, 338, 326, 366, 386, 366, 520, -6, 520);
        gradientPolygon(canvas, paint, path, 270f, 324f, 0xffe6ac96, 0xffb47c86,
                236, 324, 268, 270, 294, 318, 278, 310, 266, 318, 256, 302);
        gradientPolygon(canvas, paint, path, 316f, 344f, 0xffcf9590, 0xff9b6e7c,
                36, 342, 58, 316, 78, 340, 64, 336, 52, 344);
        gradientPolygon(canvas, paint, path, 318f, 342f, 0xffc89290, 0xff956c7c,
                146, 340, 166, 318, 184, 340, 172, 336, 162, 342);
        gradientPolygon(canvas, paint, path, 326f, 350f, 0xffc6908c, 0xff8e6878,
                320, 344, 338, 326, 354, 350, 342, 344, 332, 348);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(0.85f);
        paint.setColor(0x58ffd2b0);
        canvas.drawLine(236f, 324f, 268f, 270f, paint);
        paint.setColor(0x40ffc8a8);
        canvas.drawLine(146f, 340f, 166f, 318f, paint);
        paint.setColor(0x44ffc8a8);
        canvas.drawLine(36f, 342f, 58f, 316f, paint);
        paint.setColor(0x38ffc4a4);
        canvas.drawLine(320f, 344f, 338f, 326f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);

        mistBand(canvas, paint, 340f, 448f, 0x00dca690, 0x42dca292, 0x004e3954);

        // Midground ridge softening depth into the valley treeline
        polygon(canvas, paint, path, 0xff3b2c48, -6, 424, 42, 362, 92, 412, 148, 378, 198, 416,
                252, 372, 312, 408, 366, 368, 366, 528, -6, 528);
        gradientPolygon(canvas, paint, path, 362f, 385f, 0xffaa7e88, 0xff78596c,
                24, 384, 42, 362, 60, 382, 48, 379, 38, 385);
        gradientPolygon(canvas, paint, path, 372f, 395f, 0xffa67a84, 0xff74566a,
                232, 392, 252, 372, 272, 394, 258, 389, 248, 395);

        mistBand(canvas, paint, 388f, 474f, 0x00cfa098, 0x36c29292, 0x003c2c46);

        // Distant snowy rolling hill + far pine ridge (cool twilight lavender snow for warm-key contrast)
        terrain(canvas, paint, path, 448, 388, 426, 446, 0xff6f5c78, 0xff3b2d48, 0x26d8b4bc);
        float pineWidth = Math.max(0.95f, Math.min(1.26f, safe));
        pine(canvas, paint, path, 96f, 446f, 34f, 0xff46364e, 0xff35283e, 0xff8c768e, 0, pineWidth * 0.92f, 13);
        pine(canvas, paint, path, 114f, 450f, 26f, 0xff4d3b56, 0xff3a2c44, 0xff947e96, 0, pineWidth * 0.92f, 19);
        pine(canvas, paint, path, 132f, 454f, 22f, 0xff52405c, 0xff3e2f48, 0xff9a849c, 0, pineWidth * 0.90f, 23);
        pine(canvas, paint, path, 244f, 452f, 28f, 0xff42334a, 0xff32263c, 0xff88728a, 0, pineWidth * 0.92f, 29);
        pine(canvas, paint, path, 262f, 450f, 36f, 0xff3e2f46, 0xff2e2238, 0xff826c84, 0, pineWidth * 0.92f, 31);
        pine(canvas, paint, path, 284f, 454f, 24f, 0xff483850, 0xff362940, 0xff8e7890, 0, pineWidth * 0.90f, 37);

        // Midground snow slope & denser multi-height pine treeline framing the clearing
        terrain(canvas, paint, path, 464, 510, 440, 488, 0xff7b6682, 0xff40314c, 0x28e4c4ca);
        pine(canvas, paint, path, 22f, 496f, 76f, 0xff34273e, 0xff23192e, 0xff927c98, 0, pineWidth, 41);
        pine(canvas, paint, path, 48f, 506f, 54f, 0xff3a2c44, 0xff281e34, 0xff9a849e, 0, pineWidth, 43);
        pine(canvas, paint, path, 74f, 510f, 40f, 0xff41324b, 0xff2e223a, 0xffa08aa4, 0x2cffd088, pineWidth, 47);
        pine(canvas, paint, path, 276f, 512f, 46f, 0xff3a2c44, 0xff281e34, 0xff9a849e, 0x38ffd088, pineWidth, 59);
        pine(canvas, paint, path, 298f, 516f, 68f, 0xff31253c, 0xff21182c, 0xff907a94, 0x24ffd088, pineWidth, 61);
        pine(canvas, paint, path, 326f, 518f, 102f, 0xff281e32, 0xff1a1226, 0xff86708a, 0, pineWidth, 67);

        // Cabin clearing snowdrift (deep velvet twilight lavender so golden window light pops)
        terrain(canvas, paint, path, 536, 498, 566, 492, 0xff846f8a, 0xff3c2e48, 0x2ce8cad0);

        // Cozy timber cabin, chimney smoke wisps, and inverse-square golden window spill across snow
        drawHouse(canvas, paint, path, rect, glowColors, sx, sy);

        // Foreground drift curving beneath the cabin path + warm bounce kiss where path meets crest
        terrain(canvas, paint, path, 584, 558, 636, 582, 0xff5e4d68, 0xff231b2e, 0x26d8bcc8);
        inverseSquareGlow(canvas, paint, glowColors, 166f, 594f, 78f, 20f, 0xffffbe68, 0.28f, 8.2f);
        pine(canvas, paint, path, 14f, 616f, 122f, 0xff231a2e, 0xff150f20, 0xff7e6c8a, 0, pineWidth, 73);
        pine(canvas, paint, path, 44f, 626f, 62f, 0xff2c2238, 0xff1b1428, 0xff8a7692, 0x28ffc478, pineWidth, 79);
        pine(canvas, paint, path, 346f, 618f, 132f, 0xff21182c, 0xff130d1e, 0xff7a6884, 0, pineWidth, 83);

        // Soft drifting snowflakes (subtle warm tint near window light cone)
        specks(canvas, paint, 54, LOGICAL_HEIGHT, CABIN_STAR_PALETTE, 113, sx, sy, false);
    }

    private static void drawMilkyWay(Canvas canvas, Paint paint) {
        // Overlapping soft dust clouds along a diagonal galactic spine from top-left to mid-right
        int[] cols = {0x1c7ab4f2, 0x16888ce8, 0x14d6b8f2, 0x1a68a6dc, 0x1292bce8};
        float[] cx = {46f, 108f, 174f, 238f, 302f};
        float[] cy = {26f, 78f, 124f, 172f, 224f};
        float[] rx = {96f, 112f, 120f, 104f, 88f};
        float[] ry = {34f, 40f, 44f, 36f, 30f};
        for (int i = 0; i < cx.length; i++) {
            canvas.save();
            canvas.translate(cx[i], cy[i]);
            canvas.rotate(34f);
            canvas.scale(rx[i], ry[i]);
            paint.setShader(new RadialGradient(0f, 0f, 1f, cols[i], cols[i] & 0x00ffffff, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, 1f, paint);
            canvas.restore();
        }
        // Subtle dark dust rift carving natural astronomical structure down the band
        canvas.save();
        canvas.translate(168f, 118f);
        canvas.rotate(34f);
        canvas.scale(116f, 15f);
        paint.setShader(new RadialGradient(0f, 0f, 1f, 0x1c020612, 0x00020612, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restore();
        paint.setShader(null);
    }

    private static void auroraCurtain(Canvas canvas, Paint paint, Path path,
                                      float centerY, float rayBaseHeight, float slope,
                                      float amp1, float amp2, float phase1, float phase2,
                                      int rayCount, int[] rayPalette, int crestColor,
                                      float crestStrength, int seed) {
        // 1. Overlapping broad feathered vertical glow columns replace hard-edged polygon veils
        LinearGradient unitRay = new LinearGradient(0f, 0f, 0f, -1f, rayPalette, RAY_STOPS, Shader.TileMode.CLAMP);
        paint.setShader(unitRay);
        int veilColumns = 24;
        for (int i = 0; i < veilColumns; i++) {
            float t = (i + 0.5f) / veilColumns;
            float cx = -16f + t * 392f;
            float baseY = curtainFoldY(t, centerY, slope, amp1, amp2, phase1, phase2) + 10f;
            float dy = curtainFoldSlope(t, slope, amp1, amp2, phase1, phase2);
            float foldBoost = 1f + 0.45f * Math.min(1f, Math.abs(dy) / 145f);
            float colH = rayBaseHeight * (0.94f + 0.22f * (float) Math.sin(t * TAU * 1.4f + phase2));
            float edgeFade = Math.max(0.18f, (float) Math.sin(t * Math.PI) * 0.85f + 0.15f);
            float skewX = (cx - 180f) / 480f;

            paint.setAlpha(clampByte(Math.round(52f * foldBoost * edgeFade * crestStrength)));
            canvas.save();
            canvas.translate(cx, baseY);
            canvas.skew(skewX, 0f);
            canvas.scale(38f, colH);
            canvas.drawOval(-0.5f, -1f, 0.5f, 0f, paint);
            canvas.restore();
        }

        // 2. Vertical magnetic-zenith-fanned rays using the same shared unit shader
        for (int i = 0; i < rayCount; i++) {
            int hash = ((i + seed) * 0x9e3779b9) ^ (i * 1597334677);
            float jitter = ((hash & 0xff) / 255f - 0.5f) * 0.012f;
            float t = clamp01((i + 0.5f) / rayCount + jitter);
            float rx = -14f + t * 388f;
            float baseY = curtainFoldY(t, centerY, slope, amp1, amp2, phase1, phase2) + 5f;
            float dy = curtainFoldSlope(t, slope, amp1, amp2, phase1, phase2);
            float foldBoost = 1f + 0.55f * Math.min(1f, Math.abs(dy) / 145f);
            float hMod = 0.56f + 0.64f * (((hash >>> 8) & 0xff) / 255f)
                    + 0.16f * (float) Math.sin(t * TAU * 3.0f + phase1 * 1.7f);
            float rayH = rayBaseHeight * hMod;
            float rayW = 4.6f + 7.8f * (((hash >>> 16) & 0xff) / 255f);
            float edgeFade = Math.max(0.18f, (float) Math.sin(t * Math.PI) * 0.85f + 0.15f);
            int alpha = clampByte(Math.round((48f + 74f * (((hash >>> 24) & 0xff) / 255f))
                    * foldBoost * edgeFade * crestStrength));
            float skewX = (rx - 180f) / 480f;

            paint.setAlpha(alpha);
            canvas.save();
            canvas.translate(rx, baseY);
            canvas.skew(skewX, 0f);
            canvas.scale(rayW, rayH);
            canvas.drawOval(-0.5f, -1f, 0.5f, 0f, paint);
            canvas.restore();

            if ((i & 3) == 0) {
                paint.setAlpha(clampByte(Math.round(alpha * 0.78f)));
                canvas.save();
                canvas.translate(rx, baseY);
                canvas.skew(skewX, 0f);
                canvas.scale(rayW * 0.30f, rayH * 0.94f);
                canvas.drawOval(-0.5f, -1f, 0.5f, 0f, paint);
                canvas.restore();
            }
        }
        paint.setAlpha(255);
        paint.setShader(null);

        // 3. Ethereal whispered emission crest (delicate bloom + razor core, never a heavy tube)
        int steps = 36;
        path.rewind();
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float x = -18f + t * 396f;
            float y = curtainFoldY(t, centerY, slope, amp1, amp2, phase1, phase2);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        int crestRgb = crestColor & 0x00ffffff;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.6f);
        paint.setColor((clampByte(Math.round(22f * crestStrength)) << 24) | crestRgb);
        canvas.drawPath(path, paint);
        paint.setStrokeWidth(0.9f);
        paint.setColor((clampByte(Math.round(38f * crestStrength)) << 24) | 0x009cffe4);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static float curtainFoldY(float t, float centerY, float slope,
                                      float amp1, float amp2, float phase1, float phase2) {
        return centerY
                + amp1 * (float) Math.sin(t * TAU + phase1)
                + amp2 * (float) Math.sin(t * TAU * 2f + phase2)
                + slope * (t - 0.5f);
    }

    private static float curtainFoldSlope(float t, float slope, float amp1, float amp2, float phase1, float phase2) {
        return amp1 * TAU * (float) Math.cos(t * TAU + phase1)
                + amp2 * TAU * 2f * (float) Math.cos(t * TAU * 2f + phase2)
                + slope;
    }

    private static void drawFrozenLake(Canvas canvas, Paint paint, Path path, float sx, float sy) {
        float lakeTop = 468f;
        float lakeBot = 588f;
        // Mirror ice base
        paint.setShader(new LinearGradient(0f, lakeTop, 0f, lakeBot,
                new int[]{0xff0e3145, 0xff0a2538, 0xff061826, 0xff040f1a},
                new float[]{0f, 0.28f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, lakeTop, LOGICAL_WIDTH, lakeBot, paint);
        paint.setShader(null);

        // Soft vertically mirrored aurora reflection pools aligned beneath curtain folds
        int[] glowColors = new int[INV_SQ_STOPS.length];
        inverseSquareGlow(canvas, paint, glowColors, 128f, 502f, 92f, 52f, 0xff38ecc6, 0.34f, 4.8f);
        inverseSquareGlow(canvas, paint, glowColors, 224f, 514f, 108f, 56f, 0xff3eb8ec, 0.30f, 4.4f);
        inverseSquareGlow(canvas, paint, glowColors, 172f, 488f, 84f, 40f, 0xff8c5ce8, 0.18f, 5.2f);
        inverseSquareGlow(canvas, paint, glowColors, 272f, 496f, 64f, 36f, 0xff44f0ca, 0.22f, 5.2f);

        // Feathered radial reflection shimmer streaks (soft glowing ripples, never hard bars)
        for (int i = 0; i < 26; i++) {
            int h = ((i + 19) * 7919) ^ (i * 1103515245);
            float frac = (i + 0.5f) / 26f;
            float y = lakeTop + 6f + frac * frac * 68f;
            float centerX = 72f + ((h & 0xffff) / 65535f) * 216f;
            float halfW = (18f + ((h >>> 16) & 0x1f)) * (0.60f + frac * 0.85f);
            float hh = 1.4f + frac * 2.2f;
            int rgb = i % 4 == 0 ? 0x0066ffe0 : i % 4 == 1 ? 0x0058d8ff : i % 4 == 2 ? 0x009e76f8 : 0x00b6f6ff;
            int alpha = clampByte(Math.round((44f + 56f * (1f - Math.abs(centerX - 180f) / 180f)) * (1f - frac * 0.38f)));
            int col = (alpha << 24) | rgb;
            canvas.save();
            canvas.translate(centerX, y);
            canvas.scale(halfW, hh);
            paint.setShader(new RadialGradient(0f, 0f, 1f, col, rgb, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, 1f, paint);
            canvas.restore();
        }
        paint.setShader(null);

        // Layered frost shelf highlight tracing the far lake shoreline
        path.rewind();
        path.moveTo(0f, 472f);
        path.cubicTo(90f, 466f, 130f, 478f, 182f, 475f);
        path.cubicTo(234f, 472f, 286f, 466f, 360f, 472f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(4.0f);
        paint.setShader(new LinearGradient(0f, 472f, LOGICAL_WIDTH, 472f,
                new int[]{0x0044e4d6, 0x3684ffe8, 0x2c64d8ff, 0x0044c0e0},
                new float[]{0f, 0.34f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.translate(0f, 1.4f);
        canvas.drawPath(path, paint);
        canvas.restore();
        paint.setShader(null);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x6896d6e6);
        canvas.drawPath(path, paint);
        paint.setStrokeWidth(0.72f);
        paint.setColor(0x90d8f8ff);
        canvas.save();
        canvas.translate(0f, -0.55f);
        canvas.drawPath(path, paint);
        canvas.restore();

        // Subtle wind-scoured foreground ice cracks catching aurora glint
        paint.setStrokeWidth(0.75f);
        paint.setColor(0x2ca4e4f2);
        path.rewind();
        path.moveTo(116f, 518f);
        path.lineTo(148f, 504f);
        path.lineTo(178f, 512f);
        path.lineTo(206f, 498f);
        canvas.drawPath(path, paint);
        paint.setStrokeWidth(0.45f);
        paint.setColor(0x46d8f8ff);
        canvas.save();
        canvas.translate(0f, -0.35f);
        canvas.drawPath(path, paint);
        canvas.restore();
        paint.setStrokeWidth(0.75f);
        paint.setColor(0x2ca4e4f2);
        path.rewind();
        path.moveTo(188f, 530f);
        path.lineTo(222f, 521f);
        path.lineTo(248f, 531f);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);

        // Crisp ice-crystal starlight micro-glints across the open frozen basin
        for (int i = 0; i < 30; i++) {
            int h = ((i + 41) * 7919) ^ (i * 1597334677);
            float u = (h & 0xffff) / 65535f;
            float v = ((h >>> 16) & 0xffff) / 65535f;
            float gx = 78f + u * 208f;
            float gy = 480f + v * 52f;
            float persp = 0.72f + v * 0.42f;
            float r = (i % 7 == 0 ? 0.88f : i % 3 == 0 ? 0.62f : 0.44f) * persp;
            float rx = r * sx;
            float ry = r * sy;
            int alpha = 58 + ((h >>> 24) & 0x67);
            int rgb = ICE_GLINT_PALETTE[i & (ICE_GLINT_PALETTE.length - 1)] & 0x00ffffff;
            paint.setColor((alpha << 24) | rgb);
            canvas.drawOval(gx - rx, gy - ry, gx + rx, gy + ry, paint);
        }

        // Delicate diamond starlight glints along the aurora reflection corridor & frost shelf
        iceGlint(canvas, paint, path, 122f, 479f, 1.85f, 0xffd2fff4, sx, sy);
        iceGlint(canvas, paint, path, 142f, 496f, 2.25f, 0xffeefaff, sx, sy);
        iceGlint(canvas, paint, path, 186f, 486f, 1.65f, 0xffd8eaff, sx, sy);
        iceGlint(canvas, paint, path, 218f, 513f, 2.15f, 0xffc8fff0, sx, sy);
        iceGlint(canvas, paint, path, 248f, 479f, 1.75f, 0xffe4f6ff, sx, sy);
        iceGlint(canvas, paint, path, 162f, 524f, 1.90f, 0xfff2fcff, sx, sy);
    }

    private static void drawCrescentMoon(Canvas canvas, Paint paint, Path outer, Path shadow,
                                         float cx, float cy, float rx, float ry) {
        // Subtle earthshine reveals the full lunar sphere floating in twilight
        paint.setColor(0x20eedce8);
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint);

        // Crescent built by subtracting an offset inner oval so the sunlit limb faces the cabin & peaks
        outer.rewind();
        outer.addOval(cx - rx, cy - ry, cx + rx, cy + ry, Path.Direction.CW);
        shadow.rewind();
        float shCx = cx - rx * 0.44f;
        float shCy = cy - ry * 0.26f;
        float shRx = rx * 0.92f;
        float shRy = ry * 0.92f;
        shadow.addOval(shCx - shRx, shCy - shRy, shCx + shRx, shCy + shRy, Path.Direction.CW);
        outer.op(shadow, Path.Op.DIFFERENCE);

        paint.setShader(new LinearGradient(cx - rx * 0.2f, cy - ry, cx + rx, cy + ry,
                new int[]{0xfffffbf0, 0xffffebbc, 0xfff8d49c},
                new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(outer, paint);
        paint.setShader(null);
    }

    private static void drawHouse(Canvas canvas, Paint paint, Path path, RectF rect,
                                  int[] glowColors, float sx, float sy) {
        // Inverse-square golden-amber light spill across the cool twilight snowdrifts
        inverseSquareGlow(canvas, paint, glowColors, 198f, 542f, 146f, 68f, 0xffffaa48, 0.62f, 4.8f);
        inverseSquareGlow(canvas, paint, glowColors, 174f, 558f, 88f, 36f, 0xffffd882, 0.68f, 5.5f);
        inverseSquareGlow(canvas, paint, glowColors, 226f, 556f, 76f, 32f, 0xffffce74, 0.58f, 5.5f);
        inverseSquareGlow(canvas, paint, glowColors, 200f, 568f, 68f, 32f, 0xffffc060, 0.54f, 5.2f);
        inverseSquareGlow(canvas, paint, glowColors, 272f, 548f, 52f, 24f, 0xffffb85e, 0.42f, 5.0f);

        // Gently winding snow path illuminated warmly from the doorstep
        path.rewind();
        path.moveTo(191f, 546f);
        path.lineTo(211f, 546f);
        path.cubicTo(207f, 568f, 191f, 588f, 172f, 616f);
        path.lineTo(138f, 616f);
        path.cubicTo(158f, 588f, 181f, 568f, 191f, 546f);
        path.close();
        paint.setShader(new LinearGradient(198f, 546f, 158f, 616f,
                new int[]{0x74ffe29a, 0x38ffbc6a, 0x10e08862, 0x00c07060},
                new float[]{0f, 0.34f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);

        // Subtle compacted footprint dimples along the glowing path
        paint.setColor(0x28563c58);
        canvas.drawOval(189f, 556f, 194f, 559f, paint);
        canvas.drawOval(182f, 567f, 187.5f, 570f, paint);
        canvas.drawOval(174f, 579f, 180f, 582.5f, paint);
        canvas.drawOval(164f, 593f, 170.5f, 596.5f, paint);

        // Stone chimney with subtle masonry courses and plump warm-bounced snow cap
        paint.setColor(0xff422e42);
        canvas.drawRect(228f, 454f, 240f, 484f, paint);
        paint.setColor(0x28ffbe78);
        canvas.drawRect(228.5f, 456.5f, 239.5f, 458.5f, paint);
        paint.setColor(0x22f0d4dc);
        canvas.drawRect(229f, 461f, 234f, 463.5f, paint);
        canvas.drawRect(234f, 467f, 239f, 469.5f, paint);
        canvas.drawRect(229f, 473f, 234f, 475.5f, paint);
        paint.setShader(new LinearGradient(0f, 452f, 0f, 456.5f,
                0xfff5e0e4, 0xffffd6a8, Shader.TileMode.CLAMP));
        rect.set(226.5f, 452f, 241.5f, 456.5f);
        canvas.drawRoundRect(rect, 2f, 2f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(0.85f);
        paint.setColor(0x82ffc884);
        canvas.drawLine(228.5f, 456.2f, 239.5f, 456.2f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
        inverseSquareGlow(canvas, paint, glowColors, 234f, 451f, 22f * sx, 13f * sy, 0xffffa858, 0.28f, 6.2f);

        // Cozy curling chimney smoke wisps fading into the crisp twilight sky
        drawSmokeWisps(canvas, paint);

        // Timber gable front wall + shadowed side wall
        polygon(canvas, paint, path, 0xff54394a, 158, 500, 198, 465, 238, 500, 238, 548, 158, 548);
        // Subtle horizontal timber plank lines
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.75f);
        paint.setColor(0x2a241428);
        for (int py = 508; py <= 542; py += 6) {
            canvas.drawLine(159f, py, 237f, py, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        // Side wall in cool twilight shadow
        polygon(canvas, paint, path, 0xff3c283b, 238, 500, 263, 499, 263, 543, 238, 548);
        // Grounded corner log posts
        paint.setColor(0xff382436);
        canvas.drawRect(157.5f, 499f, 161f, 548f, paint);
        canvas.drawRect(236f, 499f, 239.5f, 548f, paint);

        // Deep eaves shadow beneath the thick snow roof
        polygon(canvas, paint, path, 0xff2e1e30, 198, 465, 238, 500, 267, 500, 227, 464);

        // Plush snow-blanketed roof tinted cool twilight lavender with warm eaves sheen
        path.rewind();
        path.moveTo(148f, 507f);
        path.lineTo(192f, 458f);
        path.lineTo(230f, 458f);
        path.lineTo(272f, 499f);
        path.cubicTo(266f, 505f, 258f, 505f, 254f, 501f);
        path.lineTo(226f, 473f);
        path.lineTo(197f, 472f);
        path.lineTo(164f, 506f);
        path.cubicTo(158f, 510f, 152f, 510f, 148f, 507f);
        path.close();
        paint.setShader(new LinearGradient(198f, 458f, 212f, 507f,
                new int[]{0xffd8c2ce, 0xffb89db2, 0xff8e748e},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
        // Warm snow-cap rim bounce clipped cleanly onto the upper roof slope beside the chimney
        canvas.save();
        canvas.clipPath(path);
        inverseSquareGlow(canvas, paint, glowColors, 234f, 466f, 26f * sx, 16f * sy, 0xffffb468, 0.26f, 5.8f);
        canvas.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(0.95f);
        paint.setColor(0x52ffd8a0);
        path.rewind();
        path.moveTo(194f, 458.4f);
        path.lineTo(229.5f, 458.4f);
        path.lineTo(244f, 472f);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);

        // Delicate glistening icicles under the right eaves catching amber glow
        polygon(canvas, paint, path, 0x98ffe8d8, 241, 501, 243.4f, 501, 242.2f, 509);
        polygon(canvas, paint, path, 0x80ffdec8, 247, 502, 249.0f, 502, 248.0f, 507.5f);
        polygon(canvas, paint, path, 0x88ffe8d8, 254, 502, 256.2f, 502, 255.1f, 510.5f);
        polygon(canvas, paint, path, 0x6ce8e0ec, 155, 507, 157.0f, 507, 156.0f, 512.5f);

        // Front timber door with warm pane, frame, and sheltered doorstep
        paint.setColor(0xff382334);
        rect.set(192f, 515f, 210f, 548f);
        canvas.drawRoundRect(rect, 2f, 2f, paint);
        paint.setColor(0xff4c3144);
        rect.set(194f, 517f, 208f, 547f);
        canvas.drawRoundRect(rect, 1.5f, 1.5f, paint);
        paint.setColor(0xffffd886);
        rect.set(197.5f, 521f, 204.5f, 529f);
        canvas.drawRoundRect(rect, 1f, 1f, paint);
        paint.setColor(0xffffdc94);
        canvas.drawCircle(205.5f, 535.5f, 1.0f, paint);

        // Tiny glowing porch lantern casting local golden warmth
        inverseSquareGlow(canvas, paint, glowColors, 212.5f, 521f, 24f * sx, 24f * sy, 0xffffc86c, 0.56f, 10.0f);
        paint.setColor(0xff2c1c2a);
        canvas.drawRect(211f, 517.5f, 214f, 523.5f, paint);
        paint.setColor(0xfffff0ba);
        canvas.drawRect(211.7f, 519f, 213.3f, 522.4f, paint);

        // Glowing golden-amber windows (left, right, small attic gable, and side wall peek)
        inverseSquareGlow(canvas, paint, glowColors, 177f, 519f, 28f, 26f, 0xffffce74, 0.56f, 8.5f);
        inverseSquareGlow(canvas, paint, glowColors, 224f, 519f, 24f, 24f, 0xffffc86e, 0.50f, 8.5f);
        inverseSquareGlow(canvas, paint, glowColors, 198f, 487f, 18f, 18f, 0xffffd47a, 0.48f, 8.5f);
        inverseSquareGlow(canvas, paint, glowColors, 251f, 520f, 16f, 16f, 0xffffc46a, 0.34f, 8.5f);

        drawGlowingWindow(canvas, paint, rect, 168f, 510f, 186f, 527f, true);
        drawGlowingWindow(canvas, paint, rect, 217f, 510f, 231f, 527f, true);
        drawGlowingWindow(canvas, paint, rect, 194f, 482f, 202f, 492f, false);
        // Subtle foreshortened side window
        paint.setColor(0xffffd47c);
        rect.set(247f, 514f, 255f, 526f);
        canvas.drawRoundRect(rect, 1.4f, 1.4f, paint);
        paint.setColor(0xff7d4e3b);
        canvas.drawRect(250.5f, 514.5f, 251.5f, 525.5f, paint);
        paint.setColor(0xffdfc4cc);
        rect.set(245.5f, 525.5f, 256.5f, 528.2f);
        canvas.drawRoundRect(rect, 1.2f, 1.2f, paint);
    }

    private static void drawGlowingWindow(Canvas canvas, Paint paint, RectF rect,
                                          float left, float top, float right, float bottom, boolean hasSill) {
        float cx = (left + right) * 0.5f;
        float cy = (top + bottom) * 0.5f;
        float r = Math.max(right - left, bottom - top) * 0.72f;
        paint.setShader(new RadialGradient(cx, cy - (bottom - top) * 0.1f, r,
                new int[]{0xfffff6d0, 0xffffd67a, 0xffe89c4a},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, 1.8f, 1.8f, paint);
        paint.setShader(null);

        paint.setColor(0xff7a4a3a);
        canvas.drawRect(cx - 0.75f, top + 0.8f, cx + 0.75f, bottom - 0.8f, paint);
        canvas.drawRect(left + 0.8f, cy - 0.65f, right - 0.8f, cy + 0.65f, paint);

        // Warm glint at upper-left pane corner
        paint.setColor(0xc8fff9e4);
        canvas.drawCircle(left + (right - left) * 0.25f, top + (bottom - top) * 0.25f, 1.1f, paint);

        if (hasSill) {
            paint.setColor(0xfff0d4d6);
            rect.set(left - 2f, bottom - 0.8f, right + 2f, bottom + 2.8f);
            canvas.drawRoundRect(rect, 1.4f, 1.4f, paint);
            paint.setColor(0x64ffe096);
            rect.set(left - 1.5f, bottom - 0.8f, right + 1.5f, bottom + 0.6f);
            canvas.drawRoundRect(rect, 0.7f, 0.7f, paint);
        }
    }

    private static void drawSmokeWisps(Canvas canvas, Paint paint) {
        int puffs = 16;
        for (int i = 0; i < puffs; i++) {
            float t = i / (float) (puffs - 1);
            // Graceful S-curve rising from the chimney flue and drifting eastward in twilight air
            float px = 235f + t * 58f + (float) Math.sin(t * TAU * 1.15f) * (6.5f + t * 10f);
            float py = 450f - t * 136f;
            float radius = 6.0f + t * 18.0f;
            float rise = Math.min(1f, t / 0.10f);
            float fadeOut = (1f - t) * (1f - t * 0.25f);
            int alpha = clampByte(Math.round(88f * (0.50f + 0.50f * rise) * fadeOut));
            int r = Math.round(255f - t * 44f);
            int g = Math.round(238f - t * 38f);
            int b = Math.round(226f + t * 4f);
            int col = (alpha << 24) | (r << 16) | (g << 8) | b;
            paint.setShader(new RadialGradient(px, py, radius, col, col & 0x00ffffff, Shader.TileMode.CLAMP));
            canvas.drawCircle(px, py, radius, paint);
        }
        paint.setShader(null);
    }

    private static void mistBand(Canvas canvas, Paint paint, float topY, float bottomY,
                                 int topCol, int midCol, int botCol) {
        paint.setShader(new LinearGradient(0f, topY, 0f, bottomY,
                new int[]{topCol, midCol, botCol},
                new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, topY, LOGICAL_WIDTH, bottomY, paint);
        paint.setShader(null);
    }

    private static void glow(Canvas canvas, Paint paint, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color, color & 0x00ffffff, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, LOGICAL_WIDTH, LOGICAL_HEIGHT, paint);
        paint.setShader(null);
    }

    private static void inverseSquareGlow(Canvas canvas, Paint paint, int[] colors,
                                          float x, float y, float rx, float ry,
                                          int colorRgb, float peakAlpha, float k) {
        float tail = 1f / (1f + k);
        float invSpan = 1f / (1f - tail);
        int rgb = colorRgb & 0x00ffffff;
        for (int i = 0; i < INV_SQ_STOPS.length; i++) {
            float d = INV_SQ_STOPS[i];
            float falloff = Math.max(0f, (1f / (1f + k * d * d) - tail) * invSpan);
            float window = 1f - d * d;
            colors[i] = (clampByte(Math.round(peakAlpha * falloff * window * 255f)) << 24) | rgb;
        }
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx, ry);
        paint.setShader(new RadialGradient(0f, 0f, 1f, colors, INV_SQ_STOPS, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restore();
        paint.setShader(null);
    }

    private static void terrain(Canvas canvas, Paint paint, Path path,
                                float left, float leftCurve, float rightCurve, float right,
                                int start, int end, int rimColor) {
        path.rewind();
        path.moveTo(-4f, left);
        path.cubicTo(110f, leftCurve, 256f, rightCurve, 364f, right);
        path.lineTo(364f, LOGICAL_HEIGHT);
        path.lineTo(-4f, LOGICAL_HEIGHT);
        path.close();
        paint.setShader(new LinearGradient(0f, Math.min(left, right) - 24f, 0f, LOGICAL_HEIGHT,
                start, end, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);

        // Subtle crest rim highlight separating overlapping snowdrifts cleanly
        path.rewind();
        path.moveTo(-4f, left);
        path.cubicTo(110f, leftCurve, 256f, rightCurve, 364f, right);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.25f);
        paint.setColor(rimColor);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static void pine(Canvas canvas, Paint paint, Path path, float x, float y, float h,
                             int baseColor, int shadowColor, int snowColor, int rimColor,
                             float widthScale, int seed) {
        float trunkHalf = h * 0.026f * widthScale;
        paint.setColor(shadowColor);
        canvas.drawRect(x - trunkHalf, y - h * 0.36f, x + trunkHalf, y, paint);

        int tiers = 6;
        for (int i = 0; i < tiers; i++) {
            float tierFrac = i / (float) (tiers - 1);
            float asym = (((seed + i * 17) & 7) - 3.5f) * 0.008f * h;
            float top = y - h * (1f - 0.135f * i);
            float bottom = top + h * (0.24f + tierFrac * 0.06f);
            float half = h * (0.095f + 0.175f * tierFrac) * widthScale;
            float droop = h * (0.032f + tierFrac * 0.024f);

            // Full evergreen bough silhouette with scalloped drooping lower edge
            path.rewind();
            path.moveTo(x, top);
            path.quadTo(x - half * 0.56f, bottom - droop * 1.15f, x - half + asym, bottom - droop * 0.18f);
            path.quadTo(x - half * 0.34f, bottom + droop * 0.25f, x, bottom - droop * 0.42f);
            path.quadTo(x + half * 0.38f, bottom + droop * 0.25f, x + half + asym * 0.6f, bottom - droop * 0.22f);
            path.quadTo(x + half * 0.54f, bottom - droop * 1.10f, x, top);
            path.close();
            paint.setColor(baseColor);
            canvas.drawPath(path, paint);

            // Deep shadow across the off-key side for crisp volumetric depth
            path.rewind();
            path.moveTo(x, top);
            path.quadTo(x - half * 0.56f, bottom - droop * 1.15f, x - half + asym, bottom - droop * 0.18f);
            path.quadTo(x - half * 0.30f, bottom + droop * 0.22f, x, bottom - droop * 0.42f);
            path.close();
            paint.setColor(shadowColor);
            canvas.drawPath(path, paint);

            // Delicate snow dusting perched naturally along the upper bough crests
            path.rewind();
            path.moveTo(x, top + h * 0.014f);
            path.quadTo(x - half * 0.32f, top + (bottom - top) * 0.30f,
                    x - half * 0.62f + asym * 0.4f, top + (bottom - top) * 0.54f);
            path.quadTo(x - half * 0.24f, top + (bottom - top) * 0.34f, x + half * 0.06f, top + (bottom - top) * 0.44f);
            path.quadTo(x + half * 0.34f, top + (bottom - top) * 0.34f,
                    x + half * 0.66f + asym * 0.3f, top + (bottom - top) * 0.56f);
            path.quadTo(x + half * 0.30f, top + (bottom - top) * 0.28f, x, top + h * 0.014f);
            path.close();
            paint.setColor(snowColor);
            canvas.drawPath(path, paint);

            // Optional warm cabin-side or cool aurora-side rim grazing the lit tip
            if (rimColor != 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.0f);
                paint.setColor(rimColor);
                float sideSign = x < LOGICAL_WIDTH * 0.5f ? 1f : -1f;
                canvas.drawLine(x, top + h * 0.015f, x + sideSign * half * 0.88f, bottom - droop * 0.32f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private static void brightStar(Canvas canvas, Paint paint, Path sparkle,
                                   float x, float y, float r, int color, float sx, float sy) {
        float rx = r * sx;
        float ry = r * sy;
        // Soft radial halo tinted to match the hero star's temperature
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx * 3.8f, ry * 3.8f);
        paint.setShader(new RadialGradient(0f, 0f, 1f,
                (color & 0x00ffffff) | 0x48000000, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restore();
        paint.setShader(null);

        // Concave 4-point diffraction sparkle scaled cleanly for any aspect ratio
        float wx = rx * 0.16f;
        float wy = ry * 0.16f;
        sparkle.rewind();
        sparkle.moveTo(x, y - ry * 1.85f);
        sparkle.quadTo(x + wx * 0.38f, y - wy * 0.38f, x + rx * 1.85f, y);
        sparkle.quadTo(x + wx * 0.38f, y + wy * 0.38f, x, y + ry * 1.85f);
        sparkle.quadTo(x - wx * 0.38f, y + wy * 0.38f, x - rx * 1.85f, y);
        sparkle.quadTo(x - wx * 0.38f, y - wy * 0.38f, x, y - ry * 1.85f);
        sparkle.close();
        paint.setColor(color);
        canvas.drawPath(sparkle, paint);

        paint.setColor(0xffffffff);
        canvas.drawOval(x - rx * 0.24f, y - ry * 0.24f, x + rx * 0.24f, y + ry * 0.24f, paint);
    }

    private static void specks(Canvas canvas, Paint paint, int count, float height, int[] palette,
                               int seed, float sx, float sy, boolean clusterDiagonal) {
        for (int i = 0; i < count; i++) {
            int value = ((i + seed) * 7919) ^ (i * 1779033703);
            float x = ((value & 0xffff) % 1201) * LOGICAL_WIDTH / 1201f;
            float y = (((value >>> 16) & 0xffff) % 1009) * height / 1009f;
            if (clusterDiagonal && i % 3 == 0) {
                // Pull one third of background dust stars lightly toward the Milky Way spine
                float t = (i + 0.5f) / count;
                float bandX = 24f + t * 316f + (((value >>> 8) & 0x3f) - 31.5f) * 1.1f;
                float bandY = 18f + t * 238f + (((value >>> 14) & 0x3f) - 31.5f) * 0.85f;
                x = Math.max(2f, Math.min(LOGICAL_WIDTH - 2f, bandX));
                y = Math.max(2f, Math.min(height - 2f, bandY));
            }
            float baseR = i % 23 == 0 ? 1.52f : i % 5 == 0 ? 0.94f : 0.48f;
            float rx = baseR * sx;
            float ry = baseR * sy;
            int alpha = 42 + ((value >>> 20) & 135);
            int color = palette[(i + seed) & (palette.length - 1)];
            paint.setColor((color & 0x00ffffff) | (alpha << 24));
            canvas.drawOval(x - rx, y - ry, x + rx, y + ry, paint);
        }
    }

    private static void iceGlint(Canvas canvas, Paint paint, Path sparkle,
                                 float x, float y, float r, int color, float sx, float sy) {
        float rx = r * sx;
        float ry = r * sy;
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx * 3.1f, ry * 3.1f);
        paint.setShader(new RadialGradient(0f, 0f, 1f,
                (color & 0x00ffffff) | 0x34000000, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restore();
        paint.setShader(null);

        float wx = rx * 0.14f;
        float wy = ry * 0.14f;
        sparkle.rewind();
        sparkle.moveTo(x, y - ry * 1.9f);
        sparkle.quadTo(x + wx * 0.34f, y - wy * 0.34f, x + rx * 1.9f, y);
        sparkle.quadTo(x + wx * 0.34f, y + wy * 0.34f, x, y + ry * 1.9f);
        sparkle.quadTo(x - wx * 0.34f, y + wy * 0.34f, x - rx * 1.9f, y);
        sparkle.quadTo(x - wx * 0.34f, y - wy * 0.34f, x, y - ry * 1.9f);
        sparkle.close();
        paint.setColor((color & 0x00ffffff) | 0xba000000);
        canvas.drawPath(sparkle, paint);

        paint.setColor(0xebffffff);
        canvas.drawOval(x - rx * 0.22f, y - ry * 0.22f, x + rx * 0.22f, y + ry * 0.22f, paint);
    }

    private static void polygon(Canvas canvas, Paint paint, Path path, int color, float... xy) {
        path.rewind();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    private static void gradientPolygon(Canvas canvas, Paint paint, Path path,
                                        float topY, float bottomY, int topColor, int bottomColor,
                                        float... xy) {
        path.rewind();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        paint.setShader(new LinearGradient(0f, topY, 0f, bottomY,
                topColor, bottomColor, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private static float safeAspect(Canvas canvas) {
        int w = canvas.getWidth();
        int h = canvas.getHeight();
        if (w <= 0 || h <= 0) return 1f;
        return safeAspect((h / LOGICAL_HEIGHT) / (w / LOGICAL_WIDTH));
    }

    private static float safeAspect(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value) && value > 0f ? value : 1f;
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : value > 1f ? 1f : value;
    }

    private static int clampByte(int value) {
        return value < 0 ? 0 : value > 255 ? 255 : value;
    }
}
