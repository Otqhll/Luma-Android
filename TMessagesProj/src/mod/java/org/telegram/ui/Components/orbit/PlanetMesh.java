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
                float penumbra = clamp((distance2 - .74f) * 2.1f);
                penumbra = penumbra * penumbra * (3f - 2f * penumbra);
                float shadow = along > 0 ? .10f + .90f * penumbra : 1f;
                // Subtle sunlit phase gradient (warmer ivory near the sunward side).
                float phase = clamp((-along + 2.3f) * 0.22f);
                float light = shadow * (0.90f + 0.14f * phase);
                colors[i] = rgb(light, light * (.95f + .02f * phase), light * (.87f + .04f * (1f - phase)));
            } else {
                float nx = c * normals[j] + s * normals[j + 2];
                float ny = normals[j + 1];
                float nz = c * normals[j + 2] - s * normals[j];
                float nzView = nz * up + ny * tilt;
                float view = clamp(nzView);
                float sunlight = -.88f * nx + .41f * ny + .24f * nz;
                float rawLit = clamp((sunlight + (saturn ? .05f : .03f)) * (saturn ? 1.12f : 1.18f));
                float softLit = (float) Math.sqrt(rawLit);
                // Crisper terminator contrast on rocky Mars; softer creamy roll-off on banded Saturn.
                float light = saturn
                        ? rawLit * 0.34f + softLit * 0.66f
                        : rawLit * 0.50f + softLit * 0.50f;
                float ringShine = 0f;
                if (saturn && y < 0) {
                    // The disk casts a crisp banded shadow on the winter hemisphere.
                    if (sunlight > 0) {
                        float rx = x + y * (.88f / .41f);
                        float rz = z - y * (.24f / .41f);
                        float r2 = rx * rx + rz * rz;
                        float inner = clamp((r2 - 1.54f) * 3.8f);
                        float outer = clamp((5.42f - r2) * 2.8f);
                        inner = inner * inner * (3f - 2f * inner);
                        outer = outer * outer * (3f - 2f * outer);
                        light *= 1f - .68f * inner * outer;
                    }
                    // Subtle warm bounce illumination reflected from the bright rings onto the lower globe.
                    ringShine = clamp(-y * 1.45f) * (1f - light * 0.65f) * 0.085f;
                }
                // Subtle center-to-limb darkening enhances spherical volume.
                float limbDark = saturn
                        ? 0.87f + 0.13f * (float) Math.sqrt(view)
                        : 0.90f + 0.10f * (float) Math.sqrt(view);
                float diffuse = light * limbDark;

                // Grazing atmospheric twilight band straddling the terminator.
                float twilightDist = Math.abs(sunlight - 0.07f);
                float twilight = clamp(1f - twilightDist * (saturn ? 3.8f : 4.4f));
                twilight = twilight * twilight * (saturn ? 0.09f : 0.16f);

                // Sun-biased Fresnel atmospheric rim scattering.
                float fresnel = 1f - view;
                float fresnel3 = fresnel * fresnel * fresnel;
                float sunRim = fresnel3 * (0.08f + 0.54f * light);
                float nightRim = fresnel3 * (1f - light) * (saturn ? 0.10f : 0.07f);

                if (saturn) {
                    float r = .048f + diffuse * 1.02f + ringShine * 1.05f + twilight * 0.85f + sunRim * 0.94f + nightRim * 0.42f;
                    float g = .062f + diffuse * 0.96f + ringShine * 0.95f + twilight * 0.68f + sunRim * 0.92f + nightRim * 0.58f;
                    float b = .118f + diffuse * 0.84f + ringShine * 0.78f + twilight * 0.44f + sunRim * 1.00f + nightRim * 0.95f;
                    colors[i] = rgb(r, g, b);
                } else {
                    float r = .042f + diffuse * 1.04f + twilight * 1.05f + sunRim * 1.05f + nightRim * 0.48f;
                    float g = .036f + diffuse * 0.92f + twilight * 0.52f + sunRim * 0.76f + nightRim * 0.36f;
                    float b = .068f + diffuse * 0.80f + twilight * 0.24f + sunRim * 0.54f + nightRim * 0.68f;
                    colors[i] = rgb(r, g, b);
                }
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
