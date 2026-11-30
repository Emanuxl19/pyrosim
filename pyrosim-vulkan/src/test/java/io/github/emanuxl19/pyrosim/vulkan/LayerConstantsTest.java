package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LayerConstantsTest {

    @Test
    void osDozeFloatsVaoNaOrdemDoShader() {
        // grid (largura, altura, opções, 0), smokeMap (ax, bx, ay, by), smokeGrid (largura, altura, 0, 0)
        float[] c = LayerConstants.of(500, 400, 8 | LayerConstants.SMOKE, new float[] {0.25f, -0.375f, 0.5f, 1.5f},
                125, 100);

        assertThat(c).containsExactly(500, 400, 8 | LayerConstants.SMOKE, 0, 0.25f, -0.375f, 0.5f, 1.5f, 125, 100, 0, 0);
        assertThat(c).hasSize(LayerConstants.FLOATS);
        assertThat(LayerConstants.FLOATS * Float.BYTES).as("cabe nos 128 bytes garantidos").isLessThanOrEqualTo(128);
    }

    @Test
    void semTransformacaoAFumacaFicaZerada() {
        float[] c = LayerConstants.of(2048, 2048, 1, null, 0, 0);

        assertThat(c).containsExactly(2048, 2048, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    @Test
    void transformacaoPrecisaDeQuatroNumeros() {
        assertThatThrownBy(() -> LayerConstants.of(10, 10, 0, new float[] {1, 2, 3}, 4, 4))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aGradeDaFumacaPrecisaDeUmBytePorCelulaECaberNoBuffer() {
        LayerConstants.checkSmoke(new byte[125 * 125], 125, 125);
        LayerConstants.checkSmoke(new byte[LayerConstants.SMOKE_CAPACITY], 256, 256);

        assertThatThrownBy(() -> LayerConstants.checkSmoke(new byte[10], 3, 3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LayerConstants.checkSmoke(new byte[257 * 256], 257, 256))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LayerConstants.checkSmoke(new byte[0], 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
