package io.github.emanuxl19.pyrosim.benchmark;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.TestLandscapes;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

/**
 * Tempo de um passo completo da simulação, do ponto de vista de quem chama {@code step()}: no motor de GPU isso
 * inclui mandar o estado para a GPU, rodar o kernel e trazer o próximo estado de volta.
 * <p>
 * Para o custo não mudar à medida que o fogo consome a grade, a medição parte sempre do mesmo estado (30 passos
 * depois de três focos) e volta a ele a cada 64 passos; a cópia do restore entra na conta, diluída em 64 passos.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class StepBenchmark {

    private static final SpreadParameters PARAMS = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.3f);
    private static final Weather WIND = new Weather(4f, -2f);
    private static final int STEPS_BEFORE_RESTORE = 64;

    @Param({"256", "512", "1024", "2048"})
    int side;

    @Param({"cpu-1-thread", "cpu-parallel", "gpu"})
    String engine;

    private FireSimulation simulation;
    private byte[] start;

    @Setup(Level.Trial)
    public void setUp() {
        Landscape landscape = TestLandscapes.varied(side);
        simulation = switch (engine) {
            case "cpu-1-thread" -> new CpuFireEngine(landscape, WIND, PARAMS, 1L);
            case "cpu-parallel" -> CpuFireEngine.parallel(landscape, WIND, PARAMS, 1L);
            case "gpu" -> new GpuFireEngine(landscape, WIND, PARAMS, 1L);
            default -> throw new IllegalArgumentException(engine);
        };
        simulation.ignite(side / 6, side * 3 / 4);
        simulation.ignite(side / 2, side / 2);
        simulation.ignite(side * 5 / 6, side / 8);
        for (int i = 0; i < 30; i++) {
            simulation.step();
        }
        start = simulation.snapshot();
        simulation.restore(start, 0);
    }

    @Benchmark
    public void step() {
        if (simulation.stepCount() >= STEPS_BEFORE_RESTORE) {
            simulation.restore(start, 0);
        }
        simulation.step();
    }

    @TearDown(Level.Trial)
    public void tearDown() throws Exception {
        if (simulation instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }
}
