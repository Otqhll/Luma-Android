package org.telegram.ui.Components;

import android.graphics.Camera;
import android.graphics.Matrix;

/** Reuse the same projection in the carousel and the studio's stationary sample. */
public final class FolderProjection {
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();

    public static float tilt(float distance, float velocity, float strength, float morph) {
        float drag = Math.max(-14f, Math.min(14f, -velocity * 2.2f));
        return Math.max(-38f, Math.min(38f, (drag - distance * 8f) * strength)) * (1f - morph);
    }

    /** Normalized horizontal glint shift in [-0.44, 0.44]; settles to 0 at rest. */
    public static float specularShift(float rotationY, float velocity) {
        float safeRot = (Float.isNaN(rotationY) || Float.isInfinite(rotationY)) ? 0f : rotationY;
        float safeVel = (Float.isNaN(velocity) || Float.isInfinite(velocity)) ? 0f : velocity;
        float tiltNorm = Math.max(-1f, Math.min(1f, safeRot / 38f));
        float velNorm = Math.max(-1f, Math.min(1f, safeVel / 10f));
        return Math.max(-0.44f, Math.min(0.44f, tiltNorm * 0.36f - velNorm * 0.16f));
    }

    /** Grazing-angle specular boost in [0, 1] coupled to card tilt and swipe velocity. */
    public static float specularEnergy(float rotationY, float velocity) {
        float safeRot = (Float.isNaN(rotationY) || Float.isInfinite(rotationY)) ? 0f : rotationY;
        float safeVel = (Float.isNaN(velocity) || Float.isInfinite(velocity)) ? 0f : velocity;
        return Math.max(0f, Math.min(1f, Math.abs(safeRot) / 28f + (Math.abs(safeVel) / 8f) * 0.5f));
    }

    /** The returned matrix is valid until the next call on this instance. */
    public Matrix at(float cx, float cy, float rotationY, float rotationX) {
        camera.save();
        if (rotationY != 0f) camera.rotateY(rotationY);
        if (rotationX != 0f) camera.rotateX(rotationX);
        camera.getMatrix(matrix);
        camera.restore();
        matrix.preTranslate(-cx, -cy);
        matrix.postTranslate(cx, cy);
        return matrix;
    }
}
