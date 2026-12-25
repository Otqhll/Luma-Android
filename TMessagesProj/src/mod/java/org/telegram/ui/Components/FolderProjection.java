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
