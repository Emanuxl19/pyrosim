package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class GeoGridTest {

    // Careiro (AM): 512 x 512 células de 30 m, 15,36 km de lado
    private final GeoGrid grade = new GeoGrid(-3.387, -59.848, 512, 512, 30f);

    @Test
    void umGrauDeLatitudeTemUns110KmEDeLongitudeQuaseOMesmoPertoDoEquador() {
        // WGS84 a 3,4° S: 110,58 km por grau de latitude, 111,13 km por grau de longitude
        assertThat(grade.metersPerDegreeLatitude()).isCloseTo(110_578, within(5.0));
        assertThat(grade.metersPerDegreeLongitude()).isCloseTo(111_125, within(5.0));
    }

    @Test
    void oCentroDaGradeCaiNoCentroGeografico() {
        assertThat(grade.latitudeOf(255.5)).isCloseTo(-3.387, within(1e-9));
        assertThat(grade.longitudeOf(255.5)).isCloseTo(-59.848, within(1e-9));
    }

    @Test
    void yCresceParaONorteEXParaOLeste() {
        assertThat(grade.latitudeOf(511)).isGreaterThan(grade.latitudeOf(0));
        assertThat(grade.longitudeOf(511)).isGreaterThan(grade.longitudeOf(0));
        // uma célula a mais = 30 m
        double grausPorCelula = 30 / grade.metersPerDegreeLatitude();
        assertThat(grade.latitudeOf(11) - grade.latitudeOf(10)).isCloseTo(grausPorCelula, within(1e-12));
    }

    @Test
    void ida_e_voltaEntreCelulaECoordenada() {
        for (int[] c : new int[][] {{0, 0}, {511, 511}, {100, 400}, {256, 3}}) {
            var celula = grade.cellOf(grade.latitudeOf(c[1]), grade.longitudeOf(c[0]));

            assertThat(celula).hasValueSatisfying(cell -> {
                assertThat(cell.x()).isEqualTo(c[0]);
                assertThat(cell.y()).isEqualTo(c[1]);
            });
        }
    }

    @Test
    void coordenadaForaDaGradeNaoTemCelula() {
        assertThat(grade.cellOf(-3.387, -59.0)).isEmpty();
        assertThat(grade.cellOf(-2.0, -59.848)).isEmpty();
    }

    @Test
    void limitesCobremAsBordasDasCelulas() {
        double meia = 15 / grade.metersPerDegreeLatitude();

        assertThat(grade.south()).isCloseTo(grade.latitudeOf(0) - meia, within(1e-12));
        assertThat(grade.north()).isCloseTo(grade.latitudeOf(511) + meia, within(1e-12));
        assertThat(grade.east() - grade.west()).isCloseTo(512 * 30 / grade.metersPerDegreeLongitude(), within(1e-12));
    }
}
