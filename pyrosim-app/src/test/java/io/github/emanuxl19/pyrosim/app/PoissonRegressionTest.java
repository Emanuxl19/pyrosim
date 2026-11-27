package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class PoissonRegressionTest {

    @Test
    void recuperaOsCoeficientesQuandoAMediaEhExatamenteExponencial() {
        // y = exp(0,5 + 1,2 x - 0,7 z), sem ruído
        double[][] x = new double[12][];
        double[] y = new double[12];
        for (int i = 0; i < 12; i++) {
            double a = i / 4.0;
            double b = (i % 3) - 1;
            x[i] = new double[] {a, b};
            y[i] = Math.exp(0.5 + 1.2 * a - 0.7 * b);
        }

        var modelo = PoissonRegression.fit(x, y);

        assertThat(modelo.coefficients()).containsExactly(new double[] {0.5, 1.2, -0.7}, within(1e-8));
        assertThat(modelo.predict(new double[] {1, 1})).isCloseTo(Math.exp(0.5 + 1.2 - 0.7), within(1e-8));
    }

    @Test
    void comContagensRuidosasOAjusteZeraAsEquacoesDeEscore() {
        // no máximo da verossimilhança de Poisson: soma de (y - mu) = 0 e soma de (y - mu) * x = 0
        double[][] x = {{0}, {1}, {2}, {3}, {4}, {5}, {6}, {7}};
        double[] y = {1, 0, 3, 2, 6, 4, 11, 9};

        var modelo = PoissonRegression.fit(x, y);

        double residuo = 0;
        double residuoVezesX = 0;
        for (int i = 0; i < y.length; i++) {
            double mu = modelo.predict(x[i]);
            residuo += y[i] - mu;
            residuoVezesX += (y[i] - mu) * x[i][0];
        }
        assertThat(residuo).isCloseTo(0, within(1e-9));
        assertThat(residuoVezesX).isCloseTo(0, within(1e-9));
    }

    @Test
    void semVariavelOInterceptoEhOLogDaMedia() {
        double[][] x = {{}, {}, {}, {}};
        double[] y = {0, 2, 3, 7};

        var modelo = PoissonRegression.fit(x, y);

        assertThat(modelo.coefficients()[0]).isCloseTo(Math.log(3), within(1e-10));
    }

    @Test
    void devianciaComparaContagemEMedia() {
        // 2 * [(0 - (0 - 1)) + (2 ln 2 - (2 - 1))] = 2 * (1 + 2 ln 2 - 1) = 4 ln 2
        assertThat(PoissonRegression.deviance(new double[] {0, 2}, new double[] {1, 1}))
                .isCloseTo(4 * Math.log(2), within(1e-12));
        // com a soma de (y - mu) diferente de zero: 2 * [(0 - (0 - 2)) + (2 ln 1 - 0)] = 4
        assertThat(PoissonRegression.deviance(new double[] {0, 2}, new double[] {2, 2})).isCloseTo(4, within(1e-12));
        assertThat(PoissonRegression.deviance(new double[] {3, 5}, new double[] {3, 5})).isZero();
    }
}
