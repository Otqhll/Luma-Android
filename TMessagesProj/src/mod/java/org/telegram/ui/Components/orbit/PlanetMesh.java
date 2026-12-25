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
                // In the equatorial plane, project onto the unit anti-sun ray (0.88, -0.24) / 0.91214.
                float r2 = x * x + z * z;
                float along = .88f * x - .24f * z;
                float alongUnit = along * 1.09632f;
                float perp2 = r2 - alongUnit * alongUnit;
                float penumbra = clamp((perp2 - .82f) * 2.4f);
                penumbra = penumbra * penumbra * (3f - 2f * penumbra);
                float shadow = along > 0 ? .11f + .89f * penumbra : 1f;
                // Radial edge factor (0 = inner C/B edge at 1.232, 1 = outer A edge at 2.331).
                float ringNorm = clamp(((float) Math.sqrt(r2) - 1.232f) * 0.91f);
                float innerEdge = 1f - ringNorm;
                float farPlane = clamp(-z * 0.48f);
                // Sunlit phase gradient + warm planet-shine onto inner edge + cool fill on shadowed far ring plane.
                float phase = clamp((-along + 2.3f) * 0.22f);
                float light = shadow * (0.80f + 0.12f * phase + 0.045f * innerEdge * (1f - farPlane * 0.35f));
                float planetBounce = innerEdge * innerEdge * (0.030f + 0.044f * phase) * (0.45f + 0.55f * shadow);
                float farCool = farPlane * (0.025f + 0.088f * (1f - shadow)) * (0.50f + 0.50f * ringNorm);
                float rCol = light * (0.98f + 0.02f * innerEdge) + planetBounce * 1.12f + farCool * 0.34f;
                float gCol = light * (0.92f + 0.03f * phase) + planetBounce * 0.90f + farCool * 0.62f;
                float bCol = light * (0.83f + 0.06f * ringNorm + 0.03f * (1f - phase)) + planetBounce * 0.62f + farCool * 1.18f;
                colors[i] = rgb(rCol, gCol, bCol);
            } else {
                float nx = c * normals[j] + s * normals[j + 2];
                float ny = normals[j + 1];
                float nz = c * normals[j + 2] - s * normals[j];
                float nzView = nz * up + ny * tilt;
                float view = clamp(nzView);
                float absY = Math.abs(ny);
                float sunlight = -.88f * nx + .41f * ny + .24f * nz;
                float rawLit = clamp((sunlight + (saturn ? .05f : .03f)) * (saturn ? 1.12f : 1.18f));
                float softLit = (float) Math.sqrt(rawLit);
                // Crisper terminator contrast on rocky Mars; softer creamy roll-off on banded Saturn.
                float light = saturn
                        ? rawLit * 0.32f + softLit * 0.68f
                        : rawLit * 0.52f + softLit * 0.48f;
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
                    // Warm golden bounce reflected from the bright rings onto the lower mid-latitudes.
                    float bounceLat = clamp(-y * 1.55f) * (1f - 0.30f * clamp((-y - 0.60f) * 3.0f));
                    ringShine = bounceLat * (1f - light * 0.58f) * 0.098f;
                }
                // Subtle center-to-limb darkening enhances spherical volume.
                float limbDark = saturn
                        ? 0.85f + 0.15f * (float) Math.sqrt(view)
                        : 0.88f + 0.12f * (float) Math.sqrt(view);
                float diffuse = light * limbDark;

                // Grazing atmospheric haze scattering split across sunward warm and nightward cool angles.
                float fresnel = 1f - view;
                float fresnel2 = fresnel * fresnel;
                float fresnel3 = fresnel2 * fresnel;
                float warmHaze = clamp(1f - Math.abs(sunlight - (saturn ? 0.085f : 0.055f)) * (saturn ? 3.5f : 4.2f));
                warmHaze = warmHaze * warmHaze * (0.58f + 0.42f * fresnel) * (saturn ? 0.11f : 0.18f);
                float coolHaze = clamp(1f - Math.abs(sunlight + 0.055f) * (saturn ? 3.9f : 4.6f));
                coolHaze = coolHaze * coolHaze * (0.28f + 0.72f * fresnel2) * (saturn ? 0.085f : 0.095f);

                float sunRim = fresnel3 * (0.07f + 0.56f * light);
                float nightRim = fresnel3 * (1f - light) * (saturn ? 0.11f : 0.075f);

                if (saturn) {
                    // Polar-band micro-contrast: bright cream equator, subtle amber temperate belt, cool polar hood.
                    float eqBelt = 1f - clamp(absY * 2.3f);
                    eqBelt *= eqBelt;
                    float midBelt = clamp(1f - Math.abs(absY - 0.42f) * 3.8f);
                    float polar = clamp((absY - 0.56f) * 2.2f);
                    polar = polar * polar * (3f - 2f * polar);
                    float bandMod = 1f + 0.052f * eqBelt - 0.048f * midBelt - 0.075f * polar;
                    float satDiff = diffuse * bandMod;
                    float polarHaze = polar * (0.35f + 0.65f * fresnel) * (0.032f + 0.040f * rawLit);

                    float r = .044f + satDiff * (0.93f + 0.03f * eqBelt - 0.06f * polar) + ringShine * 1.08f + warmHaze * 0.88f + coolHaze * 0.42f + sunRim * 0.94f + nightRim * 0.42f + polarHaze * 0.52f;
                    float g = .058f + satDiff * (0.87f - 0.02f * midBelt - 0.02f * polar) + ringShine * 0.94f + warmHaze * 0.70f + coolHaze * 0.68f + sunRim * 0.93f + nightRim * 0.60f + polarHaze * 0.72f;
                    float b = .116f + satDiff * (0.76f + 0.08f * polar) + ringShine * 0.74f + warmHaze * 0.40f + coolHaze * 1.05f + sunRim * 1.02f + nightRim * 0.98f + polarHaze * 0.96f;
                    colors[i] = rgb(r, g, b);
                } else {
                    // Mars polar frost hood + warm/cool secondary bounce along the equatorial canyon limb.
                    float polar = clamp((absY - 0.68f) * 3.1f);
                    polar = polar * polar * (3f - 2f * polar);
                    float polarHood = polar * (0.35f + 0.65f * fresnel) * (0.028f + 0.052f * softLit);
                    float canyonBelt = clamp(1f - Math.abs(ny + 0.06f) * 2.6f);
                    canyonBelt *= canyonBelt;
                    float canyonShade = 1f + 0.04f * (1f - canyonBelt) * rawLit - 0.055f * canyonBelt * (1f - rawLit);
                    float marsDiff = diffuse * canyonShade;
                    float canyonWarm = fresnel2 * (0.42f + 0.58f * canyonBelt) * clamp((sunlight + 0.14f) * 1.5f) * (1f - 0.42f * rawLit) * 0.105f;
                    float canyonCool = fresnel2 * (0.38f + 0.62f * canyonBelt) * clamp((-sunlight + 0.12f) * 1.45f) * 0.088f;

                    float r = .039f + marsDiff * 0.99f + warmHaze * 1.02f + coolHaze * 0.44f + canyonWarm * 1.08f + canyonCool * 0.40f + polarHood * 0.88f + sunRim * 1.02f + nightRim * 0.44f;
                    float g = .034f + marsDiff * 0.85f + warmHaze * 0.52f + coolHaze * 0.56f + canyonWarm * 0.60f + canyonCool * 0.58f + polarHood * 0.84f + sunRim * 0.72f + nightRim * 0.38f;
                    float b = .066f + marsDiff * 0.72f + warmHaze * 0.22f + coolHaze * 0.96f + canyonWarm * 0.26f + canyonCool * 1.04f + polarHood * 0.98f + sunRim * 0.50f + nightRim * 0.74f;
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
