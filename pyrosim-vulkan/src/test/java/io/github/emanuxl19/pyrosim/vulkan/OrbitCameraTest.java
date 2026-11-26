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

    @Test
    void andarParaFrenteComYawZeroVaiParaONorteEParaODireitaVaiParaOLeste() {
        var camera = new OrbitCamera(new Vector3f(0, 5, 0), 1000f, 0f, 45f);

        camera.pan(0f, 100f);
        assertThat(camera.target().z).isCloseTo(-100f, within(1e-3f));
        camera.pan(30f, 0f);
        assertThat(camera.target().x).isCloseTo(30f, within(1e-3f));
        // a altura do alvo não muda ao andar
        assertThat(camera.target().y).isEqualTo(5f);
    }

    @Test
    void andarSegueOGiroDaCamera() {
        // yaw 90: a câmera fica a leste do alvo e olha para o oeste
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 1000f, 90f, 45f);

        camera.pan(0f, 100f);

        assertThat(camera.target().x).isCloseTo(-100f, within(1e-3f));
        assertThat(camera.target().z).isCloseTo(0f, within(1e-3f));
    }

    @Test
    void alvoFicaDentroDosLimitesEPodeMudarDeAltura() {
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 1000f, 0f, 45f);
        camera.setBounds(-500f, 500f, -200f, 200f);

        camera.pan(0f, 10_000f);
        assertThat(camera.target().z).isEqualTo(-200f);
        camera.setTarget(9_000f, 7f, 0f);
        assertThat(camera.target().x).isEqualTo(500f);
        assertThat(camera.target().y).isEqualTo(7f);
        camera.setDistance(1e9f);
        assertThat(camera.distance()).isEqualTo(OrbitCamera.MAX_DISTANCE);
    }

    @Test
    void pontoNaTelaEmPixelsComOAlvoNoCentroEONorteAcima() {
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 1000f, 0f, 50f);

        float[] centro = camera.toScreen(new Vector3f(0, 0, 0), 1280, 800);
        assertThat(centro[0]).isCloseTo(640f, within(1e-2f));
        assertThat(centro[1]).isCloseTo(400f, within(1e-2f));
        // ao norte (z negativo) aparece mais acima na tela; a leste, mais à direita
        assertThat(camera.toScreen(new Vector3f(0, 0, -100), 1280, 800)[1]).isLessThan(400f);
        assertThat(camera.toScreen(new Vector3f(100, 0, 0), 1280, 800)[0]).isGreaterThan(640f);
        // atrás da câmera: sem posição na tela
        assertThat(camera.toScreen(new Vector3f(0, 0, 5000), 1280, 800)).isNull();
    }

    @Test
    void projetorDoQuadroDaOMesmoPontoQueOToScreenSemAlocarPorPonto() {
        var camera = new OrbitCamera(new Vector3f(10, 0, -20), 3000f, 35f, 40f);
        var projetor = camera.projector(1280, 800);
        float[] saida = new float[2];

        for (Vector3f p : new Vector3f[] {new Vector3f(0, 0, 0), new Vector3f(500, 30, -900), new Vector3f(-800, 5, 400)}) {
            float[] esperado = camera.toScreen(p, 1280, 800);
            assertThat(projetor.project(p.x, p.y, p.z, saida)).isTrue();
            assertThat(saida[0]).isCloseTo(esperado[0], within(1e-3f));
            assertThat(saida[1]).isCloseTo(esperado[1], within(1e-3f));
        }
        // atrás da câmera: falso, como o null do toScreen
        Vector3f atras = new Vector3f(camera.eye()).mul(2f);
        assertThat(camera.toScreen(atras, 1280, 800)).isNull();
        assertThat(projetor.project(atras.x, atras.y, atras.z, saida)).isFalse();
    }

    private static Vector4f projetar(OrbitCamera camera, Vector3f ponto) {
        Vector4f clip = camera.viewProjection(16f / 9f).transform(new Vector4f(ponto, 1f));
        return clip.div(clip.w);
    }
}
