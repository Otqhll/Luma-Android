package org.telegram.ui.Components.orbit;

import java.io.DataInputStream;
import java.io.IOException;

/** Two images of the same accretion disk from Bruneton's Schwarzschild ray tracer.
 * The far-side rays pass underneath the hole. The near image is composited last. */
final class LensedDisk {
    private final float[] low, delta;
    final float[] xy, uv;
    final int[] colors;
    final short[] indices;

    LensedDisk(DataInputStream in, int width, int height) throws IOException {
        if (in == null) throw new IOException("Null deflection stream");
        if (width <= 0 || height <= 0) throw new IOException("Invalid texture dimensions");
        if (in.readInt() != 0x4c4e5331) throw new IOException("Unknown deflection map");
        int sectors = in.readUnsignedShort(), rows = in.readUnsignedShort();
        if (sectors < 3 || sectors > 240 || rows < 1 || rows > 64) throw new IOException("Invalid lens size");
        int stride = rows + 1;
        int n = (sectors + 1) * stride * 2;
        low = new float[n * 2];
        delta = new float[n * 2];
        xy = new float[n * 2];
        uv = new float[n * 2];
        colors = new int[n];
        indices = new short[sectors * rows * 12];
        int k = 0, v = 0;
        for (int image = 0; image < 2; image++) {
            float imageTone = image == 0 ? 0.88f : 1f;
            for (int i = 0; i <= sectors; i++) {
                float phi = i / (float) sectors;
                float side = (float) Math.sin(2 * Math.PI * phi) * (image == 0 ? -1 : 1);
                float receding = .5f + .5f * side;
                // Smooth relativistic Doppler beaming curve (approaching side hotter & brighter).
                float beam = receding * (0.64f + 0.36f * receding);
                float approach = 1f - beam;
                for (int j = 0; j <= rows; j++, v++) {
                    int p = 2 * v;
                    low[p] = in.readShort() / 1024f;
                    low[p + 1] = in.readShort() / 1024f;
                    delta[p] = in.readShort() / 1024f - low[p];
                    delta[p + 1] = in.readShort() / 1024f - low[p + 1];
                    uv[p] = (phi + (image == 0 ? .5f : 0f)) * width;
                    uv[p + 1] = j * (float) height / rows;
                    float radial = j / (float) rows;
                    float innerHeat = (1f - radial) * (1f - radial);
                    float iscoRim = innerHeat * innerHeat;
                    float outerCool = radial * radial;
                    float gain = imageTone + (1f - imageTone) * innerHeat;
                    float rf = (255f - 58f * beam + 20f * innerHeat + 10f * iscoRim - 34f * outerCool) * gain;
                    float gf = (252f - 142f * beam + 44f * innerHeat + 18f * iscoRim - 48f * outerCool) * gain;
                    float bf = (240f - 178f * beam + 60f * innerHeat + 30f * iscoRim * approach - 54f * outerCool) * gain;
                    int r = Math.max(0, Math.min(255, Math.round(rf)));
                    int g = Math.max(0, Math.min(255, Math.round(gf)));
                    int b = Math.max(0, Math.min(255, Math.round(bf)));
                    colors[v] = 0xff000000 | r << 16 | g << 8 | b;
                    if (i == sectors || j == rows) continue;
                    indices[k++] = (short) v;
                    indices[k++] = (short) (v + stride);
                    indices[k++] = (short) (v + 1);
                    indices[k++] = (short) (v + 1);
                    indices[k++] = (short) (v + stride);
                    indices[k++] = (short) (v + stride + 1);
                }
            }
        }
    }

    void project(float tilt, float scale) {
        tilt = Float.isNaN(tilt) ? 0f : Math.max(0f, Math.min(1f, tilt));
        if (Float.isNaN(scale) || Float.isInfinite(scale) || scale < 0f) scale = 0f;
        for (int i = 0; i < xy.length; i++) xy[i] = scale * (low[i] + tilt * delta[i]);
    }
}
