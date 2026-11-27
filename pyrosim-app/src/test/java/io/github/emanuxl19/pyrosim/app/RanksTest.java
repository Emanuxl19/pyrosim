package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class RanksTest {

    @Test
    void empatesRecebemOPostoMedio() {
        // ordem: 0,1 (1); 0,4 e 0,4 (2 e 3, média 2,5); 0,8 (4)
        assertThat(Ranks.average(new double[] {0.4, 0.1, 0.8, 0.4})).containsExactly(2.5, 1, 4, 2.5);
    }

    @Test
    void spearmanEhAPearsonDosPostos() {
        double[] x = {1, 2, 3, 4};

        assertThat(Ranks.spearman(x, new double[] {10, 20, 35, 90})).isCloseTo(1, within(1e-12));
        assertThat(Ranks.spearman(x, new double[] {9, 7, 5, 1})).isCloseTo(-1, within(1e-12));
        // postos de y: 1,5; 1,5; 3,5; 3,5. Covariância 4, variâncias 5 e 4: 4 / raiz(20)
        assertThat(Ranks.spearman(x, new double[] {1, 1, 2, 2})).isCloseTo(4 / Math.sqrt(20), within(1e-12));
    }
}
