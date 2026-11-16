package io.github.emanuxl19.pyrosim.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class CounterRngTest {

    private static final int AMOSTRAS = 100_000;

    // erro padrão da correlação com 100 mil amostras ~0,003; 0,02 é ~6 desvios
    private static final double CORRELACAO_MAXIMA = 0.02;

    @Test
    void mesmaEntradaGeraOMesmoValor() {
        assertThat(CounterRng.uniform(42L, 7, 1234)).isEqualTo(CounterRng.uniform(42L, 7, 1234));
    }

    @Test
    void cadaArgumentoAlteraOValor() {
        float base = CounterRng.uniform(42L, 7, 1234);

        assertThat(CounterRng.uniform(43L, 7, 1234)).isNotEqualTo(base);
        assertThat(CounterRng.uniform(42L + (1L << 32), 7, 1234)).isNotEqualTo(base);
        assertThat(CounterRng.uniform(42L, 8, 1234)).isNotEqualTo(base);
        assertThat(CounterRng.uniform(42L, 7, 1235)).isNotEqualTo(base);
    }

    @Test
    void valoresFicamEntreZeroEUmExclusivo() {
        float menor = Float.MAX_VALUE;
        float maior = -Float.MAX_VALUE;
        for (int cell = 0; cell < AMOSTRAS; cell++) {
            float v = CounterRng.uniform(0L, 0, cell);
            menor = Math.min(menor, v);
            maior = Math.max(maior, v);
        }

        assertThat(menor).isGreaterThanOrEqualTo(0f);
        assertThat(maior).isLessThan(1f);
    }

    @Test
    void distribuicaoEhUniforme() {
        int[] faixas = new int[10];
        for (int cell = 0; cell < AMOSTRAS; cell++) {
            faixas[(int) (CounterRng.uniform(2026L, 3, cell) * 10)]++;
        }

        // desvio padrão por faixa ~95; 500 é mais de 5 desvios
        for (int contagem : faixas) {
            assertThat(contagem).isCloseTo(AMOSTRAS / 10, within(500));
        }
    }

    @Test
    void celulasVizinhasNaoSaoCorrelacionadas() {
        float[] a = new float[AMOSTRAS];
        float[] b = new float[AMOSTRAS];
        for (int i = 0; i < AMOSTRAS; i++) {
            a[i] = CounterRng.uniform(99L, 5, i);
            b[i] = CounterRng.uniform(99L, 5, i + 1);
        }

        assertThat(correlacao(a, b)).isCloseTo(0.0, within(CORRELACAO_MAXIMA));
    }

    @Test
    void passosConsecutivosNaoSaoCorrelacionados() {
        float[] a = new float[AMOSTRAS];
        float[] b = new float[AMOSTRAS];
        for (int step = 0; step < AMOSTRAS; step++) {
            a[step] = CounterRng.uniform(99L, step, 777);
            b[step] = CounterRng.uniform(99L, step + 1, 777);
        }

        assertThat(correlacao(a, b)).isCloseTo(0.0, within(CORRELACAO_MAXIMA));
    }

    private static double correlacao(float[] a, float[] b) {
        double mediaA = 0;
        double mediaB = 0;
        for (int i = 0; i < a.length; i++) {
            mediaA += a[i];
            mediaB += b[i];
        }
        mediaA /= a.length;
        mediaB /= b.length;

        double cov = 0;
        double varA = 0;
        double varB = 0;
        for (int i = 0; i < a.length; i++) {
            double da = a[i] - mediaA;
            double db = b[i] - mediaB;
            cov += da * db;
            varA += da * da;
            varB += db * db;
        }
        return cov / Math.sqrt(varA * varB);
    }
}
