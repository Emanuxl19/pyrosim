package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class FirePersistenceTest {

    @Test
    void umFocoViraUmMorroQueSomaUmECaiComADistancia() {
        // grade 21 x 21, foco no centro (10, 10), sigma de 2 células
        double[] densidade = FirePersistence.density(21, 21, List.of(10 * 21 + 10), 2);

        assertThat(Arrays.stream(densidade).sum()).isCloseTo(1.0, within(1e-6));
        double centro = densidade[10 * 21 + 10];
        assertThat(centro).isGreaterThan(densidade[10 * 21 + 11]);
        assertThat(densidade[10 * 21 + 11]).isGreaterThan(densidade[10 * 21 + 12]);
        // simétrico nas quatro direções
        assertThat(densidade[10 * 21 + 9]).isCloseTo(densidade[10 * 21 + 11], within(1e-15));
        assertThat(densidade[9 * 21 + 10]).isCloseTo(densidade[11 * 21 + 10], within(1e-15));
        assertThat(densidade[9 * 21 + 10]).isCloseTo(densidade[10 * 21 + 11], within(1e-15));
        // gaussiana 2D: uma célula ao lado vale exp(-1 / (2 sigma^2)) do centro
        assertThat(densidade[10 * 21 + 11] / centro).isCloseTo(Math.exp(-1.0 / 8), within(1e-3));
    }

    @Test
    void doisFocosSomamOsMorrosDeCadaUm() {
        double[] a = FirePersistence.density(15, 9, List.of(3 * 15 + 4), 1.5);
        double[] b = FirePersistence.density(15, 9, List.of(5 * 15 + 10), 1.5);
        double[] juntos = FirePersistence.density(15, 9, List.of(3 * 15 + 4, 5 * 15 + 10), 1.5);

        for (int i = 0; i < juntos.length; i++) {
            assertThat(juntos[i]).isCloseTo(a[i] + b[i], within(1e-12));
        }
    }

    @Test
    void sigmaMenorConcentraODescontoPerto() {
        double[] estreito = FirePersistence.density(21, 21, List.of(10 * 21 + 10), 1);
        double[] largo = FirePersistence.density(21, 21, List.of(10 * 21 + 10), 4);

        assertThat(estreito[10 * 21 + 10]).isGreaterThan(largo[10 * 21 + 10]);
        assertThat(estreito[10 * 21 + 18]).isLessThan(largo[10 * 21 + 18]);
    }

    @Test
    void recorteTiraAMargemEMantemAsCelulasAlinhadas() {
        // grade 6 x 5 com margem 1 vira 4 x 3; a célula (x, y) do recorte é a (x + 1, y + 1) da grade grande
        double[] grande = new double[6 * 5];
        for (int i = 0; i < grande.length; i++) {
            grande[i] = i;
        }

        double[] recorte = FirePersistence.crop(grande, 6, 1, 4, 3);

        assertThat(recorte).hasSize(12);
        assertThat(recorte[0]).isEqualTo(grande[1 * 6 + 1]);
        assertThat(recorte[3]).isEqualTo(grande[1 * 6 + 4]);
        assertThat(recorte[2 * 4 + 3]).isEqualTo(grande[3 * 6 + 4]);
    }
}
