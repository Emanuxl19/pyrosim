package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OverlayBatchTest {

    private static final int F = OverlayBatch.FLOATS_PER_VERTEX;
    private static FontAtlas fonte;

    @BeforeAll
    static void carregar() {
        fonte = FontAtlas.system().orElseThrow(() -> new AssertionError("nenhuma fonte do sistema encontrada"));
    }

    @Test
    void retanguloSaoDoisTriangulosComOTexelBrancoEACor() {
        var lote = new OverlayBatch(fonte);
        lote.rect(10, 20, 100, 50, 0x80FF0000);

        float[] v = lote.vertices();
        assertThat(lote.vertexCount()).isEqualTo(6);
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            minX = Math.min(minX, v[i * F]);
            maxX = Math.max(maxX, v[i * F]);
            minY = Math.min(minY, v[i * F + 1]);
            maxY = Math.max(maxY, v[i * F + 1]);
            assertThat(v[i * F + 2]).isEqualTo(fonte.whiteUv()[0]);
            assertThat(v[i * F + 3]).isEqualTo(fonte.whiteUv()[1]);
            // ARGB 0x80FF0000: vermelho com alfa 128/255
            assertThat(v[i * F + 4]).isEqualTo(1f);
            assertThat(v[i * F + 5]).isZero();
            assertThat(v[i * F + 7]).isCloseTo(128 / 255f, within(1e-6f));
        }
        assertThat(new float[] {minX, maxX, minY, maxY}).containsExactly(10f, 110f, 20f, 70f);
    }

    @Test
    void textoTemUmQuadradoPorLetraVisivelEDevolveALargura() {
        var lote = new OverlayBatch(fonte);

        float largura = lote.text(5, 5, "A B", TextSize.BODY, 0xFFFFFFFF);

        assertThat(lote.vertexCount()).as("o espaço não desenha").isEqualTo(12);
        assertThat(largura).isEqualTo(fonte.width("A B", TextSize.BODY));
        // as letras ficam abaixo do topo pedido e acima de topo + altura da linha
        float[] v = lote.vertices();
        for (int i = 0; i < 12; i++) {
            assertThat(v[i * F + 1]).isBetween(5f, 5f + fonte.lineHeight(TextSize.BODY));
        }
    }

    @Test
    void linhaHorizontalTemAEspessuraPedida() {
        var lote = new OverlayBatch(fonte);
        lote.line(0, 10, 100, 10, 4, 0xFFFFFFFF);

        float[] v = lote.vertices();
        for (int i = 0; i < 6; i++) {
            assertThat(v[i * F]).isIn(0f, 100f);
            assertThat(v[i * F + 1]).isCloseTo(v[i * F + 1] < 10 ? 8f : 12f, within(1e-5f));
        }
    }

    @Test
    void circuloUsaARegiaoDoCirculoNoAtlas() {
        var lote = new OverlayBatch(fonte);
        lote.circle(50, 60, 8, 0xFFFF8800);

        float[] v = lote.vertices();
        float[] uv = fonte.circleUv();
        for (int i = 0; i < 6; i++) {
            assertThat(v[i * F]).isIn(42f, 58f);
            assertThat(v[i * F + 1]).isIn(52f, 68f);
            assertThat(v[i * F + 2]).isIn(uv[0], uv[2]);
            assertThat(v[i * F + 3]).isIn(uv[1], uv[3]);
        }
    }

    @Test
    void limparEsvaziaECrescerGuardaTudo() {
        var lote = new OverlayBatch(fonte);
        for (int i = 0; i < 5000; i++) {
            lote.rect(i, 0, 1, 1, 0xFFFFFFFF);
        }
        assertThat(lote.vertexCount()).isEqualTo(30_000);
        // primeiro vértice do último retângulo: canto em x = 4999
        assertThat(lote.vertices()[29_994 * F]).isEqualTo(4999f);

        lote.clear();
        assertThat(lote.vertexCount()).isZero();
    }
}
