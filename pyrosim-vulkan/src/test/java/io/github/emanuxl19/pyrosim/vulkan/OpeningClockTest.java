package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OpeningClockTest {

    @Test
    void somaOTempoDeCadaCategoriaNaOrdemEmQueApareceu() {
        long[] agora = {0};
        OpeningClock relogio = new OpeningClock(() -> agora[0]);

        long t = relogio.start();
        agora[0] = 300_000_000L;
        relogio.add("shaders", t);
        t = relogio.start();
        agora[0] = 400_000_000L;
        relogio.add("pipelines", t);
        t = relogio.start();
        agora[0] = 550_000_000L;
        relogio.add("shaders", t);

        assertThat(relogio.seconds("shaders")).isEqualTo(0.45, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(relogio.seconds("pipelines")).isEqualTo(0.1, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(relogio.seconds("swapchain")).isZero();
        assertThat(relogio.describe()).isEqualTo("vulkan por dentro: shaders 0.45 s | pipelines 0.10 s");
    }

    @Test
    void semNadaContadoADescricaoDizQueEstaVazia() {
        assertThat(new OpeningClock(() -> 0L).describe()).isEqualTo("vulkan por dentro: nada contado");
    }
}
