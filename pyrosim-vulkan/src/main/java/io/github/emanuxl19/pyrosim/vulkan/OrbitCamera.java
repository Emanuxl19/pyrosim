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
    /** Longe o bastante para ver o anel de 2.000 km inteiro (fase 22), a 1.400 km. */
    public static final float MAX_DISTANCE = 2_500_000f;

    private static final float FIELD_OF_VIEW = (float) Math.toRadians(45);

    private final Vector3f target;
    private float distance;
    private float yaw;
    private float pitch;
    private float minX = Float.NEGATIVE_INFINITY;
    private float maxX = Float.POSITIVE_INFINITY;
    private float minZ = Float.NEGATIVE_INFINITY;
    private float maxZ = Float.POSITIVE_INFINITY;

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

    /** Distância da câmera ao alvo, dentro dos limites de zoom. */
    public void setDistance(float meters) {
        distance = clamp(meters, MIN_DISTANCE, MAX_DISTANCE);
    }

    public void zoom(float factor) {
        distance = clamp(distance * factor, MIN_DISTANCE, MAX_DISTANCE);
    }

    /**
     * Anda com o alvo no chão, em metros: {@code right} para a direita da tela e {@code forward} para onde a câmera
     * olha, sem mudar a altura. Com yaw 0, para a frente é o norte (−z) e para a direita é o leste (+x).
     */
    public void pan(float right, float forward) {
        double y = Math.toRadians(yaw);
        float dx = (float) (right * Math.cos(y) - forward * Math.sin(y));
        float dz = (float) (-right * Math.sin(y) - forward * Math.cos(y));
        setTarget(target.x + dx, target.y, target.z + dz);
    }

    /** Põe o alvo no ponto, dentro dos limites em x e z. */
    public void setTarget(float x, float y, float z) {
        target.set(clamp(x, minX, maxX), y, clamp(z, minZ, maxZ));
    }

    /** Limites do alvo no chão (o mapa), em metros. */
    public void setBounds(float minX, float maxX, float minZ, float maxZ) {
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
        setTarget(target.x, target.y, target.z);
    }

    public Vector3f target() {
        return new Vector3f(target);
    }

    public float yawDegrees() {
        return yaw;
    }

    /**
     * Posição do ponto na tela, em pixels com a origem no canto superior esquerdo; {@code null} se o ponto estiver
     * atrás da câmera.
     */
    public float[] toScreen(Vector3f world, int width, int height) {
        float[] out = new float[2];
        return projector(width, height).project(world.x, world.y, world.z, out) ? out : null;
    }

    /** Projetor com a matriz deste instante, para projetar muitos pontos no mesmo quadro. */
    public ScreenProjector projector(int width, int height) {
        return new ScreenProjector(viewProjection((float) width / height), width, height);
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
