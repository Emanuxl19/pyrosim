package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import org.junit.jupiter.api.Test;

class SmokeVeilTest {

    @Test
    void semFumacaVisivelAteUmMicrogramaEParaEm085APartirDe300() {
        assertThat(SmokeVeil.opacity(0)).isZero();
        assertThat(SmokeVeil.opacity(1)).isZero();
        assertThat(SmokeVeil.opacity(-5)).isZero();
        assertThat(SmokeVeil.opacity(Double.NaN)).isZero();
        assertThat(SmokeVeil.opacity(300)).isEqualTo(Math.round(255 * 0.85f));
        assertThat(SmokeVeil.opacity(5000)).isEqualTo(Math.round(255 * 0.85f));
        // logarítmica: a raiz de 300 fica no meio do caminho
        assertThat(SmokeVeil.opacity(Math.sqrt(300))).isEqualTo((int) Math.round(255 * 0.85 / 2));
        assertThat(SmokeVeil.opacity(10)).isLessThan(SmokeVeil.opacity(30));
        assertThat(SmokeVeil.opacity(30)).isLessThan(SmokeVeil.opacity(100));
    }

    @Test
    void aFumacaEOPm25SaemDaEscalaEDoFundoDaFase30() {
        // ajuste da fase 30 contra os sensores PurpleAir em 2023–2025: fundo 16,87 µg/m³, escala 0,699
        assertThat(SmokeVeil.micrograms(2)).isCloseTo(1.398, within(1e-12));
        assertThat(SmokeVeil.pm25(2)).isCloseTo(16.87 + 1.398, within(1e-12));
    }

    @Test
    void codificaCadaCelulaComAOpacidadeDaFumacaDela() {
        // com a escala da fase 30 (0,699), 500 dá mais de 300 µg/m³ de fumaça: o véu no máximo
        byte[] veu = SmokeVeil.encode(new float[] {0, 2f, 500});

        assertThat(veu).hasSize(3);
        assertThat(veu[0] & 0xFF).isZero();
        assertThat(veu[1] & 0xFF).isEqualTo(SmokeVeil.opacity(SmokeVeil.micrograms(2f))).isPositive();
        assertThat(veu[2] & 0xFF).isEqualTo(Math.round(255 * 0.85f));
    }

    @Test
    void aTransformacaoLevaOCentroDeCadaCelulaAoMesmoPontoDaGradeDaFumaca() {
        GeoGrid fumaca = SmokeRun.mapGrid();
        GeoGrid[] camadas = {MapArea.MANAUS.grid, MapArea.CAREIRO.grid, RegionalMap.Ring.NEAR.grid,
                RegionalMap.Ring.FAR.grid};
        for (GeoGrid camada : camadas) {
            float[] t = SmokeVeil.transform(camada, fumaca);
            int[][] celulas = {{0, 0}, {camada.width() - 1, camada.height() - 1}, {camada.width() / 3,
                    camada.height() / 2}};
            for (int[] c : celulas) {
                double x = t[0] * c[0] + t[1];
                double y = t[2] * c[1] + t[3];
                // a transformação vai em float para o shader: 1e-4 grau é ~11 m, menos de 0,1% de uma célula de 16 km
                assertThat(fumaca.longitudeOf(x)).isCloseTo(camada.longitudeOf(c[0]), within(1e-4));
                assertThat(fumaca.latitudeOf(y)).isCloseTo(camada.latitudeOf(c[1]), within(1e-4));
            }
        }
    }

    @Test
    void oAnelDe2000KmCobreAGradeDaFumacaInteira() {
        float[] t = SmokeVeil.transform(RegionalMap.Ring.FAR.grid, SmokeRun.mapGrid());

        // 500 células de 4 km e 125 de 16 km: as bordas das duas grades coincidem
        assertThat(t[0] * -0.5 + t[1]).isCloseTo(-0.5, within(1e-3));
        assertThat(t[0] * 499.5 + t[1]).isCloseTo(124.5, within(1e-3));
    }
}
