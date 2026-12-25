package org.telegram.ui.Components.orbit;

import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_BLACK_HOLE;
import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_SUPER_MARS;
import static org.telegram.messenger.forkgram.MainScreenBackground.SOURCE_LIVE_SUPER_SATURN;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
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
        final Bitmap stars;
        final Paint sky = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint surface = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint rings = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF skyRect = new RectF();
        final Matrix rotation = new Matrix();
        final boolean saturn;
        final PlanetMesh planet, ring;
        final LensedDisk lens;
        final int textureWidth;

        Frame(int source) throws IOException {
            stars = texture("stars");
            sky.setAlpha(174);
            saturn = source == SOURCE_LIVE_SUPER_SATURN;
            if (source == SOURCE_LIVE_BLACK_HOLE) {
                planet = ring = null;
                Bitmap disk = texture("plasma");
                textureWidth = disk.getWidth();
                surface.setShader(new BitmapShader(disk, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP));
                try (DataInputStream data = mesh("deflection")) {
                    lens = new LensedDisk(data, textureWidth, disk.getHeight());
                }
                halo.setShader(new RadialGradient(0, 0, 8,
                        new int[]{0xff010104, 0xff020105, 0xffc27038, 0x883b1009, 0x664a1c12, 0x0042160f},
                        new float[]{0f, .322f, .325f, .331f, .46f, 1f}, Shader.TileMode.CLAMP));
            } else {
                if (!saturn && source != SOURCE_LIVE_SUPER_MARS) throw new IOException("Unknown orbital scene");
                lens = null;
                textureWidth = 0;
                planet = readPlanet(saturn ? "saturn" : "mars", surface, false);
                ring = saturn ? readPlanet("rings", rings, true) : null;
                halo.setShader(new RadialGradient(0, 0, 1.48f,
                        saturn ? new int[]{0x00364680, 0x66334670, 0x00334670}
                                : new int[]{0x00804423, 0xccffae72, 0x55cb552e, 0x00b64b2a},
                        saturn ? new float[]{0f, .65f, 1f} : new float[]{0f, .672f, .698f, 1f},
                        Shader.TileMode.CLAMP));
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
            float span = Math.max(w, h) * 1.14f;
            float dx = (w - span) * .5f - span * px * .025f;
            float dy = (h - span) * .5f - span * py * .025f;
            skyRect.set(dx, dy, dx + span, dy + span);
            canvas.drawColor(saturn ? 0xff0c1731 : 0xff130c18);
            canvas.drawBitmap(stars, null, skyRect, sky);

            float drift = (float) Math.sin(time * .21f);
            float elevation = (float) Math.sin(time * .16f);
            canvas.save();
            canvas.translate(w * .5f + side * (.025f * drift - px * .085f),
                    h * .47f + side * (.024f * elevation - py * .062f));
            canvas.rotate((saturn ? -24f : lens == null ? 14f : -12f) + px * 6f + drift * 2f);
            if (lens != null) {
                float unit = side * .071f;
                canvas.save();
                canvas.scale(unit, unit);
                canvas.drawCircle(0, 0, 8, halo);
                canvas.restore();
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
                canvas.drawCircle(0, 0, 1.48f, halo);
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

        private static void drawMesh(Canvas canvas, PlanetMesh body, Paint paint, short[] triangles, int count) {
            if (count <= 0 || triangles == null || count > triangles.length) return;
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, body.xy.length, body.xy, 0, body.uv, 0,
                    body.colors, 0, triangles, 0, count, paint);
        }
    }
}
