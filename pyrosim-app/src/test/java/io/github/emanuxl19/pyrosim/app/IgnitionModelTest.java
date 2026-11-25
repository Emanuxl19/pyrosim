package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class IgnitionModelTest {

    @Test
    void bordaEhOndeUmaCelulaVeFlorestaENaoFlorestaQueimavelPorPerto() {
        // linha de 7 células: 3 de floresta (10), 4 de pasto (30); raio 1
        byte[] classes = {10, 10, 10, 30, 30, 30, 30};

        int[] categorias = IgnitionModel.categories(classes, 7, 1, 1);

        assertThat(categorias[0]).isEqualTo(IgnitionModel.category(10, false));
        assertThat(categorias[2]).isEqualTo(IgnitionModel.category(10, true));
        assertThat(categorias[3]).isEqualTo(IgnitionModel.category(30, true));
        assertThat(categorias[6]).isEqualTo(IgnitionModel.category(30, false));
    }

    @Test
    void taxaDeCadaCategoriaVemDosFocosDeTreino() {
        // 10 células na categoria A (0) e 10 na B (1); 6 focos em A e 1 em B
        int[] categorias = new int[20];
        for (int i = 10; i < 20; i++) {
            categorias[i] = 1;
        }
        var modelo = IgnitionModel.train(categorias, List.of(0, 1, 2, 3, 4, 5, 15));

        assertThat(modelo.score(0)).isGreaterThan(modelo.score(15));
        // com suavização de Laplace: (6 + 1) / (10 + 2) e (1 + 1) / (10 + 2)
        assertThat(modelo.score(0)).isCloseTo(7.0 / 12, within(1e-12));
        assertThat(modelo.score(15)).isCloseTo(2.0 / 12, within(1e-12));
    }

    @Test
    void focosDeTesteNaCategoriaMaisProvavelDaoAucELiftAltos() {
        int[] categorias = new int[20];
        for (int i = 10; i < 20; i++) {
            categorias[i] = 1;
        }
        var modelo = IgnitionModel.train(categorias, List.of(0, 1, 2, 3, 4, 5, 15));

        var bom = modelo.evaluate(List.of(7, 8, 9));
        // todos os focos de teste estão na metade com nota maior: AUC = (10 abaixo + 10/2 empatadas) / 20
        assertThat(bom.auc()).isCloseTo(0.75, within(1e-12));
        // os 20% do topo são 4 das 10 células empatadas de A, com 40% dos focos de teste: lift 0,4 / 0,2
        assertThat(bom.liftTop20()).isCloseTo(2.0, within(1e-12));

        var ruim = modelo.evaluate(List.of(12, 13, 14));
        assertThat(ruim.auc()).isCloseTo(0.25, within(1e-12));
        assertThat(ruim.liftTop20()).isZero();
    }

    @Test
    void categoriasComMesmaTaxaEmpatamMesmoComFocosDeTesteEmApenasUmaDelas() {
        var modelo = IgnitionModel.train(new int[] {0, 0, 1, 1}, List.of(0, 2));

        var resultado = modelo.evaluate(List.of(1));

        assertThat(resultado.auc()).isCloseTo(0.5, within(1e-12));
        assertThat(resultado.liftTop20()).isCloseTo(1.0, within(1e-12));
    }

    @Test
    void notaContinuaPorCelulaTambemEhAvaliada() {
        // 4 células com notas crescentes; o foco de teste está na de nota mais alta
        double[] notas = {0.1, 0.2, 0.3, 0.4};

        var resultado = IgnitionModel.evaluate(notas, List.of(3));

        // 3 células abaixo e ela mesma pela metade: (3 + 0,5) / 4
        assertThat(resultado.auc()).isCloseTo(0.875, within(1e-12));
        // o topo de 20% são 0,8 célula, toda dentro da célula do foco: 0,8 / 1 / 0,2
        assertThat(resultado.liftTop20()).isCloseTo(4.0, within(1e-12));
    }

    @Test
    void focoComCelulaInteiraNoTopoContaUmaVezSo() {
        // 10 notas distintas; o topo de 20% são as 2 células de nota maior, e o foco está na mais alta
        double[] notas = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};

        var resultado = IgnitionModel.evaluate(notas, List.of(9));

        assertThat(resultado.auc()).isCloseTo(0.95, within(1e-12));
        // todo foco no topo dá o lift máximo, 1 / 0,2
        assertThat(resultado.liftTop20()).isCloseTo(5.0, within(1e-12));
    }

    @Test
    void notasIguaisEmCelulasDiferentesEmpatam() {
        double[] notas = {0.5, 0.5, 0.1, 0.1};

        var resultado = IgnitionModel.evaluate(notas, List.of(0));

        // 2 abaixo e 2 empatadas: (2 + 1) / 4
        assertThat(resultado.auc()).isCloseTo(0.75, within(1e-12));
        // topo de 0,8 célula dentro do grupo empatado de 2 células: 0,4 do foco, lift 0,4 / 0,2
        assertThat(resultado.liftTop20()).isCloseTo(2.0, within(1e-12));
    }
}
