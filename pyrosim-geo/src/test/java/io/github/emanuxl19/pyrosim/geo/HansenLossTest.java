package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HansenLossTest {

    @TempDir
    Path pasta;

    @Test
    void pecaDe10GrausEhNomeadaPeloCantoNoroeste() {
        // Careiro: entre 0 e 10 S, entre 60 e 50 W
        assertThat(HansenLoss.tileName(-3.387, -59.848)).isEqualTo("00N_060W");
        // Manaus fica a oeste de 60 W
        assertThat(HansenLoss.tileName(-3.10, -60.02)).isEqualTo("00N_070W");
        assertThat(HansenLoss.tileName(5.3, 2.0)).isEqualTo("10N_000E");
        assertThat(HansenLoss.tileName(-12.0, -0.5)).isEqualTo("10S_010W");
        // na borda, o ponto fica na peça ao norte e a leste dele
        assertThat(HansenLoss.tileName(0.0, -60.0)).isEqualTo("10N_060W");
    }

    @Test
    void enderecoDaPecaNaVersaoComPerdaAte2025() {
        assertThat(HansenLoss.url("00N_060W")).isEqualTo("https://storage.googleapis.com/earthenginepartners-hansen/"
                + "GFC-2025-v1.13/Hansen_GFC-2025-v1.13_lossyear_00N_060W.tif");
    }

    @Test
    void hectaresDePerdaPorAnoContamOsPixelsDaCaixa() throws IOException {
        // 8 x 8 pixels de 0,001 grau; o valor é o ano da perda menos 2000 (0 = sem perda)
        int[][] anos = new int[8][8];
        anos[3][3] = 23;
        anos[3][4] = 23;
        anos[4][3] = 25;
        anos[0][0] = 24; // fora da caixa
        double oeste = -59.9;
        double norte = -3.3;
        Path tiff = GeoTiffs.write(pasta.resolve("perda.tif"), anos, oeste, norte, 0.001, 0.001);
        // caixa com os centros das linhas 2 a 5 e das colunas 2 a 5; a leitura exige folga em volta
        double caixaNorte = norte - 0.002;
        double sul = norte - 0.006;
        double caixaOeste = oeste + 0.002;
        double leste = oeste + 0.006;
        LandCoverRaster raster = LandCoverRaster.read(tiff, sul, caixaNorte, caixaOeste, leste);

        double[] hectares = HansenLoss.hectaresByYear(raster, sul, caixaNorte, caixaOeste, leste);

        double latitude = (sul + caixaNorte) / 2;
        GeoGrid aqui = new GeoGrid(latitude, oeste, 1, 1, 1f);
        double pixel = 0.001 * aqui.metersPerDegreeLatitude() * 0.001 * aqui.metersPerDegreeLongitude() / 10_000;
        assertThat(hectares).hasSize(HansenLoss.LAST_YEAR - 2000 + 1);
        assertThat(hectares[23]).isCloseTo(2 * pixel, within(1e-9));
        assertThat(hectares[25]).isCloseTo(pixel, within(1e-9));
        assertThat(hectares[24]).isZero();
        // 16 pixels na caixa, 3 com perda
        assertThat(hectares[0]).isCloseTo(13 * pixel, within(1e-9));
    }
}
