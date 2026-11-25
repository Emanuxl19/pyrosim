package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class IgnitionSamplerTest {

    @Test
    void sorteiaCadaCelulaNaProporcaoDoPesoENuncaAsDePesoZero() {
        var sorteador = new IgnitionSampler(new double[] {0, 1, 0, 3});
        var rng = new SplittableRandom(2026);
        int[] contagem = new int[4];

        for (int i = 0; i < 20_000; i++) {
            contagem[sorteador.sample(rng)]++;
        }

        assertThat(contagem[0]).isZero();
        assertThat(contagem[2]).isZero();
        // peso 3 de 4: 75% das vezes (desvio-padrão de 0,3 ponto percentual com 20 mil sorteios)
        assertThat(contagem[3] / 20_000.0).isCloseTo(0.75, within(0.015));
    }

    @Test
    void mesmaSementeDaAMesmaSequencia() {
        var sorteador = new IgnitionSampler(new double[] {1, 2, 3, 4, 5});
        var a = new SplittableRandom(7);
        var b = new SplittableRandom(7);

        for (int i = 0; i < 100; i++) {
            assertThat(sorteador.sample(a)).isEqualTo(sorteador.sample(b));
        }
    }

    @Test
    void mapaSemPesoNaoTemOQueSortear() {
        assertThatThrownBy(() -> new IgnitionSampler(new double[] {0, 0, 0}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IgnitionSampler(new double[] {2, -1}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void quantidadeDoDiaArredondaParaCimaNaFracaoCertaDasVezes() {
        var rng = new SplittableRandom(11);
        int soma = 0;

        for (int i = 0; i < 20_000; i++) {
            int n = IgnitionSampler.count(2.3, rng);
            assertThat(n).isBetween(2, 3);
            soma += n;
        }

        // 2 sempre, mais 1 em 30% das vezes: média 2,3
        assertThat(soma / 20_000.0).isCloseTo(2.3, within(0.015));
        assertThat(IgnitionSampler.count(4.0, rng)).isEqualTo(4);
        assertThat(IgnitionSampler.count(0.0, rng)).isZero();
    }
}
