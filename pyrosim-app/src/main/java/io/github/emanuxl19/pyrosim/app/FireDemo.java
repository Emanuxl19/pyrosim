package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.export.MetricsCsv;
import io.github.emanuxl19.pyrosim.export.StatePng;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Demonstração sem janela: terreno procedural com morros, rio e lago, um foco a oeste e vento para
 * leste-nordeste. Exporta um PNG a cada 50 passos, o PNG final e o CSV de métricas.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:run --args="pasta-de-saida [cpu|gpu]"} (padrão: {@code results/demo cpu}).
 * Se a GPU for pedida e não houver dispositivo TornadoVM, roda na CPU e avisa.
 */
public final class FireDemo {

    static final float CELL_SIZE_METERS = 10f;
    static final SpreadParameters PARAMS = new SpreadParameters(0.6f, 1f, 0.15f, 3.5f, 0.3f);
    static final Weather WIND = new Weather(4f, 1.5f);
    static final long SEED = 2026L;
    private static final int SNAPSHOT_EVERY = 50;

    public enum Engine { CPU, GPU }

    public record Result(Engine engine, int steps, double burnedAreaHectares, long elapsedMillis) {
    }

    private FireDemo() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/demo");
        Engine engine = args.length > 1 && args[1].equalsIgnoreCase("gpu") ? Engine.GPU : Engine.CPU;
        // sem acentos: o console do Windows não usa UTF-8 e estragaria as letras acentuadas
        if (engine == Engine.GPU && !GpuSupport.isAvailable()) {
            System.out.println("GPU indisponivel (" + GpuSupport.describe() + "); rodando na CPU");
            engine = Engine.CPU;
        }
        Result result = run(output, 512, 600, engine);
        System.out.printf("%s: %d passos, %.1f ha queimados, %d ms. Arquivos em %s%n", result.engine(),
                result.steps(), result.burnedAreaHectares(), result.elapsedMillis(), output.toAbsolutePath());
    }

    public static Result run(Path output, int side, int maxSteps) throws IOException {
        return run(output, side, maxSteps, Engine.CPU);
    }

    public static Result run(Path output, int side, int maxSteps, Engine choice) throws IOException {
        long start = System.nanoTime();
        Landscape landscape = proceduralLandscape(side);
        FireSimulation engine = createEngine(landscape, choice);
        try {
            return simulate(output, landscape, engine, side, maxSteps, choice, start);
        } finally {
            if (engine instanceof GpuFireEngine gpu) {
                gpu.close();
            }
        }
    }

    /** O motor do cenário da demonstração; o de GPU precisa ser fechado por quem chama. */
    static FireSimulation createEngine(Landscape landscape, Engine choice) {
        return choice == Engine.GPU
                ? new GpuFireEngine(landscape, WIND, PARAMS, SEED)
                : CpuFireEngine.parallel(landscape, WIND, PARAMS, SEED);
    }

    /** O foco inicial da demonstração, a oeste do mapa. */
    static void igniteDefault(FireSimulation engine, int side) {
        engine.ignite(side / 5, side * 7 / 20);
    }

    private static Result simulate(Path output, Landscape landscape, FireSimulation engine, int side, int maxSteps,
                                   Engine choice, long start) throws IOException {
        igniteDefault(engine, side);

        List<StepMetrics> metrics = new ArrayList<>();
        StepMetrics current = StepMetrics.of(0, engine.snapshot());
        metrics.add(current);
        StatePng.write(landscape, engine.snapshot(), output.resolve("passo-000.png"));

        int steps = 0;
        while (steps < maxSteps && current.isActive()) {
            engine.step();
            steps++;
            byte[] state = engine.snapshot();
            current = StepMetrics.of(steps, state);
            metrics.add(current);
            if (steps % SNAPSHOT_EVERY == 0) {
                StatePng.write(landscape, state, output.resolve(String.format("passo-%03d.png", steps)));
            }
        }

        StatePng.write(landscape, engine.snapshot(), output.resolve("final.png"));
        MetricsCsv.write(output.resolve("metricas.csv"), metrics, CELL_SIZE_METERS);
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        return new Result(choice, steps, current.burnedAreaHectares(CELL_SIZE_METERS), elapsed);
    }

    /**
     * Morros por soma de senoides (até ~100 m), um rio que corta o mapa de oeste a leste, um lago a sudeste,
     * combustível irregular e umidade maior perto do rio.
     */
    static Landscape proceduralLandscape(int side) {
        Landscape landscape = Landscape.flat(side, side, CELL_SIZE_METERS, 1f, 0f);
        double scale = side / 512.0;
        double lakeX = side * 0.72;
        double lakeY = side * 0.28;
        double lakeRadius = 34 * scale;
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int i = y * side + x;
                double sx = x / scale;
                double sy = y / scale;
                double elevation = 45 * Math.sin(sx / 53 + 0.3) * Math.cos(sy / 71)
                        + 25 * Math.sin((sx + sy) / 29) + 10 * Math.cos(sx / 13 - sy / 17) + 50;
                landscape.setElevation(x, y, (float) elevation);

                double riverY = side * 0.62 + 22 * scale * Math.sin(sx / 40);
                double riverDistance = Math.abs(y - riverY);
                double lakeDistance = Math.hypot(x - lakeX, y - lakeY);
                if (riverDistance < 3 * scale + 1 || lakeDistance < lakeRadius) {
                    landscape.setBarrier(x, y);
                }

                double patchiness = 0.5 + 0.5 * Math.sin(sx / 23) * Math.sin(sy / 31);
                double fuel = 0.55 + 0.35 * patchiness + 0.1 * CounterRng.uniform(11L, 0, i);
                landscape.setFuel(x, y, (float) Math.min(1.0, fuel));

                double nearWater = Math.exp(-Math.min(riverDistance, lakeDistance - lakeRadius) / (20 * scale));
                double moisture = 0.05 + 0.4 * nearWater + 0.05 * CounterRng.uniform(12L, 0, i);
                landscape.setMoisture(x, y, (float) Math.clamp(moisture, 0.0, 1.0));
            }
        }
        return landscape;
    }
}
