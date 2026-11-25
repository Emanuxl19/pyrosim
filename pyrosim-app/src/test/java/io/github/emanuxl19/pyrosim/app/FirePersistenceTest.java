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
    void topoSaoAsCelulasDeMaiorNotaEFracaoDoPesoQueCaiNelas() {
        double[] notas = {5, 1, 9, 3, 7, 2, 8, 4, 6, 0};

        boolean[] topo = FirePersistence.top(notas, 0.2);

        // 20% de 10 células: as duas de nota maior, 9 (índice 2) e 8 (índice 6)
        assertThat(topo).containsExactly(false, false, true, false, false, false, true, false, false, false);
        double[] pesos = {1, 1, 3, 1, 1, 1, 1, 1, 1, 0};
        // peso no topo: 3 + 1 = 4 de 11
        assertThat(FirePersistence.topShare(pesos, topo)).isCloseTo(4.0 / 11, within(1e-12));
    }

    @Test
    void expoenteConcentraOPesoAteAFracaoPedidaNoTopo() {
        // 8 células de densidade 1 e 2 de densidade 2 (o topo de 20%)
        double[] densidade = {1, 1, 1, 1, 1, 1, 1, 1, 2, 2};
        double[] mascara = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
        boolean[] topo = FirePersistence.top(densidade, 0.2);

        // fração no topo com expoente g: 2 * 2^g / (8 + 2 * 2^g); vale 1/2 quando 2^g = 4
        double gamma = FirePersistence.exponentFor(densidade, mascara, topo, 0.5);

        assertThat(gamma).isCloseTo(2.0, within(1e-6));
        assertThat(FirePersistence.topShare(FirePersistence.sharpen(densidade, mascara, gamma), topo))
                .isCloseTo(0.5, within(1e-9));
        // a máscara zera o peso de quem não queima, mesmo no topo
        assertThat(FirePersistence.sharpen(densidade, new double[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 0}, 2)[9]).isZero();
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
