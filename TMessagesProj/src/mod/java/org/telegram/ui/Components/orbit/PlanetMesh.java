package org.telegram.ui.Components.orbit;

import java.io.DataInputStream;
import java.io.IOException;

/** Indexed NASA glTF mesh. Object space is measured in equatorial radii. */
final class PlanetMesh {
    private final float[] positions, normals;
    private final short[] triangles;
    final float[] xy, uv;
    final int[] colors;
    final short[] front, back;
    int frontCount, backCount;

    PlanetMesh(DataInputStream in, int width, int height, boolean ring) throws IOException {
        if (in == null) throw new IOException("Null planet mesh stream");
        if (width <= 0 || height <= 0) throw new IOException("Invalid texture dimensions");
        if (in.readInt() != 0x474c4231) throw new IOException("Unknown planet mesh");
        int count = in.readUnsignedShort();
        int indices = in.readUnsignedShort();
        if (count < 3 || count > 32767 || indices < 3 || indices % 3 != 0) throw new IOException("Invalid planet mesh size");
        positions = new float[count * 3];
        normals = new float[count * 3];
        xy = new float[count * 2];
        uv = new float[count * 2];
        colors = new int[count];
        for (int i = 0; i < count; ++i) {
            for (int k = 0; k < 3; k++) positions[3 * i + k] = in.readShort() * .0001f;
            for (int k = 0; k < 3; k++) normals[3 * i + k] = in.readShort() / 32767f;
            uv[2 * i] = in.readUnsignedShort() * (width / 65535f);
            uv[2 * i + 1] = in.readUnsignedShort() * (height / 65535f);
        }
        triangles = new short[indices];
        front = new short[indices];
        back = ring ? new short[indices] : null;
        for (int i = 0; i < indices; i++) {
            int v = in.readUnsignedShort();
            if (v >= count) throw new IOException("Invalid planet vertex");
            triangles[i] = (short) v;
        }
    }

    /** Orthographic projection followed by back face culling on the convex planet.
     * Saturn's annulus is double-sided. Its halves straddle the globe in draw order. */
    void project(float yaw, float elevation, float radius, boolean saturn) {
        if ((Float.isNaN(yaw) || Float.isInfinite(yaw))) yaw = 0f;
        if ((Float.isNaN(elevation) || Float.isInfinite(elevation))) elevation = 0f;
        if ((Float.isNaN(radius) || Float.isInfinite(radius)) || radius < 0f) radius = 0f;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float tilt = (float) Math.sin(elevation), up = (float) Math.cos(elevation);
        final boolean rings = back != null;
        for (int i = 0, j = 0; i < colors.length; ++i, j += 3) {
            float x = c * positions[j] + s * positions[j + 2];
            float y = positions[j + 1];
            float z = c * positions[j + 2] - s * positions[j];
            xy[2 * i] = radius * x;
            xy[2 * i + 1] = radius * (z * tilt - y * up);
            if (rings) {
                // In the equatorial plane, test the distance to the ray towards the sun.
                float along = .88f * x - .24f * z;
                float distance2 = x * x + z * z - along * along;
                float light = along > 0 ? .19f + .81f * clamp((distance2 - .76f) * 2.4f) : 1f;
                colors[i] = rgb(light, light * .97f, light * .9f);
            } else {
                float nx = c * normals[j] + s * normals[j + 2];
                float ny = normals[j + 1];
                float nz = c * normals[j + 2] - s * normals[j];
                float nzView = nz * up + ny * tilt;
                float sunlight = -.88f * nx + .41f * ny + .24f * nz;
                float light = (float) Math.sqrt(clamp((sunlight + .035f) * 1.15f));
                if (saturn && y < 0 && sunlight > 0) {
                    // The disk casts a narrow shadow on the winter hemisphere.
                    float rx = x + y * (.88f / .41f);
                    float rz = z - y * (.24f / .41f);
                    float r2 = rx * rx + rz * rz;
                    light *= 1f - .62f * clamp((r2 - 1.56f) * 4f) * clamp((5.38f - r2) * 3f);
                }
                float rim = 1f - clamp(nzView);
                rim = rim * rim * rim * (.16f + .45f * light);
                colors[i] = rgb(.075f + light + rim, .088f + light * .95f + rim, .14f + light * .87f + rim);
            }
        }
        frontCount = backCount = 0;
        for (int i = 0; i < triangles.length; i += 3) {
            short a = triangles[i], b = triangles[i + 1], d = triangles[i + 2];
            if (rings && positions[3 * a + 2] + positions[3 * b + 2] + positions[3 * d + 2] < 0) {
                back[backCount++] = a;
                back[backCount++] = b;
                back[backCount++] = d;
            } else if (rings || facing(a * 2, b * 2, d * 2)) {
                front[frontCount++] = a;
                front[frontCount++] = b;
                front[frontCount++] = d;
            }
        }
    }

    private boolean facing(int a, int b, int c) {
        return (xy[b] - xy[a]) * (xy[c + 1] - xy[a + 1]) < (xy[b + 1] - xy[a + 1]) * (xy[c] - xy[a]);
    }

    private static float clamp(float x) {
        if (Float.isNaN(x) || x <= 0f) return 0f;
        return x >= 1f ? 1f : x;
    }

    private static int rgb(float r, float g, float b) {
        return 0xff000000 | (int) (clamp(r) * 255) << 16 | (int) (clamp(g) * 255) << 8 | (int) (clamp(b) * 255);
    }
}
