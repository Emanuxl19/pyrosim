package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

class TileCullingTest {

    /** Câmera a 50 m de altura na origem, olhando para o norte (−z), com 60 graus de abertura, como a do Vulkan. */
    private static FrustumIntersection vista() {
        Matrix4f vp = new Matrix4f().perspective((float) Math.toRadians(60), 1.6f, 1f, 50_000f, true)
                .lookAt(0, 50, 0, 0, 50, -1, 0, 1, 0);
        return new FrustumIntersection(vp);
    }

    private static TerrainMesh.Tile bloco(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return new TerrainMesh.Tile(0, 6, minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Test
    void oBlocoNaFrenteEntraEOsDeTrasEDoLadoNao() {
        FrustumIntersection f = vista();

        assertThat(TileCulling.visible(f, bloco(-100, 0, -1_000, 100, 60, -500), 1f)).isTrue();
        assertThat(TileCulling.visible(f, bloco(-100, 0, 500, 100, 60, 1_000), 1f)).isFalse();
        // a 1 km para a frente, 20 km para o lado: fora da abertura de 60 graus
        assertThat(TileCulling.visible(f, bloco(20_000, 0, -1_100, 20_200, 60, -1_000), 1f)).isFalse();
        // além do plano de longe
        assertThat(TileCulling.visible(f, bloco(-100, 0, -80_000, 100, 60, -60_000), 1f)).isFalse();
    }

    @Test
    void oBlocoQueAtravessaABordaDaVistaEntra() {
        // de −30 km a +30 km no x, a 1 km para a frente: só a parte do meio aparece, mas o bloco entra
        assertThat(TileCulling.visible(vista(), bloco(-30_000, 0, -1_100, 30_000, 60, -1_000), 1f)).isTrue();
    }

    @Test
    void oExageroDoRelevoEscalaAAlturaDaCaixa() {
        // a 100 m para a frente e a 1.000–1.100 m de altura (malha): fora da abertura vertical de 60 graus
        TerrainMesh.Tile alto = bloco(-5, 1_000, -110, 5, 1_100, -100);

        assertThat(TileCulling.visible(vista(), alto, 1f)).isFalse();
        // com um vigésimo do exagero, a caixa vai para 50–55 m, na altura da câmera
        assertThat(TileCulling.visible(vista(), alto, 0.05f)).isTrue();
    }

    /** Três blocos seguidos nos índices (0–6, 6–12, 12–18): na frente, atrás e na frente da câmera. */
    private static java.util.List<TerrainMesh.Tile> frenteAtrasFrente() {
        return java.util.List.of(new TerrainMesh.Tile(0, 6, -100, 0, -1_000, 100, 60, -500),
                new TerrainMesh.Tile(6, 6, -100, 0, 500, 100, 60, 1_000),
                new TerrainMesh.Tile(12, 6, -100, 0, -2_000, 100, 60, -1_500));
    }

    @Test
    void osBlocosVizinhosNaVistaViramUmTrechoSoEOBuracoSeparaOsTrechos() {
        int[] trechos = new int[6];

        int n = TileCulling.visibleRuns(vista(), frenteAtrasFrente(), 1f, true, trechos);

        // o do meio está atrás: dois trechos, 0–6 e 12–18
        assertThat(n).isEqualTo(2);
        assertThat(java.util.Arrays.copyOf(trechos, 4)).containsExactly(0, 6, 12, 6);
    }

    @Test
    void semORecorteTodosOsBlocosSeguidosViramUmTrecho() {
        int[] trechos = new int[6];

        int n = TileCulling.visibleRuns(vista(), frenteAtrasFrente(), 1f, false, trechos);

        assertThat(n).isEqualTo(1);
        assertThat(java.util.Arrays.copyOf(trechos, 2)).containsExactly(0, 18);
    }

    @Test
    void blocosNaVistaMasSeparadosNosIndicesSaoTrechosDiferentesENenhumNaVistaNenhumTrecho() {
        // na vista os dois, mas o segundo começa no índice 30: entre eles há índices de outro bloco
        var separados = java.util.List.of(new TerrainMesh.Tile(0, 6, -100, 0, -1_000, 100, 60, -500),
                new TerrainMesh.Tile(30, 12, -100, 0, -2_000, 100, 60, -1_500));
        int[] trechos = new int[4];

        assertThat(TileCulling.visibleRuns(vista(), separados, 1f, true, trechos)).isEqualTo(2);
        assertThat(trechos).containsExactly(0, 6, 30, 12);
        var atras = java.util.List.of(new TerrainMesh.Tile(0, 6, -100, 0, 500, 100, 60, 1_000));
        assertThat(TileCulling.visibleRuns(vista(), atras, 1f, true, new int[2])).isZero();
    }

    @Test
    void comODobroDoExageroUmBlocoNaAlturaDaCameraSobeParaForaDaVista() {
        // a 50–55 m para a frente e a 50–60 m de altura: na vista; dobrado, 100–120 m, acima da abertura (até ~79 m)
        TerrainMesh.Tile perto = bloco(-5, 50, -55, 5, 60, -50);

        assertThat(TileCulling.visible(vista(), perto, 1f)).isTrue();
        assertThat(TileCulling.visible(vista(), perto, 2f)).isFalse();
    }
}
