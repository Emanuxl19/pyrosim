package io.github.emanuxl19.pyrosim.benchmark;

import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.TestLandscapes;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuStepProfile;

/**
 * Para onde vai o tempo de um passo na GPU: kernel, envio do estado, retorno do próximo estado e o resto
 * (despacho e a cópia no host). Uso: {@code ./gradlew :pyrosim-benchmark:gpuBreakdown}.
 */
public final class GpuStepBreakdown {

    private static final SpreadParameters PARAMS = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.3f);
    private static final Weather WIND = new Weather(4f, -2f);
    private static final int WARMUP_STEPS = 40;
    private static final int MEASURED_STEPS = 200;

    private GpuStepBreakdown() {
    }

    public static void main(String[] args) {
        System.out.println("grade      passo(ms)  kernel(ms)  envio(ms)  retorno(ms)  resto(ms)  kernel%  KB/passo");
        for (int side : new int[] {512, 1024, 2048}) {
            try (var gpu = GpuFireEngine.profiled(TestLandscapes.varied(side), WIND, PARAMS, 1L)) {
                gpu.ignite(side / 2, side / 2);
                for (int i = 0; i < WARMUP_STEPS; i++) {
                    gpu.step();
                }
                long wall = 0;
                long kernel = 0;
                long toDevice = 0;
                long toHost = 0;
                long bytes = 0;
                for (int i = 0; i < MEASURED_STEPS; i++) {
                    long t0 = System.nanoTime();
                    gpu.step();
                    wall += System.nanoTime() - t0;
                    GpuStepProfile p = gpu.lastProfile();
                    kernel += p.kernelNanos();
                    toDevice += p.toDeviceNanos();
                    toHost += p.toHostNanos();
                    bytes += p.bytesToDevice() + p.bytesToHost();
                }
                double n = MEASURED_STEPS * 1e6;
                double rest = (wall - kernel - toDevice - toHost) / n;
                System.out.printf("%4dx%-4d  %9.3f  %10.3f  %9.3f  %11.3f  %9.3f  %6.0f%%  %8d%n",
                        side, side, wall / n, kernel / n, toDevice / n, toHost / n, rest,
                        100.0 * kernel / wall, bytes / MEASURED_STEPS / 1024);
            }
        }

        // o profiler tem custo próprio: o mesmo passo sem ele, e numa grade minúscula, onde quase só sobra o despacho
        System.out.println();
        System.out.println("sem profiler:");
        for (int side : new int[] {16, 512, 1024, 2048}) {
            try (var gpu = new GpuFireEngine(TestLandscapes.varied(side), WIND, PARAMS, 1L)) {
                gpu.ignite(side / 2, side / 2);
                for (int i = 0; i < WARMUP_STEPS; i++) {
                    gpu.step();
                }
                long t0 = System.nanoTime();
                for (int i = 0; i < MEASURED_STEPS; i++) {
                    gpu.step();
                }
                System.out.printf("%4dx%-4d  %7.3f ms/passo%n", side, side,
                        (System.nanoTime() - t0) / (MEASURED_STEPS * 1e6));
            }
        }
    }
}
