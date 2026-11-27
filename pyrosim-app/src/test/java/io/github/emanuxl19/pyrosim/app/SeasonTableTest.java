package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class SeasonTableTest {

    @Test
    void anoExcluidoNaoEntraNoAjuste() {
        // 2001 e 2002 seguem y = exp(0,5 + 0,8 x) sem ruído; 2003 é lixo e fica de fora
        double[][] counts = new double[3][4];
        double[][][] features = new double[3][4][];
        for (int year = 0; year < 3; year++) {
            for (int d = 0; d < 4; d++) {
                double x = year + d / 2.0;
                features[year][d] = new double[] {x, 100 - x};
                counts[year][d] = year == 2 ? 1000 * (d % 2) : Math.exp(0.5 + 0.8 * x);
            }
        }
        var table = new SeasonTable(2001, counts, features);

        var fit = table.fit(new int[] {0}, List.of(2003));

        assertThat(fit.coefficients()).containsExactly(new double[] {0.5, 0.8}, within(1e-8));
    }

    @Test
    void previsaoUsaSoAsVariaveisEscolhidasDoAno() {
        double[][] counts = {{1, 2}, {3, 4}};
        double[][][] features = {{{0, 1}, {0, 2}}, {{0, 3}, {0, 4}}};
        var table = new SeasonTable(2010, counts, features);
        var fit = table.fit(new int[] {1}, List.of());

        double[] previsto = table.predict(fit, 2011, new int[] {1});

        assertThat(previsto[0]).isCloseTo(fit.predict(new double[] {3}), within(1e-12));
        assertThat(previsto[1]).isCloseTo(fit.predict(new double[] {4}), within(1e-12));
    }

    @Test
    void totalDoAnoEDeUmTrechoDeDias() {
        var table = new SeasonTable(2020, new double[][] {{1, 2, 3, 4}}, new double[][][] {{{}, {}, {}, {}}});

        assertThat(table.total(2020)).isEqualTo(10);
        assertThat(table.total(2020, 1, 3)).isEqualTo(5);
        assertThat(table.lastYear()).isEqualTo(2020);
    }

    @Test
    void mediaMovelDosDiasAteODia() {
        // janela de 3: no começo, a média dos dias que existem
        double[] media = SeasonTable.trailingMean(new double[] {3, 1, 2, 6, 4}, 3);

        assertThat(media).containsExactly(new double[] {3, 2, 2, 3, 4}, within(1e-12));
    }
}
