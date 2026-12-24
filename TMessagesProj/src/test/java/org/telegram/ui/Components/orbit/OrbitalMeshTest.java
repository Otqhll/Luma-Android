package org.telegram.ui.Components.orbit;

import org.junit.Test;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Exercise the packaged models using the same projection code as the Android canvas. */
public class OrbitalMeshTest {
    private static DataInputStream asset(String name) throws IOException {
        File dir = new File("src/mod/assets/wallpapers");
        if (!dir.isDirectory()) dir = new File("TMessagesProj", dir.getPath());
        return new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir, name + ".mesh"))));
    }

    private static void validate(float[] xy, float[] uv, int[] colors, short[] indices, int count) {
        assertTrue(count > 0);
        assertEquals(0, count % 3);
        assertEquals(xy.length, uv.length);
        assertEquals(xy.length, colors.length * 2);
        for (int i = 0; i < count; ++i) {
            assertTrue(indices[i] >= 0 && indices[i] < colors.length);
        }
        for (float value : xy) assertTrue(Float.isFinite(value));
        for (float value : uv) assertTrue(Float.isFinite(value));
    }

    @Test
    public void rotatingPlanetsCullBackFacesAndKeepTheirSilhouette() throws IOException {
        for (boolean saturn : new boolean[]{true, false}) {
            try (DataInputStream data = asset(saturn ? "saturn" : "mars")) {
                PlanetMesh body = new PlanetMesh(data, saturn ? 1024 : 1536, saturn ? 768 : 1152, false);
                assertEquals(-1, data.read());
                for (int angle = 0; angle < 360; angle += 15) {
                    body.project((float) Math.toRadians(angle), saturn ? .34f : .12f, 100, saturn);
                    validate(body.xy, body.uv, body.colors, body.front, body.frontCount);
                    assertTrue(body.frontCount < body.front.length * .55f);
                    assertTrue(body.frontCount > body.front.length * .45f);
                    float left = 0, right = 0;
                    for (int i = 0; i < body.frontCount; ++i) {
                        float x = body.xy[2 * body.front[i]];
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                    }
                    assertEquals(-100, left, 1);
                    assertEquals(100, right, 1);
                }
            }
        }
    }

    @Test
    public void ringTrianglesStraddleThePlanetWithoutGaps() throws IOException {
        try (DataInputStream data = asset("rings")) {
            PlanetMesh rings = new PlanetMesh(data, 2048, 8, true);
            assertEquals(-1, data.read());
            for (float tilt : new float[]{.12f, .34f, .54f}) {
                rings.project(0, tilt, 100, true);
                validate(rings.xy, rings.uv, rings.colors, rings.front, rings.frontCount);
                validate(rings.xy, rings.uv, rings.colors, rings.back, rings.backCount);
                assertEquals(rings.front.length, rings.frontCount + rings.backCount);
                for (int i = 0; i < rings.frontCount; i++) assertTrue(rings.xy[2 * rings.front[i] + 1] >= -.01f);
                for (int i = 0; i < rings.backCount; i++) assertTrue(rings.xy[2 * rings.back[i] + 1] <= .01f);
            }
        }
    }

    @Test
    public void diskTiltInterpolatesBetweenBothRayTracedViews() throws IOException {
        try (DataInputStream data = asset("deflection")) {
            LensedDisk disk = new LensedDisk(data, 1024, 512);
            assertEquals(-1, data.read());
            disk.project(0, 100);
            validate(disk.xy, disk.uv, disk.colors, disk.indices, disk.indices.length);
            float[] low = disk.xy.clone();
            disk.project(1, 100);
            float[] high = disk.xy.clone();
            assertFalse(Arrays.equals(low, high));
            disk.project(-1, 100);
            assertArrayEquals(low, disk.xy, 0);
            disk.project(2, 100);
            assertArrayEquals(high, disk.xy, 0);
            disk.project(.5f, 100);
            for (int i = 0; i < disk.xy.length; i++) {
                assertEquals((low[i] + high[i]) * .5f, disk.xy[i], .001f);
            }
        }
    }

    @Test(expected = IOException.class)
    public void rejectInvalidIndexBeforeItCanReachCanvas() throws IOException {
        byte[] mesh = new byte[8 + 3 * 16 + 6];
        mesh[0] = 'G';
        mesh[1] = 'L';
        mesh[2] = 'B';
        mesh[3] = '1';
        mesh[5] = mesh[7] = 3;
        mesh[mesh.length - 1] = 3;
        new PlanetMesh(new DataInputStream(new ByteArrayInputStream(mesh)), 10, 10, false);
    }

    @Test(expected = IOException.class)
    public void rejectZeroTrianglePlanetMesh() throws IOException {
        byte[] mesh = new byte[8 + 3 * 16];
        mesh[0] = 'G';
        mesh[1] = 'L';
        mesh[2] = 'B';
        mesh[3] = '1';
        mesh[5] = 3; // count = 3, indices = 0
        new PlanetMesh(new DataInputStream(new ByteArrayInputStream(mesh)), 10, 10, false);
    }

    @Test(expected = IOException.class)
    public void rejectInvalidTextureDimensionsOnMeshAndDisk() throws IOException {
        try (DataInputStream data = asset("mars")) {
            new PlanetMesh(data, 0, 100, false);
        }
    }

    @Test(expected = IOException.class)
    public void rejectInvalidTextureDimensionsOnDisk() throws IOException {
        try (DataInputStream data = asset("deflection")) {
            new LensedDisk(data, 100, 0);
        }
    }

    @Test
    public void nonFiniteAndNegativeProjectInputsStayFinite() throws IOException {
        try (DataInputStream planetData = asset("saturn")) {
            PlanetMesh saturn = new PlanetMesh(planetData, 1024, 768, false);
            saturn.project(Float.NaN, Float.POSITIVE_INFINITY, 100f, true);
            validate(saturn.xy, saturn.uv, saturn.colors, saturn.front, saturn.frontCount);

            saturn.project(0f, 0f, Float.NaN, true);
            assertEquals(0, saturn.frontCount);
            for (float v : saturn.xy) assertEquals(0f, v, 0f);
            for (int c : saturn.colors) assertEquals(0xff000000, c & 0xff000000);

            saturn.project(0.5f, 0.2f, -50f, false);
            assertEquals(0, saturn.frontCount);
            for (float v : saturn.xy) assertEquals(0f, v, 0f);
        }
        try (DataInputStream diskData = asset("deflection")) {
            LensedDisk disk = new LensedDisk(diskData, 1024, 512);
            disk.project(0f, 100f);
            float[] atZero = disk.xy.clone();
            disk.project(Float.NaN, 100f);
            assertArrayEquals(atZero, disk.xy, 0f);

            disk.project(0.5f, Float.NaN);
            for (float v : disk.xy) assertEquals(0f, v, 0f);
            disk.project(0.5f, Float.POSITIVE_INFINITY);
            for (float v : disk.xy) assertEquals(0f, v, 0f);
            disk.project(0.5f, -10f);
            for (float v : disk.xy) assertEquals(0f, v, 0f);
        }
    }
}
