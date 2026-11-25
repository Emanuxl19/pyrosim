package io.github.emanuxl19.pyrosim.gpu;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.SpreadRule;
import io.github.emanuxl19.pyrosim.core.TestLandscapes;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Critério do README: a GPU calcula p em float, com exp e pow nativos e fma, então p difere da CPU nas últimas
 * casas. Partindo do mesmo estado, uma célula só pode ter destino diferente se o sorteio r caiu colado em p.
 */
class CpuGpuEquivalenceTest {

    private static final SpreadParameters PARAMS = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.3f);
    private static final Weather VENTO = new Weather(4f, -2f);
    private static final long SEMENTE = 99L;
    // a fórmula em float difere da double em até ~1e-6; 1e-4 dá folga e ainda é uma faixa estreitíssima de r
    private static final float EPSILON = 1e-4f;

    @BeforeAll
    static void exigeGpu() {
        assumeTrue(GpuSupport.isAvailable(), GpuSupport::describe);
    }

    @Test
    void umPassoDaGpuSoDifereDaCpuOndeOSorteioCaiColadoNaProbabilidade() {
        Landscape terreno = TestLandscapes.varied(256);
        FireSimulation cpu = new CpuFireEngine(terreno, VENTO, PARAMS, SEMENTE);
        acender(cpu);
        int celulasNaFrente = 0;
        int diferencas = 0;

        try (GpuFireEngine gpu = new GpuFireEngine(terreno, VENTO, PARAMS, SEMENTE)) {
            // ressincroniza a cada passo: a GPU sempre parte exatamente do estado da CPU
            for (int checkpoint = 0; checkpoint < 120; checkpoint++) {
                byte[] antes = cpu.snapshot();
                gpu.restore(antes, checkpoint);

                cpu.step();
                gpu.step();
                byte[] esperado = cpu.snapshot();
                byte[] obtido = gpu.snapshot();

                for (int i = 0; i < antes.length; i++) {
                    int x = i % terreno.width();
                    int y = i / terreno.width();
                    float p = SpreadRule.ignitionProbability(x, y, antes, terreno, VENTO, PARAMS);
                    if (p > 0f) {
                        celulasNaFrente++;
                    }
                    if (obtido[i] != esperado[i]) {
                        diferencas++;
                        float r = CounterRng.uniform(SEMENTE, checkpoint, i);
                        assertThat(Math.abs(r - p))
                                .as("passo %d, célula (%d, %d): r=%s, p=%s", checkpoint, x, y, r, p)
                                .isLessThan(EPSILON);
                    }
                }
            }
        }
        System.out.printf("um passo: %d células na frente comparadas, %d com destino diferente%n",
                celulasNaFrente, diferencas);
        assertThat(celulasNaFrente).isGreaterThan(20_000);
    }

    @Test
    void trajetoriasLongasTerminamComAMesmaAreaQueimada() {
        Landscape terreno = TestLandscapes.varied(256);
        for (long semente : new long[] {1L, 2L, 3L}) {
            FireSimulation cpu = new CpuFireEngine(terreno, VENTO, PARAMS, semente);
            try (GpuFireEngine gpu = new GpuFireEngine(terreno, VENTO, PARAMS, semente)) {
                acender(cpu);
                acender(gpu);
                int primeiraDivergencia = -1;
                for (int passo = 1; passo <= 250; passo++) {
                    cpu.step();
                    gpu.step();
                    if (primeiraDivergencia < 0 && !Arrays.equals(cpu.snapshot(), gpu.snapshot())) {
                        primeiraDivergencia = passo;
                    }
                }
                int areaCpu = atingidas(cpu.snapshot());
                int areaGpu = atingidas(gpu.snapshot());
                int celulasDiferentes = 0;
                byte[] a = cpu.snapshot();
                byte[] b = gpu.snapshot();
                for (int i = 0; i < a.length; i++) {
                    if (a[i] != b[i]) {
                        celulasDiferentes++;
                    }
                }
                System.out.printf("semente %d: área CPU %d, GPU %d células; %d diferentes; primeira divergência no passo %d%n",
                        semente, areaCpu, areaGpu, celulasDiferentes, primeiraDivergencia);
                assertThat(areaCpu).isGreaterThan(10_000);
                assertThat((double) Math.abs(areaGpu - areaCpu) / areaCpu).isLessThan(0.02);
            }
        }
    }

    private static void acender(FireSimulation motor) {
        motor.ignite(40, 200);
        motor.ignite(128, 128);
        motor.ignite(220, 30);
    }

    private static int atingidas(byte[] estado) {
        int total = 0;
        for (byte s : estado) {
            if (s == BURNING || s == BURNED) {
                total++;
            }
        }
        return total;
    }
}
