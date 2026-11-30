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
    void oErroAbsolutoNaoDeixaOsDiasSeCancelarem() {
        // um dia 50% acima e outro 50% abaixo: a média com sinal dá zero, a absoluta dá 50%
        double[][] c = {{15, 10}, {5, 10}, {0, 0}};

        assertThat(SmokeViewRun.meanRelativeDifference(c)).isCloseTo(0, within(1e-12));
        assertThat(SmokeViewRun.meanAbsoluteRelativeDifference(c)).isCloseTo(0.5, within(1e-12));
        assertThat(SmokeViewRun.meanAbsoluteRelativeDifference(new double[][] {{0, 0}})).isNaN();
    }

    @Test
    void aMediaDoMesComparaOCampoMedioComOExatoMedio() {
        // o véu do "mês inteiro" é a média dos campos: (15 + 3) / 2 contra (10 + 10) / 2
        double[][] c = {{15, 10}, {3, 10}};

        assertThat(SmokeViewRun.monthMeanDifference(c)).isCloseTo(-0.1, within(1e-12));
        assertThat(SmokeViewRun.monthMeanDifference(new double[][] {{1, 0}})).isNaN();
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

    @Test
    void aMaiorDiferencaDeUmPontoEDivididaPeloMaximoDoCampoDeReferencia() {
        float[] referencia = {0, 2, 4};

        assertThat(SmokeViewRun.maxRelativeDifference(new float[] {0.001f, 2, 4}, referencia))
                .isCloseTo(0.00025, within(1e-9));
        assertThat(SmokeViewRun.maxRelativeDifference(new float[] {0, 2, 3}, referencia)).isCloseTo(0.25, within(1e-9));
        assertThat(SmokeViewRun.maxRelativeDifference(referencia.clone(), referencia)).isZero();
        assertThat(SmokeViewRun.maxRelativeDifference(new float[2], new float[2])).isZero();
        assertThat(SmokeViewRun.maxRelativeDifference(new float[] {1, 0}, new float[2])).isInfinite();
    }

    @Test
    void doisMesesSaoIguaisSoComTodosOsCamposEManausIguaisBitABit() {
        GeoGrid g = new GeoGrid(-3.2, -59.94, 2, 1, 16_000f);
        YearMonth nov = YearMonth.of(2026, 11);
        SmokeMonth a = new SmokeMonth(nov, nov.atDay(2), g, new float[][] {{1, 2}, {3, 4}}, new double[] {0.5, 0.25});
        SmokeMonth igual = new SmokeMonth(nov, nov.atDay(2), g, new float[][] {{1, 2}, {3, 4}},
                new double[] {0.5, 0.25});
        SmokeMonth outroCampo = new SmokeMonth(nov, nov.atDay(2), g, new float[][] {{1, 2}, {3, Math.nextUp(4f)}},
                new double[] {0.5, 0.25});
        SmokeMonth outroManaus = new SmokeMonth(nov, nov.atDay(2), g, new float[][] {{1, 2}, {3, 4}},
                new double[] {0.5, Math.nextUp(0.25)});
        SmokeMonth umDia = new SmokeMonth(nov, nov.atDay(1), g, new float[][] {{1, 2}}, new double[] {0.5});

        assertThat(SmokeViewRun.sameMonth(a, igual)).isTrue();
        assertThat(SmokeViewRun.sameMonth(a, outroCampo)).isFalse();
        assertThat(SmokeViewRun.sameMonth(a, outroManaus)).isFalse();
        assertThat(SmokeViewRun.sameMonth(a, umDia)).isFalse();
    }
}
