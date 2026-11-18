package io.github.emanuxl19.pyrosim.vulkan;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Câmera que gira em volta de um alvo. Com yaw 0 ela fica ao sul do alvo olhando para o norte, então o norte
 * aparece para cima na tela. Ângulos em graus.
 */
public final class OrbitCamera {

    public static final float MIN_PITCH = 5f;
    public static final float MAX_PITCH = 89f;
    public static final float MIN_DISTANCE = 50f;
    public static final float MAX_DISTANCE = 200_000f;

    private static final float FIELD_OF_VIEW = (float) Math.toRadians(45);

    private final Vector3f target;
    private float distance;
    private float yaw;
    private float pitch;

    public OrbitCamera(Vector3f target, float distance, float yawDegrees, float pitchDegrees) {
        this.target = new Vector3f(target);
        this.distance = clamp(distance, MIN_DISTANCE, MAX_DISTANCE);
        this.yaw = yawDegrees;
        this.pitch = clamp(pitchDegrees, MIN_PITCH, MAX_PITCH);
    }

    public Vector3f eye() {
        double y = Math.toRadians(yaw);
        double p = Math.toRadians(pitch);
        return new Vector3f(
                (float) (target.x + distance * Math.cos(p) * Math.sin(y)),
                (float) (target.y + distance * Math.sin(p)),
                (float) (target.z + distance * Math.cos(p) * Math.cos(y)));
    }

    public Matrix4f view() {
        return new Matrix4f().lookAt(eye(), target, new Vector3f(0, 1, 0));
    }

    /** Perspectiva com profundidade de 0 a 1 e o y invertido, como o Vulkan espera (y da tela cresce para baixo). */
    public Matrix4f projection(float aspect) {
        Matrix4f projection = new Matrix4f().perspective(FIELD_OF_VIEW, aspect, distance * 0.01f, distance * 20f, true);
        return projection.m11(-projection.m11());
    }

    public Matrix4f viewProjection(float aspect) {
        return projection(aspect).mul(view());
    }

    public void rotate(float yawDegrees, float pitchDegrees) {
        yaw += yawDegrees;
        pitch = clamp(pitch + pitchDegrees, MIN_PITCH, MAX_PITCH);
    }

    public void zoom(float factor) {
        distance = clamp(distance * factor, MIN_DISTANCE, MAX_DISTANCE);
    }

    public float distance() {
        return distance;
    }

    public float pitchDegrees() {
        return pitch;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
