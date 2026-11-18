package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

class OrbitCameraTest {

    @Test
    void comYawZeroACameraFicaAoSulDoAlvo() {
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), (float) (100 * Math.sqrt(2)), 0f, 45f);

        Vector3f olho = camera.eye();

        assertThat(olho.x).isCloseTo(0f, within(1e-3f));
        assertThat(olho.y).isCloseTo(100f, within(1e-3f));
        assertThat(olho.z).isCloseTo(100f, within(1e-3f));
    }

    @Test
    void oAlvoApareceNoCentroDaTela() {
        var camera = new OrbitCamera(new Vector3f(50, 10, -30), 500f, 30f, 40f);

        Vector4f ndc = projetar(camera, new Vector3f(50, 10, -30));

        assertThat(ndc.x).isCloseTo(0f, within(1e-4f));
        assertThat(ndc.y).isCloseTo(0f, within(1e-4f));
        assertThat(ndc.z).isBetween(0f, 1f);
    }

    @Test
    void norteApareceAcimaELesteADireita() {
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 1000f, 0f, 45f);

        // no Vulkan o y da tela cresce para baixo: acima do centro é y negativo
        assertThat(projetar(camera, new Vector3f(0, 0, -100)).y).isNegative();
        assertThat(projetar(camera, new Vector3f(100, 0, 0)).x).isPositive();
    }

    @Test
    void inclinacaoFicaEntreQuaseRasanteEQuaseVertical() {
        var camera = new OrbitCamera(new Vector3f(), 100f, 0f, 45f);

        camera.rotate(0f, 200f);
        assertThat(camera.pitchDegrees()).isEqualTo(OrbitCamera.MAX_PITCH);
        camera.rotate(0f, -500f);
        assertThat(camera.pitchDegrees()).isEqualTo(OrbitCamera.MIN_PITCH);
    }

    @Test
    void zoomMultiplicaADistanciaDentroDeLimites() {
        var camera = new OrbitCamera(new Vector3f(), 1000f, 0f, 45f);

        camera.zoom(0.5f);
        assertThat(camera.distance()).isEqualTo(500f);
        camera.zoom(1e-6f);
        assertThat(camera.distance()).isEqualTo(OrbitCamera.MIN_DISTANCE);
        camera.zoom(1e9f);
        assertThat(camera.distance()).isEqualTo(OrbitCamera.MAX_DISTANCE);
    }

    private static Vector4f projetar(OrbitCamera camera, Vector3f ponto) {
        Vector4f clip = camera.viewProjection(16f / 9f).transform(new Vector4f(ponto, 1f));
        return clip.div(clip.w);
    }
}
