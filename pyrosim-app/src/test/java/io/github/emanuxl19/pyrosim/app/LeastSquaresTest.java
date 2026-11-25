package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class LeastSquaresTest {

    @Test
    void recuperaARetaQuandoNaoHaRuido() {
        // y = 2 + 3a - b
        double[][] x = {{0, 0}, {1, 0}, {0, 1}, {2, 1}, {1, 3}};
        double[] y = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            y[i] = 2 + 3 * x[i][0] - x[i][1];
        }

        var reta = LeastSquares.fit(x, y);

        assertThat(reta.coefficients()).containsExactly(new double[] {2, 3, -1}, within(1e-10));
        assertThat(reta.predict(new double[] {1, 1})).isCloseTo(4, within(1e-10));
    }

    @Test
    void comRuidoOsResiduosSomamZeroENaoCorrelacionamComAVariavel() {
        double[][] x = {{0}, {1}, {2}, {3}, {4}, {5}};
        double[] y = {1.2, 2.9, 5.3, 6.8, 9.4, 10.6};

        var reta = LeastSquares.fit(x, y);

        double soma = 0;
        double vezesX = 0;
        for (int i = 0; i < y.length; i++) {
            double r = y[i] - reta.predict(x[i]);
            soma += r;
            vezesX += r * x[i][0];
        }
        assertThat(soma).isCloseTo(0, within(1e-10));
        assertThat(vezesX).isCloseTo(0, within(1e-10));
    }

    @Test
    void deixarUmDeForaPreveCadaPontoSemEle() {
        // sem variável, a previsão de cada ponto é a média dos outros
        double[][] x = {{}, {}, {}, {}};
        double[] y = {1, 2, 3, 6};

        double[] previsto = LeastSquares.leaveOneOut(x, y);

        assertThat(previsto).containsExactly(new double[] {11.0 / 3, 10.0 / 3, 3, 2}, within(1e-12));
    }
}
