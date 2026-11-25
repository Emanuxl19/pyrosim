package io.github.emanuxl19.pyrosim.gpu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GpuProfilingTest {

    @BeforeAll
    static void exigeGpu() {
        assumeTrue(GpuSupport.isAvailable(), GpuSupport::describe);
    }

    @Test
    void motorComPerfilMedeKernelETransferenciasDoUltimoPasso() {
        var terreno = Landscape.flat(64, 64, 10f, 1f, 0f);
        try (var gpu = GpuFireEngine.profiled(terreno, Weather.calm(), SpreadParameters.DEFAULT, 1L)) {
            gpu.ignite(32, 32);

            gpu.step();
            GpuStepProfile perfil = gpu.lastProfile();

            assertThat(perfil.kernelNanos()).isPositive();
            assertThat(perfil.totalNanos()).isGreaterThanOrEqualTo(perfil.kernelNanos());
            // a cada passo o estado vai (64 x 64 bytes) e o próximo estado volta
            assertThat(perfil.bytesToDevice()).isGreaterThanOrEqualTo(64 * 64);
            assertThat(perfil.bytesToHost()).isGreaterThanOrEqualTo(64 * 64);
        }
    }

    @Test
    void motorSemPerfilNaoTemPerfil() {
        try (var gpu = new GpuFireEngine(Landscape.flat(8, 8, 10f, 1f, 0f), Weather.calm(), SpreadParameters.DEFAULT, 1L)) {
            gpu.step();

            assertThat(gpu.lastProfile()).isNull();
        }
    }
}
