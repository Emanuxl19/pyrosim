package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class RocTest {

    @Test
    void separacaoPerfeitaDaUmEInvertidaDaZero() {
        boolean[] queimou = {false, false, true, true};

        assertThat(Roc.auc(new double[] {0.1, 0.2, 0.7, 0.9}, queimou)).isEqualTo(1.0);
        assertThat(Roc.auc(new double[] {0.9, 0.7, 0.2, 0.1}, queimou)).isEqualTo(0.0);
        assertThat(Roc.auc(new double[] {0.5, 0.5, 0.5, 0.5}, queimou)).isEqualTo(0.5);
    }

    @Test
    void empateEntrePositivoENegativoValeMeio() {
        // pares (positivo, negativo): 0,4 x 0,1 = 1; 0,4 x 0,4 = 1/2; 0,8 x 0,1 = 1; 0,8 x 0,4 = 1
        double[] notas = {0.1, 0.4, 0.4, 0.8};
        boolean[] queimou = {false, true, false, true};

        assertThat(Roc.auc(notas, queimou)).isCloseTo(3.5 / 4, within(1e-12));
    }

    @Test
    void precisaDePositivosEDeNegativos() {
        assertThatThrownBy(() -> Roc.auc(new double[] {1, 2}, new boolean[] {true, true}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Roc.auc(new double[] {1, 2}, new boolean[] {false, false}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
