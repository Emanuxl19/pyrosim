package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class SmokeCalibrationTest {

    private static final double NA = Double.NaN;
    /** O modelo e os sensores com ruído: correlação abaixo de 1. */
    private static final double[] MODELO = {1, 2, 3, 4, 5, NA, 6};
    private static final double[] MEDIDO = {20, 18, 35, 30, 50, 99, 44};

    @Test
    void osMinimosQuadradosSaoOsDaFase23() {
        SmokeCalibration.Fit f = SmokeCalibration.leastSquares(MODELO, MEDIDO);
        double[] fase23 = SmokeRun.fit(MODELO, MEDIDO);

        assertThat(f.background()).isEqualTo(fase23[0]);
        assertThat(f.scale()).isEqualTo(fase23[1]);
    }

    @Test
    void oEixoMaiorReduzidoTemAEscalaDaRazaoDosDesviosEAsMediasIguais() {
        SmokeCalibration.Fit f = SmokeCalibration.reducedMajorAxis(MODELO, MEDIDO);

        // os pares com valor: modelo 1..6 sem o NaN, medido sem o 99
        double[] x = {1, 2, 3, 4, 5, 6};
        double[] y = {20, 18, 35, 30, 50, 44};
        double mx = 3.5;
        double my = (20 + 18 + 35 + 30 + 50 + 44) / 6.0;
        double vx = 0;
        double vy = 0;
        for (int i = 0; i < 6; i++) {
            vx += (x[i] - mx) * (x[i] - mx);
            vy += (y[i] - my) * (y[i] - my);
        }
        assertThat(f.scale()).isCloseTo(Math.sqrt(vy / vx), within(1e-12));
        assertThat(f.background() + f.scale() * mx).isCloseTo(my, within(1e-12));
        // não encolhe: a escala é a dos mínimos quadrados dividida pela correlação
        double r = SmokeRun.pearson(MODELO, MEDIDO);
        assertThat(f.scale()).isCloseTo(SmokeCalibration.leastSquares(MODELO, MEDIDO).scale() / r, within(1e-9));
    }

    @Test
    void comCorrelacaoNegativaAEscalaFicaNegativa() {
        SmokeCalibration.Fit f = SmokeCalibration.reducedMajorAxis(new double[] {1, 2, 3}, new double[] {30, 20, 15});

        assertThat(f.scale()).isNegative();
    }

    @Test
    void oAjusteViraPrevisao() {
        SmokeCalibration.Fit f = new SmokeCalibration.Fit(15.6, 15.04);

        assertThat(f.apply(new double[] {0, 2, NA})).containsExactly(15.6, 15.6 + 30.08, NA);
    }
}
