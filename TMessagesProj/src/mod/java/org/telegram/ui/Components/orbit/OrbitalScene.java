package org.telegram.ui.Components.orbit;

import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_BLACK_HOLE;
import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_SUPER_MARS;
import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_SUPER_SATURN;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.HashMap;

/** One instance per canvas owner. Immutable decoded maps and mesh bytes are shared across renderers. */
public final class OrbitalScene {
    private static final String DIRECTORY = "wallpapers/";
    private static final HashMap<String, WeakReference<Bitmap>> textures = new HashMap<>();
    private static final HashMap<String, Bitmap> pinnedTextures = new HashMap<>();
    private static final HashMap<String, byte[]> meshBytes = new HashMap<>();
    private static int pinnedSource = -1;

    private static synchronized Bitmap texture(String name) throws IOException {
        Bitmap pinned = pinnedTextures.get(name);
        if (pinned != null && !pinned.isRecycled()) return pinned;
        WeakReference<Bitmap> ref = textures.get(name);
        Bitmap bitmap = ref == null ? null : ref.get();
        if (bitmap == null || bitmap.isRecycled()) {
            if (ApplicationLoader.applicationContext == null) throw new IOException("Missing application context");
            try (InputStream input = ApplicationLoader.applicationContext.getAssets().open(DIRECTORY + name + ".webp")) {
                bitmap = BitmapFactory.decodeStream(input);
            }
            if (bitmap == null) throw new IOException("Missing wallpaper map " + name);
            bitmap.setDensity(Bitmap.DENSITY_NONE);
            textures.put(name, new WeakReference<>(bitmap));
        }
        return bitmap;
    }

    private static synchronized void pinSourceTextures(int source) {
        if (pinnedSource == source) return;
        pinnedSource = source;
        pinnedTextures.clear();
        String[] names = source == SOURCE_LIVE_BLACK_HOLE ? new String[]{"stars", "plasma"}
                : source == SOURCE_LIVE_SUPER_SATURN ? new String[]{"stars", "saturn", "rings"}
                : source == SOURCE_LIVE_SUPER_MARS ? new String[]{"stars", "mars"} : new String[0];
        for (String name : names) {
            WeakReference<Bitmap> ref = textures.get(name);
            Bitmap bmp = ref == null ? null : ref.get();
            if (bmp != null && !bmp.isRecycled()) pinnedTextures.put(name, bmp);
        }
    }

    private static synchronized DataInputStream mesh(String name) throws IOException {
        byte[] cached = meshBytes.get(name);
        if (cached == null) {
            if (ApplicationLoader.applicationContext == null) throw new IOException("Missing application context");
            try (InputStream input = new BufferedInputStream(
                    ApplicationLoader.applicationContext.getAssets().open(DIRECTORY + name + ".mesh"));
                 ByteArrayOutputStream out = new ByteArrayOutputStream(32768)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = input.read(buf)) != -1) out.write(buf, 0, n);
                cached = out.toByteArray();
            }
            meshBytes.put(name, cached);
        }
        return new DataInputStream(new ByteArrayInputStream(cached));
    }

    private volatile int requested = -1;
    private volatile int generation;
    private volatile Frame frame;
    private final Paint copy = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF output = new RectF();
    private Bitmap buffer;
    private Canvas software;

    public void release() {
        generation++;
        requested = -1;
        frame = null;
        software = null;
        buffer = null;
    }

    public void prepare(int source, Runnable invalidate) {
        if (requested == source) return;
        requested = source;
        final int request = ++generation;
        Utilities.globalQueue.postRunnable(() -> {
            if (request != generation) return;
            Frame next = load(source);
            if (next != null) pinSourceTextures(source);
            AndroidUtilities.runOnUIThread(() -> {
                if (request == generation) {
                    frame = next;
                    if (invalidate != null) invalidate.run();
                }
            });
        });
    }

    /** For a worker-owned scene only. Keep the mutable mesh on that same worker. */
    public void prepareOnWorker(int source) {
        if (requested == source) return;
        requested = source;
        frame = load(source);
        if (frame != null) pinSourceTextures(source);
    }

    private static Frame load(int source) {
        try {
            return new Frame(source);
        } catch (IOException e) {
            FileLog.e(e);
            return null;
        }
    }

    /** Used by the preview grid and cached backdrop, always on the background queue. */
    public static Bitmap still(int source, int w, int h) {
        int safeW = Math.max(1, w);
        int safeH = Math.max(1, h);
        Frame scene = load(source);
        Bitmap bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888);
        if (scene != null) scene.draw(new Canvas(bitmap), safeW, safeH, 0, 0, 0);
        else bitmap.eraseColor(0xff0a1020);
        return bitmap;
    }

    public void draw(Canvas canvas, int w, int h, int source, float time, float px, float py) {
        if (canvas == null || w <= 0 || h <= 0) return;
        prepare(source, null);
        Frame current = frame;
        if (current == null) {
            canvas.drawColor(0xff060914);
            return;
        }
        // Android 6–9 HWUI cannot draw textured vertices. Render the very same
        // geometry to a bounded software surface on those versions.
        if (Build.VERSION.SDK_INT < 29 && canvas.isHardwareAccelerated()) {
            float ratio = Math.min(1f, 960f / Math.max(w, h));
            int bw = Math.max(1, Math.round(w * ratio)), bh = Math.max(1, Math.round(h * ratio));
            if (buffer == null || buffer.getWidth() != bw || buffer.getHeight() != bh) {
                buffer = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                software = new Canvas(buffer);
            }
            current.draw(software, bw, bh, time, px, py);
            output.set(0, 0, w, h);
            canvas.drawBitmap(buffer, null, output, copy);
        } else {
            current.draw(canvas, w, h, time, px, py);
        }
    }

    private static final class Frame {
        private static final int HERO_STARS = 44;
        private static final int BAND_STARS = 72;
        private static final int[] STAR_COLORS = {
                0xffdceaff, // blue-white
                0xffffffff, // pure white
                0xfffef3dc, // warm cream
                0xffffe0b5, // soft gold
                0xffb8d8ff, // ice blue
        };

        final Bitmap stars;
        final Paint backdrop = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint galacticBand = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint galacticCore = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint sky = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint surface = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint rings = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint secondaryGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint photonRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF skyRect = new RectF();
        final Matrix rotation = new Matrix();
        final boolean saturn;
        final float bandAngle;
        final PlanetMesh planet, ring;
        final LensedDisk lens;
        final int textureWidth;

        // Deterministic dense star cluster aligned along the diagonal galactic plane.
        final float[] bandAlong = new float[BAND_STARS];
        final float[] bandAcross = new float[BAND_STARS];
        final float[] bandStarSize = new float[BAND_STARS];
        final float[] bandStarSpeed = new float[BAND_STARS];
        final float[] bandStarPhase = new float[BAND_STARS];
        final int[] bandStarAlpha = new int[BAND_STARS];
        final int[] bandStarColor = new int[BAND_STARS];

        // Deterministic foreground parallax star layer with staggered twinkle phases.
        final float[] starX = new float[HERO_STARS];
        final float[] starY = new float[HERO_STARS];
        final float[] starSize = new float[HERO_STARS];
        final float[] starSpeed = new float[HERO_STARS];
        final float[] starPhase = new float[HERO_STARS];
        final int[] starColor = new int[HERO_STARS];

        Frame(int source) throws IOException {
            stars = texture("stars");
            sky.setAlpha(196);
            starPaint.setStrokeCap(Paint.Cap.ROUND);
            saturn = source == SOURCE_LIVE_SUPER_SATURN;
            bandAngle = source == SOURCE_LIVE_BLACK_HOLE ? 34f : saturn ? 36f : -32f;

            int seed = source == SOURCE_LIVE_BLACK_HOLE ? 0x19C4A3
                    : saturn ? 0x42B781 : 0x7E3D59;
            int bandSeed = seed ^ 0x5A3C91;
            for (int i = 0; i < BAND_STARS; i++) {
                bandSeed = bandSeed * 1103515245 + 12345;
                bandAlong[i] = (((bandSeed >>> 16) & 0x7FFF) / 32767f) * 2f - 1f;
                // Sum of 3 uniforms yields a natural bell-curve scatter concentrated along the galactic plane.
                bandSeed = bandSeed * 1103515245 + 12345;
                float g1 = ((bandSeed >>> 16) & 0x7FFF) / 32767f;
                bandSeed = bandSeed * 1103515245 + 12345;
                float g2 = ((bandSeed >>> 16) & 0x7FFF) / 32767f;
                bandSeed = bandSeed * 1103515245 + 12345;
                float g3 = ((bandSeed >>> 16) & 0x7FFF) / 32767f;
                float across = (g1 + g2 + g3 - 1.5f) * 0.62f;
                // Part stars slightly away from the central dust-rift spine so the twin ridges read clearly.
                if (Math.abs(across) < 0.08f) {
                    across += (i % 2 == 0 ? 0.11f : -0.11f);
                }
                bandAcross[i] = across;
                bandSeed = bandSeed * 1103515245 + 12345;
                float us = ((bandSeed >>> 16) & 0x7FFF) / 32767f;
                bandStarSize[i] = 0.36f + us * 0.48f;
                bandStarSpeed[i] = 0.50f + us * 0.90f;
                bandStarPhase[i] = i * 1.9371f;
                bandStarAlpha[i] = 74 + Math.round(us * 96f);
                bandStarColor[i] = STAR_COLORS[(i + (source == SOURCE_LIVE_BLACK_HOLE ? 2 : 0)) % STAR_COLORS.length];
            }
            for (int i = 0; i < HERO_STARS; i++) {
                seed = seed * 1103515245 + 12345;
                starX[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
                seed = seed * 1103515245 + 12345;
                starY[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
                seed = seed * 1103515245 + 12345;
                float u = ((seed >>> 16) & 0x7FFF) / 32767f;
                starSize[i] = i < 4 ? 1.55f + u * 0.65f
                        : i < 14 ? 0.95f + u * 0.55f
                        : 0.45f + u * 0.45f;
                starSpeed[i] = 0.7f + u * 1.45f;
                starPhase[i] = i * 2.39996f;
                starColor[i] = STAR_COLORS[i % STAR_COLORS.length];
            }

            if (source == SOURCE_LIVE_BLACK_HOLE) {
                planet = ring = null;
                Bitmap disk = texture("plasma");
                textureWidth = disk.getWidth();
                surface.setShader(new BitmapShader(disk, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP));
                try (DataInputStream data = mesh("deflection")) {
                    lens = new LensedDisk(data, textureWidth, disk.getHeight());
                }
                backdrop.setShader(new RadialGradient(0f, 0f, 1f,
                        new int[]{0xff1c1011, 0xff110b13, 0xff06060b},
                        new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
                galacticBand.setShader(new LinearGradient(-1f, 0f, 1f, 0f,
                        new int[]{0x00160b10, 0x164a282c, 0x328a4f42, 0x1426141a, 0x24623c42, 0x10281924, 0x00100810},
                        new float[]{0f, 0.22f, 0.39f, 0.50f, 0.62f, 0.80f, 1f}, Shader.TileMode.CLAMP));
                galacticCore.setShader(new RadialGradient(0f, 0f, 1f,
                        new int[]{0x28b87852, 0x12663c38, 0x00000000},
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                halo.setShader(new RadialGradient(0, 0, 10.5f,
                        new int[]{
                                0xff000002,
                                0xff010104,
                                0xffffe6aa,
                                0xffe27f34,
                                0xa070240f,
                                0x58471811,
                                0x242b0e0a,
                                0x00180706
                        },
                        new float[]{0f, .242f, .248f, .254f, .278f, .390f, .629f, 1f},
                        Shader.TileMode.CLAMP));
                // Subtle Doppler-aligned approaching-side coronal bloom (foreground wing at x < 0).
                secondaryGlow.setShader(new RadialGradient(0f, 0f, 6.2f,
                        new int[]{0x56ffe2a8, 0x2ae88b3a, 0x0d6b2612, 0x00000000},
                        new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
                photonRing.setStyle(Paint.Style.STROKE);
            } else {
                if (!saturn && source != SOURCE_LIVE_SUPER_MARS) throw new IOException("Unknown orbital scene");
                lens = null;
                textureWidth = 0;
                planet = readPlanet(saturn ? "saturn" : "mars", surface, false);
                ring = saturn ? readPlanet("rings", rings, true) : null;
                backdrop.setShader(new RadialGradient(0f, 0f, 1f,
                        saturn ? new int[]{0xff15264c, 0xff0b152c, 0xff050914}
                                : new int[]{0xff28131d, 0xff150b16, 0xff08050b},
                        new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
                galacticBand.setShader(new LinearGradient(-1f, 0f, 1f, 0f,
                        saturn ? new int[]{0x000c1830, 0x16294a84, 0x345282c8, 0x141b3058, 0x28406ca8, 0x1226406d, 0x000a1428}
                                : new int[]{0x00140a12, 0x154c243a, 0x30864258, 0x13281420, 0x24623650, 0x1026182c, 0x000e0812},
                        new float[]{0f, 0.22f, 0.39f, 0.50f, 0.62f, 0.80f, 1f}, Shader.TileMode.CLAMP));
                galacticCore.setShader(new RadialGradient(0f, 0f, 1f,
                        saturn ? new int[]{0x2c8bb8f0, 0x144e78b8, 0x00000000}
                                : new int[]{0x26ad5e62, 0x125a2f44, 0x00000000},
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                halo.setShader(new RadialGradient(0, 0, 1.72f,
                        saturn ? new int[]{0x00243766, 0x5e7c9cd8, 0x705671aa, 0x2e2e4472, 0x001c2b4f}
                                : new int[]{0x007c3c1e, 0xd8ffbb7e, 0x6cd45d31, 0x2e8e2e1d, 0x00521a12},
                        saturn ? new float[]{0f, .572f, .605f, .74f, 1f}
                                : new float[]{0f, .580f, .608f, .75f, 1f},
                        Shader.TileMode.CLAMP));
                // Sunward limb scattering bloom aligned with light vector (-0.88, -0.41).
                secondaryGlow.setShader(new RadialGradient(0f, 0f, 1.48f,
                        saturn ? new int[]{0x42fff0cf, 0x289bbcf0, 0x0e4664a0, 0x00000000}
                                : new int[]{0x58ffd2a0, 0x2ee0703a, 0x107a2c1c, 0x00000000},
                        new float[]{0f, 0.56f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            }
        }

        private static PlanetMesh readPlanet(String name, Paint paint, boolean rings) throws IOException {
            Bitmap map = texture(name);
            paint.setShader(new BitmapShader(map, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            try (DataInputStream data = mesh(name)) {
                return new PlanetMesh(data, map.getWidth(), map.getHeight(), rings);
            }
        }

        void draw(Canvas canvas, int w, int h, float time, float px, float py) {
            if ((Float.isNaN(time) || Float.isInfinite(time))) time = 0f;
            if ((Float.isNaN(px) || Float.isInfinite(px))) px = 0f;
            if ((Float.isNaN(py) || Float.isInfinite(py))) py = 0f;
            float side = Math.min(w, h);
            float maxDim = Math.max(w, h);
            float span = maxDim * 1.16f;
            float dx = (w - span) * .5f - span * px * .022f;
            float dy = (h - span) * .5f - span * py * .022f;

            // Deep space nebula backdrop gradient instead of a flat solid color.
            canvas.save();
            canvas.translate(w * (.5f - px * .04f), h * (.46f - py * .03f));
            canvas.scale(maxDim * .88f, maxDim * .88f);
            canvas.drawCircle(0f, 0f, 1f, backdrop);
            canvas.restore();

            skyRect.set(dx, dy, dx + span, dy + span);
            canvas.drawBitmap(stars, null, skyRect, sky);
            // Layered above opaque stars.webp (alpha 196) and behind foreground hero stars for crisp 3D depth.
            drawGalacticBand(canvas, w, h, side, maxDim, time, px, py);
            drawHeroStars(canvas, w, h, side, time, px, py);

            float drift = (float) Math.sin(time * .21f);
            float elevation = (float) Math.sin(time * .16f);
            canvas.save();
            canvas.translate(w * .5f + side * (.025f * drift - px * .085f),
                    h * .47f + side * (.024f * elevation - py * .062f));
            canvas.rotate((saturn ? -24f : lens == null ? 14f : -12f) + px * 6f + drift * 2f);
            if (lens != null) {
                float unit = side * .071f;
                float breath = 0.5f + 0.5f * (float) Math.sin(time * 0.85f);
                float pulse = 0.86f + 0.14f * breath;
                canvas.save();
                canvas.scale(unit, unit);
                halo.setAlpha(Math.round(255f * pulse));
                canvas.drawCircle(0, 0, 10.5f, halo);
                canvas.translate(-3.1f, 0f);
                secondaryGlow.setAlpha(Math.round(255f * (0.74f + 0.26f * breath)));
                canvas.drawCircle(0, 0, 6.2f, secondaryGlow);
                canvas.restore();

                // Crisp Einstein photon ring behind foreground stream.
                photonRing.setStrokeWidth(Math.max(1f, unit * 0.065f));
                photonRing.setColor(((Math.round(135f * pulse)) << 24) | 0xffe8b4);
                canvas.drawCircle(0f, 0f, unit * 2.60f, photonRing);

                lens.project(.39f + elevation * .16f + .38f * py, unit);
                rotation.setTranslate(((time * .043f + px * .12f) % 1f) * textureWidth, 0);
                surface.getShader().setLocalMatrix(rotation);
                canvas.drawVertices(Canvas.VertexMode.TRIANGLES, lens.xy.length, lens.xy, 0, lens.uv, 0,
                        lens.colors, 0, lens.indices, 0, lens.indices.length, surface);
            } else {
                float radius = side * (saturn ? .218f : .363f);
                float tilt = (saturn ? .34f : .12f) + .05f * elevation + .12f * py;
                canvas.save();
                canvas.scale(radius, radius);
                // Sunward atmospheric scattering crescent bloom behind the globe.
                canvas.save();
                canvas.translate(-0.24f, -0.11f);
                canvas.drawCircle(0f, 0f, 1.48f, secondaryGlow);
                canvas.restore();
                // Scale Saturn's tight Rayleigh rim oblate to match its 0.902 polar ratio.
                if (saturn) canvas.scale(1f, 0.92f);
                canvas.drawCircle(0, 0, 1.72f, halo);
                canvas.restore();
                if (saturn) {
                    ring.project(0, tilt, radius, true);
                    drawMesh(canvas, ring, rings, ring.back, ring.backCount);
                }
                planet.project(.74f + time * .092f + .58f * px, tilt, radius, saturn);
                drawMesh(canvas, planet, surface, planet.front, planet.frontCount);
                if (saturn) drawMesh(canvas, ring, rings, ring.front, ring.frontCount);
            }
            canvas.restore();
        }

        private void drawGalacticBand(Canvas canvas, int w, int h, float side, float maxDim,
                                      float time, float px, float py) {
            float rotDeg = bandAngle + px * 1.6f;
            canvas.save();
            canvas.translate(w * (0.5f - px * 0.014f), h * (0.48f - py * 0.014f));
            canvas.rotate(rotDeg);
            canvas.save();
            canvas.scale(side * 0.56f, maxDim * 0.88f);
            canvas.drawRect(-1f, -1f, 1f, 1f, galacticBand);
            canvas.restore();
            canvas.save();
            canvas.translate(0f, -maxDim * (lens != null ? 0.24f : saturn ? 0.26f : 0.25f));
            canvas.scale(side * 0.54f, maxDim * 0.42f);
            canvas.drawCircle(0f, 0f, 1f, galacticCore);
            canvas.restore();
            canvas.restore();

            // Project fine band stars in screen space so they remain crisp circles along the band on any aspect ratio.
            float bandRad = (float) Math.toRadians(rotDeg);
            float cosB = (float) Math.cos(bandRad);
            float sinB = (float) Math.sin(bandRad);
            float cx = w * (0.5f - px * 0.020f);
            float cy = h * (0.48f - py * 0.020f);
            float alongSpan = maxDim * 0.66f;
            float acrossSpan = side * 0.42f;
            float unit = Math.max(1f, side / 360f);
            for (int i = 0; i < BAND_STARS; i++) {
                float lx = bandAcross[i] * acrossSpan;
                float ly = bandAlong[i] * alongSpan;
                float sx = cx + lx * cosB - ly * sinB;
                float sy = cy + lx * sinB + ly * cosB;
                if (sx < -4f || sx > w + 4f || sy < -4f || sy > h + 4f) continue;
                float shimmer = 0.72f + 0.28f * (float) Math.sin(time * bandStarSpeed[i] + bandStarPhase[i]);
                int alpha = Math.max(0, Math.min(255, Math.round(bandStarAlpha[i] * shimmer)));
                starPaint.setColor((alpha << 24) | (bandStarColor[i] & 0x00ffffff));
                canvas.drawCircle(sx, sy, bandStarSize[i] * unit, starPaint);
            }
        }

        private void drawHeroStars(Canvas canvas, int w, int h, float side, float time, float px, float py) {
            float unit = Math.max(1f, side / 360f);
            float shiftX = -px * 0.048f;
            float shiftY = -py * 0.048f;
            for (int i = 0; i < HERO_STARS; i++) {
                float nx = (starX[i] + shiftX * (0.6f + 0.4f * (starSize[i] / 2.2f))) % 1f;
                if (nx < 0f) nx += 1f;
                float ny = (starY[i] + shiftY * (0.6f + 0.4f * (starSize[i] / 2.2f))) % 1f;
                if (ny < 0f) ny += 1f;
                float sx = nx * w;
                float sy = ny * h;
                float twinkle = 0.66f + 0.34f * (float) Math.sin(time * starSpeed[i] + starPhase[i]);
                float r = starSize[i] * unit;
                int rgb = starColor[i] & 0x00ffffff;
                if (i < 14) {
                    int haloAlpha = Math.max(0, Math.min(255, Math.round((i < 4 ? 54 : 32) * twinkle)));
                    starPaint.setColor((haloAlpha << 24) | rgb);
                    canvas.drawCircle(sx, sy, r * (i < 4 ? 3.2f : 2.3f), starPaint);
                }
                int coreAlpha = Math.max(0, Math.min(255, Math.round((i < 4 ? 232 : 178) * twinkle)));
                starPaint.setColor((coreAlpha << 24) | rgb);
                canvas.drawCircle(sx, sy, r, starPaint);
                if (i < 4 && twinkle > 0.72f) {
                    float glint = Math.min(1f, (twinkle - 0.72f) / 0.28f);
                    float arm = r * (2.2f + 1.8f * glint);
                    int glintAlpha = Math.max(0, Math.min(255, Math.round(138f * glint)));
                    starPaint.setStrokeWidth(Math.max(0.75f, r * 0.42f));
                    starPaint.setColor((glintAlpha << 24) | rgb);
                    canvas.drawLine(sx - arm, sy, sx + arm, sy, starPaint);
                    canvas.drawLine(sx, sy - arm, sx, sy + arm, starPaint);
                }
            }
        }

        private static void drawMesh(Canvas canvas, PlanetMesh body, Paint paint, short[] triangles, int count) {
            if (count <= 0 || triangles == null || count > triangles.length) return;
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, body.xy.length, body.xy, 0, body.uv, 0,
                    body.colors, 0, triangles, 0, count, paint);
        }
    }
}
