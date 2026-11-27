package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GridRasterTest {

    // grade de 20 x 10 células de 30 m
    private final GeoGrid grade = new GeoGrid(-3.1, -60.0, 20, 10, 30f);

    private double lat(double y) {
        return grade.latitudeOf(y);
    }

    private double lon(double x) {
        return grade.longitudeOf(x);
    }

    @Test
    void linhaMarcaAsCelulasPorOndePassaSemBuracos() {
        byte[] mapa = new byte[20 * 10];

        GridRaster.line(mapa, grade, new double[] {lat(2), lat(2)}, new double[] {lon(1), lon(15)}, (byte) 3, 1);

        for (int x = 1; x <= 15; x++) {
            assertThat(mapa[2 * 20 + x]).as("x = %d", x).isEqualTo((byte) 3);
        }
        assertThat(mapa[2 * 20]).isZero();
        assertThat(mapa[3 * 20 + 5]).isZero();
    }

    @Test
    void linhaDiagonalFicaConectadaELarguraDoisMarcaAVizinha() {
        byte[] mapa = new byte[20 * 10];

        GridRaster.line(mapa, grade, new double[] {lat(0), lat(9)}, new double[] {lon(0), lon(9)}, (byte) 3, 1);

        int marcadas = 0;
        for (byte b : mapa) {
            marcadas += b != 0 ? 1 : 0;
        }
        assertThat(mapa[0]).isEqualTo((byte) 3);
        assertThat(mapa[9 * 20 + 9]).isEqualTo((byte) 3);
        // de (0, 0) a (9, 9): pelo menos uma célula por linha e por coluna
        assertThat(marcadas).isGreaterThanOrEqualTo(10);

        byte[] larga = new byte[20 * 10];
        GridRaster.line(larga, grade, new double[] {lat(5), lat(5)}, new double[] {lon(2), lon(8)}, (byte) 4, 2);
        assertThat(larga[5 * 20 + 4]).isEqualTo((byte) 4);
        assertThat(larga[6 * 20 + 4] != 0 || larga[4 * 20 + 4] != 0).as("a largura 2 pega uma linha vizinha").isTrue();
    }

    @Test
    void codigoMaiorGanhaECodigoMenorNaoApaga() {
        byte[] mapa = new byte[20 * 10];

        GridRaster.line(mapa, grade, new double[] {lat(3), lat(3)}, new double[] {lon(0), lon(10)}, (byte) 4, 1);
        GridRaster.line(mapa, grade, new double[] {lat(0), lat(9)}, new double[] {lon(5), lon(5)}, (byte) 3, 1);

        // no cruzamento fica a via principal (4); no resto da coluna, a rua (3)
        assertThat(mapa[3 * 20 + 5]).isEqualTo((byte) 4);
        assertThat(mapa[7 * 20 + 5]).isEqualTo((byte) 3);
    }

    @Test
    void poligonoPreencheODentroPeloCentroDaCelula() {
        byte[] mapa = new byte[20 * 10];
        // retângulo de x 2 a 6 e y 1 a 4 (bordas no meio das células vizinhas)
        double[] lats = {lat(0.5), lat(0.5), lat(4.5), lat(4.5), lat(0.5)};
        double[] lons = {lon(1.5), lon(6.5), lon(6.5), lon(1.5), lon(1.5)};

        GridRaster.polygon(mapa, grade, lats, lons, (byte) 1);

        int dentro = 0;
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 20; x++) {
                if (mapa[y * 20 + x] == 1) {
                    dentro++;
                    assertThat(x).isBetween(2, 6);
                    assertThat(y).isBetween(1, 4);
                }
            }
        }
        assertThat(dentro).isEqualTo(5 * 4);
    }

    @Test
    void poligonoNaoApagaUmaRuaJaDesenhada() {
        byte[] mapa = new byte[20 * 10];
        GridRaster.line(mapa, grade, new double[] {lat(2), lat(2)}, new double[] {lon(0), lon(19)}, (byte) 3, 1);

        GridRaster.polygon(mapa, grade, new double[] {lat(0.5), lat(0.5), lat(4.5), lat(4.5)},
                new double[] {lon(1.5), lon(6.5), lon(6.5), lon(1.5)}, (byte) 1);

        assertThat(mapa[2 * 20 + 4]).isEqualTo((byte) 3);
        assertThat(mapa[3 * 20 + 4]).isEqualTo((byte) 1);
    }
}
