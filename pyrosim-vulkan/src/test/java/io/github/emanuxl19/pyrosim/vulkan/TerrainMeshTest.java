package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Landscape;
import org.junit.jupiter.api.Test;

class TerrainMeshTest {

    private static final int F = TerrainMesh.FLOATS_PER_VERTEX;

    @Test
    void umVerticePorCelulaEDoisTriangulosPorQuadrado() {
        var mesh = TerrainMesh.build(Landscape.flat(3, 2, 10f, 1f, 0f), 1f);

        assertThat(mesh.vertexCount()).isEqualTo(6);
        assertThat(mesh.vertices()).hasSize(6 * F);
        assertThat(mesh.indexCount()).isEqualTo(2 * 1 * 6);
        assertThat(mesh.indices()).containsOnly(0, 1, 2, 3, 4, 5);
    }

    @Test
    void mapaCentradoNaOrigemComONorteEmMenosZ() {
        var terreno = Landscape.flat(3, 2, 10f, 1f, 0f);
        terreno.setElevation(0, 1, 7f);
        var mesh = TerrainMesh.build(terreno, 2f);
        float[] v = mesh.vertices();

        // célula (0, 0): canto sudoeste
        assertThat(v[0]).isEqualTo(-10f);
        assertThat(v[1]).isEqualTo(0f);
        assertThat(v[2]).isEqualTo(5f);
        // célula (0, 1): ao norte, z menor, e elevação 7 m exagerada 2x
        int norte = terreno.index(0, 1) * F;
        assertThat(v[norte + 2]).isEqualTo(-5f);
        assertThat(v[norte + 1]).isEqualTo(14f);
        // célula (2, 0): a leste, x maior
        assertThat(v[terreno.index(2, 0) * F]).isEqualTo(10f);
    }

    @Test
    void cadaVerticeCarregaASuaCelula() {
        var terreno = Landscape.flat(3, 2, 10f, 1f, 0f);
        float[] v = TerrainMesh.build(terreno, 1f).vertices();

        int i = terreno.index(2, 1) * F;
        assertThat(v[i + 6]).isEqualTo(2f);
        assertThat(v[i + 7]).isEqualTo(1f);
    }

    @Test
    void comPassoUmVerticeACadaNCelulasEAUltimaColunaSempreEntra() {
        // 10 x 5 com passo 4: colunas 0, 4, 8 e 9; linhas 0 e 4
        var mesh = TerrainMesh.build(Landscape.flat(10, 5, 30f, 1f, 0f), 1f, 4);
        float[] v = mesh.vertices();

        assertThat(mesh.vertexCount()).isEqualTo(4 * 2);
        assertThat(mesh.indexCount()).isEqualTo(3 * 1 * 6);
        float[] colunas = new float[4];
        for (int k = 0; k < 4; k++) {
            colunas[k] = v[k * F + 6];
        }
        assertThat(colunas).containsExactly(0f, 4f, 8f, 9f);
        // segunda linha de vértices: célula y = 4, a 120 m ao norte da primeira
        assertThat(v[4 * F + 7]).isEqualTo(4f);
        assertThat(v[2] - v[4 * F + 2]).isEqualTo(120f);
        // as posições continuam em metros, com o centro do mapa na origem
        assertThat(v[3 * F]).isEqualTo(4.5f * 30f);
    }

    @Test
    void comPassoAElevacaoEhAMediaDoBlocoEmVoltaDoVertice() {
        var terreno = Landscape.flat(9, 1, 30f, 1f, 0f);
        for (int x = 0; x < 9; x++) {
            terreno.setElevation(x, 0, x * 10f);
        }
        float[] v = TerrainMesh.build(terreno, 2f, 4).vertices();

        // vértice na coluna 4: média das colunas 2 a 6 = 40 m, exagerada 2x
        assertThat(v[F + 1]).isCloseTo(80f, within(1e-4f));
        // na borda, o bloco é cortado: colunas 0 a 2, média 10 m
        assertThat(v[1]).isCloseTo(20f, within(1e-4f));
    }

    @Test
    void filtroDeixaDeForaOsQuadradosDoBuracoEMantemOsVertices() {
        // 5 x 5 células: 16 quadrados; o buraco tira os 4 do meio (centros entre 1,5 e 2,5)
        var mesh = TerrainMesh.build(Landscape.flat(5, 5, 10f, 1f, 0f), 1f, 1,
                (cx, cy) -> cx >= 1.5f && cx <= 2.5f && cy >= 1.5f && cy <= 2.5f);

        assertThat(mesh.vertexCount()).isEqualTo(25);
        assertThat(mesh.indexCount()).isEqualTo(12 * 6);
        // o vértice do meio (2, 2) não aparece em nenhum triângulo
        assertThat(mesh.indices()).doesNotContain(2 * 5 + 2);
    }

    @Test
    void celulasAplainadasUsamAMediaLargaEORestoFicaComoEstava() {
        // 21 x 1: relevo em zigue-zague (0 e 40 m) só nas colunas 8 a 12, que são cidade
        var terreno = Landscape.flat(21, 1, 30f, 1f, 0f);
        for (int x = 8; x <= 12; x++) {
            terreno.setElevation(x, 0, x % 2 == 0 ? 40f : 0f);
        }
        java.util.function.IntPredicate cidade = i -> i >= 8 && i <= 12;

        float[] liso = TerrainMesh.build(terreno, 1f, 1, null, cidade, 10).vertices();
        float[] cru = TerrainMesh.build(terreno, 1f).vertices();

        // na coluna 10 (cidade): 5 das 11 células da janela de raio 5 são cidade, e a mistura vai dos 40 m crus
        // para a média de 21 colunas (3 x 40 m / 21) em 5/11
        assertThat(liso[10 * F + 1]).isCloseTo(40f + (120f / 21 - 40f) * 5 / 11, within(1e-4f));
        assertThat(cru[10 * F + 1]).isEqualTo(40f);
        // longe da cidade, o relevo não muda
        assertThat(liso[1]).isEqualTo(cru[1]);
        assertThat(liso[20 * F + 1]).isEqualTo(cru[20 * F + 1]);
    }

    @Test
    void terrenoPlanoTemNormalParaCima() {
        float[] v = TerrainMesh.build(Landscape.flat(4, 4, 10f, 1f, 0f), 1f).vertices();

        for (int i = 0; i < 16; i++) {
            assertThat(v[i * F + 3]).isEqualTo(0f);
            assertThat(v[i * F + 4]).isEqualTo(1f);
            assertThat(v[i * F + 5]).isEqualTo(0f);
        }
    }

    @Test
    void encostaSubindoParaLesteOlhaParaOesteESubindoParaONorteOlhaParaOSul() {
        var leste = Landscape.flat(3, 3, 10f, 1f, 0f);
        var norte = Landscape.flat(3, 3, 10f, 1f, 0f);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                leste.setElevation(x, y, x * 10f);
                norte.setElevation(x, y, y * 10f);
            }
        }
        int centro = 4 * F;

        float[] vl = TerrainMesh.build(leste, 1f).vertices();
        // 45 graus: normal (−1, 1, 0) / √2
        assertThat(vl[centro + 3]).isCloseTo(-0.7071f, within(1e-4f));
        assertThat(vl[centro + 4]).isCloseTo(0.7071f, within(1e-4f));
        assertThat(vl[centro + 5]).isCloseTo(0f, within(1e-6f));

        float[] vn = TerrainMesh.build(norte, 1f).vertices();
        // o sul é +z
        assertThat(vn[centro + 5]).isCloseTo(0.7071f, within(1e-4f));
    }

    @Test
    void osBlocosCobremTodosOsIndicesUmaVezEmSequencia() {
        // 200 x 130 vértices: 199 x 129 quadrados, em blocos de 64 x 64 quadrados -> 4 colunas e 3 linhas de blocos
        var mesh = TerrainMesh.build(Landscape.flat(200, 130, 10f, 1f, 0f), 1f);

        var blocos = mesh.tiles();
        assertThat(blocos).hasSize(4 * 3);
        int proximo = 0;
        for (TerrainMesh.Tile b : blocos) {
            assertThat(b.firstIndex()).isEqualTo(proximo);
            proximo += b.indexCount();
        }
        assertThat(proximo).isEqualTo(mesh.indexCount());
        assertThat(blocos.get(0).indexCount()).isEqualTo(TerrainMesh.TILE_QUADS * TerrainMesh.TILE_QUADS * 6);
        // o último bloco da primeira linha tem as 7 colunas que sobram; o da última linha, a linha que sobra
        assertThat(blocos.get(3).indexCount()).isEqualTo(7 * TerrainMesh.TILE_QUADS * 6);
        assertThat(blocos.get(11).indexCount()).isEqualTo(7 * 1 * 6);
    }

    @Test
    void cadaTrianguloCabeNaCaixaDoSeuBlocoEACaixaEJusta() {
        var terreno = Landscape.flat(150, 90, 30f, 1f, 0f);
        for (int y = 0; y < 90; y++) {
            for (int x = 0; x < 150; x++) {
                terreno.setElevation(x, y, (float) (40 * Math.sin(x * 0.1) + 25 * Math.cos(y * 0.07)));
            }
        }
        var mesh = TerrainMesh.build(terreno, 3f);
        float[] v = mesh.vertices();
        int[] indices = mesh.indices();

        for (TerrainMesh.Tile b : mesh.tiles()) {
            float minY = Float.MAX_VALUE;
            float maxY = -Float.MAX_VALUE;
            for (int k = b.firstIndex(); k < b.firstIndex() + b.indexCount(); k++) {
                int o = indices[k] * F;
                assertThat(v[o]).isBetween(b.minX(), b.maxX());
                assertThat(v[o + 1]).isBetween(b.minY(), b.maxY());
                assertThat(v[o + 2]).isBetween(b.minZ(), b.maxZ());
                minY = Math.min(minY, v[o + 1]);
                maxY = Math.max(maxY, v[o + 1]);
            }
            assertThat(b.minY()).isEqualTo(minY);
            assertThat(b.maxY()).isEqualTo(maxY);
        }
    }

    @Test
    void aCaixaPegaOCantoQueSoOUltimoQuadradoTem() {
        // 3 x 3 vértices, um bloco só; o canto nordeste (2, 2) é o único alto e só o último quadrado chega nele
        var terreno = Landscape.flat(3, 3, 10f, 1f, 0f);
        terreno.setElevation(2, 2, 50f);

        var bloco = TerrainMesh.build(terreno, 2f).tiles().get(0);

        assertThat(bloco.maxY()).isEqualTo(100f);
        assertThat(bloco.minY()).isEqualTo(0f);
    }

    @Test
    void blocoQueOBuracoEsvaziaNaoEntra() {
        // o buraco tira todos os quadrados com centro em x < 64: some a primeira coluna de blocos
        var mesh = TerrainMesh.build(Landscape.flat(129, 65, 10f, 1f, 0f), 1f, 1, (cx, cy) -> cx < 64);

        assertThat(mesh.tiles()).hasSize(1);
        assertThat(mesh.tiles().get(0).indexCount()).isEqualTo(mesh.indexCount());
        assertThat(mesh.tiles().get(0).minX()).isEqualTo(0f);
    }
}
