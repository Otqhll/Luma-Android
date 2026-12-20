package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.MainScreenBackground;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.HashMap;

/**
 * Live 3D winter scenes backed by photorealistic rendered assets plus multi-plane
 * parallax falling snow that catches warm lantern / lighthouse light in real time.
 * Zero per-frame allocations inside draw().
 */
public final class Winter3DScene {
    private static final String ASSET_LANTERN = "wallpapers/winter_lantern_3d.jpg";
    private static final String ASSET_GLOBE = "wallpapers/winter_globe_3d.jpg";

    // Exact normalized coordinates inside the 756x1344 3D renders.
    private static final float LANTERN_BULB_U = 0.790f;
    private static final float LANTERN_BULB_V = 0.445f;

    private static final float GLOBE_CENTER_U = 0.500f;
    private static final float GLOBE_CENTER_V = 0.656f;
    private static final float GLOBE_RADIUS_U = 0.268f;
    private static final float GLOBE_BEACON_U = 0.448f;
    private static final float GLOBE_BEACON_V = 0.625f;

    private static final float OVERSCAN_EXTRA = 0.025f;

    // Snow pools (zero allocation per frame)
    private static final int FAR_COUNT = 30;
    private static final int MID_COUNT = 26;
    private static final int NEAR_COUNT = 9;
    private static final int GLOBE_SNOW_COUNT = 44;
    private static final int GLOBE_AMBIENT_COUNT = 16;

    private static final int COOL_CORE = 0xFFF4FAFF;
    private static final int COOL_HALO = 0xFFAEE0FF;
    private static final int WARM_CORE = 0xFFFFF3CF;
    private static final int WARM_HALO = 0xFFFFCB70;

    private static final HashMap<String, WeakReference<Bitmap>> CACHE = new HashMap<>();

    private static synchronized Bitmap loadTexture(String path) throws IOException {
        WeakReference<Bitmap> ref = CACHE.get(path);
        Bitmap bmp = ref == null ? null : ref.get();
        if (bmp != null && !bmp.isRecycled()) {
            return bmp;
        }
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open(path)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bmp == null) {
            throw new IOException("Missing 3D winter texture: " + path);
        }
        bmp.setDensity(Bitmap.DENSITY_NONE);
        CACHE.put(path, new WeakReference<>(bmp));
        return bmp;
    }

    private static String assetFor(int source) {
        return source == MainScreenBackground.SOURCE_LIVE_WINTER_GLOBE ? ASSET_GLOBE : ASSET_LANTERN;
    }

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint flakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crystalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bokehPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint warmGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coolGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lampHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();
    private final Path globeClip = new Path();

    // Deterministic snow particle arrays
    private final float[] farX = new float[FAR_COUNT], farY = new float[FAR_COUNT], farSpeed = new float[FAR_COUNT], farPhase = new float[FAR_COUNT], farSize = new float[FAR_COUNT];
    private final float[] midX = new float[MID_COUNT], midY = new float[MID_COUNT], midSpeed = new float[MID_COUNT], midPhase = new float[MID_COUNT], midSize = new float[MID_COUNT];
    private final float[] nearX = new float[NEAR_COUNT], nearY = new float[NEAR_COUNT], nearSpeed = new float[NEAR_COUNT], nearPhase = new float[NEAR_COUNT], nearSize = new float[NEAR_COUNT];
    private final float[] globeX = new float[GLOBE_SNOW_COUNT], globeY = new float[GLOBE_SNOW_COUNT], globeSpeed = new float[GLOBE_SNOW_COUNT], globePhase = new float[GLOBE_SNOW_COUNT], globeSize = new float[GLOBE_SNOW_COUNT];
    private final float[] ambX = new float[GLOBE_AMBIENT_COUNT], ambY = new float[GLOBE_AMBIENT_COUNT], ambSpeed = new float[GLOBE_AMBIENT_COUNT], ambPhase = new float[GLOBE_AMBIENT_COUNT], ambSize = new float[GLOBE_AMBIENT_COUNT];

    private volatile int requested = -1;
    private volatile int generation;
    private Bitmap activeBitmap;
    private int activeSource = -1;

    public Winter3DScene() {
        crystalPaint.setStyle(Paint.Style.STROKE);
        crystalPaint.setStrokeCap(Paint.Cap.ROUND);

        // Unit radial shaders scaled via canvas transform for zero per-frame allocations
        bokehPaint.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{0x99F2F8FF, 0x44CBE8FF, 0x00CBE8FF},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        coolGlowPaint.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFDDF0FF, 0x55AEE0FF, 0x00AEE0FF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        warmGlowPaint.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFFFF2C8, 0x66FFD278, 0x00FFBE5A},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        lampHaloPaint.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{0x42FFD98E, 0x1BFFB858, 0x00FF9F38},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));

        seedLayer(farX, farY, farSpeed, farPhase, farSize, 0.018f, 0.032f, 0.65f, 1.15f, 101);
        seedLayer(midX, midY, midSpeed, midPhase, midSize, 0.034f, 0.056f, 1.25f, 2.0f, 227);
        seedLayer(nearX, nearY, nearSpeed, nearPhase, nearSize, 0.064f, 0.098f, 2.6f, 4.2f, 389);
        seedLayer(globeX, globeY, globeSpeed, globePhase, globeSize, 0.052f, 0.105f, 0.82f, 1.72f, 521);
        seedLayer(ambX, ambY, ambSpeed, ambPhase, ambSize, 0.016f, 0.028f, 0.62f, 1.05f, 683);
    }

    private static void seedLayer(float[] xs, float[] ys, float[] speeds, float[] phases, float[] sizes,
                                  float minSp, float maxSp, float minSz, float maxSz, int seed) {
        int s = seed * 0x45D9F3B;
        for (int i = 0; i < xs.length; i++) {
            s = s * 1103515245 + 12345;
            xs[i] = ((s >>> 16) & 0x7FFF) / 32767f;
            s = s * 1103515245 + 12345;
            ys[i] = ((s >>> 16) & 0x7FFF) / 32767f;
            s = s * 1103515245 + 12345;
            float spT = ((s >>> 16) & 0x7FFF) / 32767f;
            speeds[i] = minSp + (maxSp - minSp) * spT;
            s = s * 1103515245 + 12345;
            phases[i] = (((s >>> 16) & 0x7FFF) / 32767f) * 6.283185f;
            s = s * 1103515245 + 12345;
            float szT = ((s >>> 16) & 0x7FFF) / 32767f;
            sizes[i] = minSz + (maxSz - minSz) * szT;
        }
    }

    public void release() {
        generation++;
        requested = -1;
        activeSource = -1;
        activeBitmap = null;
    }

    public void prepare(int source, Runnable invalidate) {
        if (requested == source && activeBitmap != null && !activeBitmap.isRecycled()) return;
        if (requested == source) return;
        requested = source;
        final int request = ++generation;
        final String asset = assetFor(source);
        Utilities.globalQueue.postRunnable(() -> {
            if (request != generation) return;
            Bitmap loaded = safeLoad(asset);
            AndroidUtilities.runOnUIThread(() -> {
                if (request == generation) {
                    activeBitmap = loaded;
                    activeSource = source;
                    if (invalidate != null) invalidate.run();
                }
            });
        });
    }

    public void prepareOnWorker(int source) {
        if (requested == source && activeBitmap != null && !activeBitmap.isRecycled()) return;
        requested = source;
        activeSource = source;
        activeBitmap = safeLoad(assetFor(source));
    }

    private static Bitmap safeLoad(String asset) {
        try {
            return loadTexture(asset);
        } catch (IOException e) {
            FileLog.e(e);
            return null;
        }
    }

    public static Bitmap still(int source, int w, int h) {
        Bitmap out = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Winter3DScene scene = new Winter3DScene();
        scene.prepareOnWorker(source);
        scene.draw(canvas, w, h, source, 1.4f, 0f, 0f);
        return out;
    }

    public void draw(Canvas canvas, int w, int h, int source, float timeSec, float px, float py) {
        if (w <= 0 || h <= 0) return;
        if (activeSource != source || activeBitmap == null || activeBitmap.isRecycled()) {
            prepare(source, null);
            canvas.drawColor(0xFF070D19);
            return;
        }
        final int bw = activeBitmap.getWidth();
        final int bh = activeBitmap.getHeight();
        float clampedPx = Math.max(-1f, Math.min(1f, px));
        float clampedPy = Math.max(-1f, Math.min(1f, py));
        boolean globe = source == MainScreenBackground.SOURCE_LIVE_WINTER_GLOBE;
        float fill = Math.max(w / (float) bw, h / (float) bh) * (1f + 2f * OVERSCAN_EXTRA);
        float drawW = bw * fill;
        float drawH = bh * fill;
        // Slightly bias tall portrait crops right on Lantern so the glowing bulb stays clear of the bezel.
        float excessW = Math.max(0f, drawW - w);
        float biasX = globe ? 0f : -Math.min(excessW * 0.22f, w * 0.045f);
        float left = (w - drawW) * 0.5f + biasX - w * OVERSCAN_EXTRA * clampedPx;
        float top = (h - drawH) * 0.5f - h * OVERSCAN_EXTRA * clampedPy;
        srcRect.set(0, 0, bw, bh);
        dstRect.set(left, top, left + drawW, top + drawH);
        canvas.drawBitmap(activeBitmap, srcRect, dstRect, bmpPaint);

        float unit = Math.max(0.75f, Math.min(w, h) / 360f);
        float wind = (float) Math.sin(timeSec * 0.34f) * 0.018f;

        if (globe) {
            drawGlobeScene(canvas, w, h, timeSec, clampedPx, clampedPy, wind, unit);
        } else {
            drawLanternScene(canvas, w, h, timeSec, clampedPx, clampedPy, wind, unit);
        }
    }

    private void drawLanternScene(Canvas canvas, int w, int h, float t, float px, float py, float wind, float unit) {
        float bulbX = dstRect.left + dstRect.width() * LANTERN_BULB_U;
        float bulbY = dstRect.top + dstRect.height() * LANTERN_BULB_V;
        float lightRadius = dstRect.width() * 0.30f;

        // Gentle breathing tungsten lantern halo
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * 1.45f) + 0.04f * (float) Math.sin(t * 3.7f);
        drawScaledShader(canvas, lampHaloPaint, bulbX, bulbY, lightRadius * (0.82f + 0.10f * pulse), Math.round(255f * pulse));

        // 1. Far misty snow plane (0.38x parallax)
        drawSnowPlane(canvas, w, h, t, px, py, wind * 0.55f, 0.38f, unit,
                farX, farY, farSpeed, farPhase, farSize, 0.52f, bulbX, bulbY, lightRadius, false, false);

        // 2. Mid crystalline snow plane (1.0x parallax, subtle rotating 6-ray crystals on every 4th flake)
        drawSnowPlane(canvas, w, h, t, px, py, wind, 1.0f, unit,
                midX, midY, midSpeed, midPhase, midSize, 0.84f, bulbX, bulbY, lightRadius, true, false);

        // 3. Near soft-focus bokeh plane (1.65x parallax)
        drawSnowPlane(canvas, w, h, t, px, py, wind * 1.45f, 1.65f, unit,
                nearX, nearY, nearSpeed, nearPhase, nearSize, 0.30f, bulbX, bulbY, lightRadius, false, true);
    }

    private void drawGlobeScene(Canvas canvas, int w, int h, float t, float px, float py, float wind, float unit) {
        float sphereCx = dstRect.left + dstRect.width() * GLOBE_CENTER_U;
        float sphereCy = dstRect.top + dstRect.height() * GLOBE_CENTER_V;
        float sphereR = dstRect.width() * GLOBE_RADIUS_U;
        float beaconX = dstRect.left + dstRect.width() * GLOBE_BEACON_U;
        float beaconY = dstRect.top + dstRect.height() * GLOBE_BEACON_V;

        // Subtle warm pulse on the miniature lighthouse beacon
        float pulse = 0.82f + 0.18f * (float) Math.sin(t * 1.25f);
        drawScaledShader(canvas, lampHaloPaint, beaconX, beaconY, sphereR * 0.42f, Math.round(215f * pulse));

        // 1. Clipped swirling snow INSIDE the optical-glass sphere
        globeClip.rewind();
        globeClip.addCircle(sphereCx, sphereCy, sphereR * 0.96f, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(globeClip);
        float box = sphereR * 2.0f;
        float originX = sphereCx - sphereR;
        float originY = sphereCy - sphereR;
        for (int i = 0; i < GLOBE_SNOW_COUNT; i++) {
            float fy = (globeY[i] + t * globeSpeed[i]) % 1f;
            float swirl = (float) Math.sin(t * (0.55f + (i % 4) * 0.12f) + globePhase[i]) * 0.09f
                    + (float) Math.cos(t * 0.28f + fy * 3.1f) * 0.035f;
            float fx = wrap01(globeX[i] + swirl + px * 0.035f * (i % 3 == 0 ? 1.5f : 0.7f));
            float x = originX + fx * box;
            float y = originY + fy * box;
            float dx = x - beaconX;
            float dy = y - beaconY;
            // Warm golden illumination inside the right-ward lighthouse beam cone
            float beamWarm = 0f;
            if (dx > -sphereR * 0.12f && dx < sphereR * 0.85f) {
                float distFactor = 1f - Math.max(0f, dx) / (sphereR * 0.85f);
                float coneHalfH = sphereR * 0.09f + Math.max(0f, dx) * 0.30f;
                float vert = 1f - Math.abs(dy) / Math.max(1f, coneHalfH);
                if (vert > 0f) beamWarm = Math.min(1f, distFactor * vert * 1.4f);
            }
            float twinkle = 0.70f + 0.30f * (float) Math.sin(t * (1.7f + (i % 5) * 0.35f) + globePhase[i]);
            float r = globeSize[i] * unit * 0.92f;
            float edgeFade = 1f - Math.max(0f, (float) Math.hypot(x - sphereCx, y - sphereCy) / sphereR - 0.72f) / 0.26f;
            float aMul = Math.max(0f, Math.min(1f, edgeFade)) * twinkle;
            if (aMul <= 0.02f) continue;

            drawScaledShader(canvas, beamWarm > 0.2f ? warmGlowPaint : coolGlowPaint,
                    x, y, r * 2.15f, Math.round((92 + 68 * beamWarm) * aMul));
            int coreCol = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(COOL_CORE, WARM_CORE, beamWarm),
                    Math.round((165 + 85 * beamWarm) * aMul));
            if (i % 9 == 0 && r >= 1.25f * unit) {
                drawCrystal(canvas, x, y, r * 1.65f, t * (i % 18 == 0 ? 0.38f : -0.34f) + globePhase[i], coreCol);
            } else {
                flakePaint.setColor(coreCol);
                canvas.drawCircle(x, y, r * 0.80f, flakePaint);
            }
        }
        canvas.restoreToCount(save);

        // 2. Whisper-soft sparse distant flakes in the dark navy studio backdrop
        drawSnowPlane(canvas, w, h, t, px, py, wind * 0.4f, 0.35f, unit,
                ambX, ambY, ambSpeed, ambPhase, ambSize, 0.42f, beaconX, beaconY, sphereR * 0.55f, false, false);
    }

    private void drawSnowPlane(Canvas canvas, int w, int h, float t, float px, float py, float wind,
                               float depthMul, float unit, float[] xs, float[] ys, float[] speeds,
                               float[] phases, float[] sizes, float maxAlpha, float lightX, float lightY,
                               float lightRadius, boolean allowCrystals, boolean bokeh) {
        float pad = 12f * unit;
        float spanW = w + pad * 2f;
        float spanH = h + pad * 2f;
        float invLightR = lightRadius > 1f ? 1f / lightRadius : 0f;

        for (int i = 0; i < xs.length; i++) {
            float sway = (float) Math.sin(t * (0.48f + (i % 5) * 0.11f) + phases[i]) * (0.018f * depthMul);
            float drift = t * (wind + (bokeh ? 0.014f : 0.004f));
            float nx = wrap01(xs[i] + sway + drift - px * 0.042f * depthMul);
            float ny = wrap01(ys[i] + t * speeds[i] - py * 0.025f * depthMul);
            float x = nx * spanW - pad;
            float y = ny * spanH - pad;
            float r = sizes[i] * unit;

            float warm = 0f;
            if (invLightR > 0f) {
                float dist = (float) Math.hypot(x - lightX, y - lightY) * invLightR;
                if (dist < 1f) {
                    warm = (1f - dist) * (1f - dist);
                }
            }
            float twinkle = 0.76f + 0.24f * (float) Math.sin(t * (1.35f + (i % 4) * 0.37f) + phases[i] * 1.4f);
            float a = maxAlpha * twinkle * (0.85f + 0.35f * warm);
            if (a > 1f) a = 1f;

            if (bokeh) {
                drawScaledShader(canvas, warm > 0.25f ? warmGlowPaint : bokehPaint,
                        x, y, r * 2.2f, Math.round(255f * a * 0.58f));
                continue;
            }

            // Soft radial glow halo
            drawScaledShader(canvas, warm > 0.22f ? warmGlowPaint : coolGlowPaint,
                    x, y, r * 2.1f, Math.round(255f * a * (0.34f + 0.30f * warm)));

            int coreCol = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(COOL_CORE, WARM_CORE, warm),
                    Math.round(255f * a * 0.88f));

            if (allowCrystals && i % 4 == 0 && r >= 1.25f * unit) {
                drawCrystal(canvas, x, y, r * 1.85f, t * (i % 8 == 0 ? 0.42f : -0.36f) + phases[i], coreCol);
            } else {
                flakePaint.setColor(coreCol);
                canvas.drawCircle(x, y, r * 0.76f, flakePaint);
            }
        }
    }

    private void drawCrystal(Canvas canvas, float cx, float cy, float arm, float angleRad, int color) {
        crystalPaint.setColor(color);
        crystalPaint.setStrokeWidth(Math.max(0.8f, arm * 0.14f));
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate((float) Math.toDegrees(angleRad));
        for (int k = 0; k < 3; k++) {
            canvas.drawLine(0f, -arm, 0f, arm, crystalPaint);
            float tip = arm * 0.62f;
            float barb = arm * 0.26f;
            canvas.drawLine(-barb, -tip, 0f, -tip - barb * 0.75f, crystalPaint);
            canvas.drawLine(barb, -tip, 0f, -tip - barb * 0.75f, crystalPaint);
            canvas.drawLine(-barb, tip, 0f, tip + barb * 0.75f, crystalPaint);
            canvas.drawLine(barb, tip, 0f, tip + barb * 0.75f, crystalPaint);
            canvas.rotate(60f);
        }
        canvas.restoreToCount(save);
    }

    private static void drawScaledShader(Canvas canvas, Paint paint, float x, float y, float radius, int alpha) {
        if (radius <= 0.5f || alpha <= 1) return;
        paint.setAlpha(Math.min(255, alpha));
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restoreToCount(save);
    }

    private static float wrap01(float v) {
        v %= 1f;
        return v < 0f ? v + 1f : v;
    }
}
