package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class SmokeViewRunTest {

    @Test
    void comparaOCampoNoPontoComAMediaExataDeCadaDia() {
        // 2 x 1 células; o ponto é o centro da célula 1: o campo vale 20 no dia 1 e 0 no dia 2
        GeoGrid g = new GeoGrid(-3.2, -59.94, 2, 1, 16_000f);
        SmokeMonth fumaca = new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 2), g,
                new float[][] {{0, 20}, {10, 0}}, new double[] {25, 0});

        double[][] c = SmokeViewRun.fieldVersusExact(fumaca, g.latitudeOf(0), g.longitudeOf(1));

        // [dia] = {campo, exato}; a diferença relativa média só conta os dias com fumaça no exato
        assertThat(c[0]).containsExactly(20, 25);
        assertThat(c[1]).containsExactly(0, 0);
        assertThat(SmokeViewRun.meanRelativeDifference(c)).isCloseTo(-0.2, within(1e-12));
    }

    @Test
    void semDiaComFumacaADiferencaNaoExiste() {
        assertThat(SmokeViewRun.meanRelativeDifference(new double[][] {{0, 0}})).isNaN();
    }

    @Test
    void oValorDaTabelaDaFase23UsaOAjusteContraOCams() {
        // fundo 16,5 + escala 6,584 × modelo, arredondado
        assertThat(SmokeViewRun.phase23CamsFit(0)).isEqualTo(17);
        assertThat(SmokeViewRun.phase23CamsFit(1.75)).isEqualTo(28);
    }
}
