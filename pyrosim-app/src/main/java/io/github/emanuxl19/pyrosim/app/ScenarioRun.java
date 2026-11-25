package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.export.StatePng;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.WorldCoverPalette;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Roda o cenário real de Careiro, outubro de 2023, sem janela.
 * <ul>
 *   <li><b>replay</b>: a cada dia, os focos VIIRS daquele dia acendem o fogo e a simulação dá N passos;</li>
 *   <li><b>forecast</b>: só os focos dos primeiros dias acendem; no fim, mede quantos focos posteriores caíram em
 *   área que o modelo queimou, contra o que se esperaria ao acaso.</li>
 * </ul>
 * O tempo de um passo não está calibrado (fase 5): N passos por dia é um parâmetro.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:scenario --args="--mode=forecast --engine=gpu"}.
 */
public final class ScenarioRun {

    private static final int DETECTION_COLOR = 0xFF1744;
    private static final int HIT_COLOR = 0xFFEA00;
    private static final int MISS_COLOR = 0xD500F9;

    private ScenarioRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of("results/careiro");
        boolean gpu = false;
        boolean forecast = false;
        int stepsPerDay = 24;
        int forecastDays = 3;
        float moisture = RealScenario.DROUGHT_MOISTURE_FACTOR;
        for (String arg : args) {
            if (arg.startsWith("--output=")) {
                output = Path.of(arg.substring(9));
            } else if (arg.equals("--engine=gpu")) {
                gpu = true;
            } else if (arg.equals("--mode=forecast")) {
                forecast = true;
            } else if (arg.startsWith("--steps-per-day=")) {
                stepsPerDay = Integer.parseInt(arg.substring(16));
            } else if (arg.startsWith("--forecast-days=")) {
                forecastDays = Integer.parseInt(arg.substring(16));
            } else if (arg.startsWith("--moisture=")) {
                moisture = Float.parseFloat(arg.substring(11));
            }
        }
        if (gpu && !GpuSupport.isAvailable()) {
            System.out.println("GPU indisponivel; rodando na CPU");
            gpu = false;
        }

        long t0 = System.nanoTime();
        RealScenario scenario = RealScenario.careiro2023(moisture);
        // sem acentos no console: o do Windows não usa UTF-8
        System.out.printf(Locale.ROOT, "cenario carregado em %.1f s: %d focos VIIRS, vento para (%.2f, %.2f) m/s%n",
                (System.nanoTime() - t0) / 1e9, scenario.detections.size(), scenario.weather.windX(),
                scenario.weather.windY());

        save(WorldCoverPalette.render(scenario.grid, scenario.landCover), output.resolve("cobertura.png"));
        FireSimulation engine = gpu
                ? new GpuFireEngine(scenario.landscape, scenario.weather, FireDemo.PARAMS, FireDemo.SEED)
                : CpuFireEngine.parallel(scenario.landscape, scenario.weather, FireDemo.PARAMS, FireDemo.SEED);
        try {
            if (forecast) {
                forecast(scenario, engine, output, stepsPerDay, forecastDays);
            } else {
                replay(scenario, engine, output, stepsPerDay);
            }
        } finally {
            if (engine instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static void replay(RealScenario s, FireSimulation engine, Path output, int stepsPerDay) throws IOException {
        List<String> csv = new ArrayList<>(List.of("day,detections,ignited,burning,burned,burned_area_ha"));
        for (LocalDate day = s.firstDay; !day.isAfter(s.lastDay); day = day.plusDays(1)) {
            List<FireDetection> today = s.on(day);
            int lit = s.igniteDay(engine, day);
            for (int i = 0; i < stepsPerDay; i++) {
                engine.step();
            }
            StepMetrics m = StepMetrics.of(engine.stepCount(), engine.snapshot());
            double ha = m.burnedAreaHectares(s.grid.cellSizeMeters());
            csv.add(String.format(Locale.ROOT, "%s,%d,%d,%d,%d,%.2f", day, today.size(), lit, m.burning(), m.burned(), ha));
            if (!today.isEmpty() || day.equals(s.lastDay)) {
                BufferedImage image = StatePng.render(s.landscape, engine.snapshot());
                for (FireDetection d : today) {
                    mark(image, s, d, DETECTION_COLOR);
                }
                save(image, output.resolve("replay-" + day + ".png"));
            }
            System.out.printf(Locale.ROOT, "%s: %3d focos, %3d acesos, %8.1f ha%n", day, today.size(), lit, ha);
        }
        Files.write(output.resolve("replay.csv"), csv, StandardCharsets.UTF_8);
    }

    private static void forecast(RealScenario s, FireSimulation engine, Path output, int stepsPerDay, int forecastDays)
            throws IOException {
        LocalDate cutoff = s.firstDay.plusDays(forecastDays);
        int ignitions = 0;
        for (LocalDate day = s.firstDay; !day.isAfter(s.lastDay); day = day.plusDays(1)) {
            if (day.isBefore(cutoff)) {
                ignitions += s.igniteDay(engine, day);
            }
            for (int i = 0; i < stepsPerDay; i++) {
                engine.step();
            }
        }
        byte[] state = engine.snapshot();
        List<FireDetection> later = s.detections.stream()
                .filter(d -> !d.timeUtc().toLocalDate().isBefore(cutoff))
                .toList();
        ForecastSkill skill = ForecastSkill.evaluate(state, s.grid, later);

        BufferedImage image = StatePng.render(s.landscape, state);
        for (FireDetection d : later) {
            var cell = s.grid.cellOf(d.latitude(), d.longitude()).orElseThrow();
            boolean hit = ForecastSkill.burnedOrBurning(state[s.landscape.index(cell.x(), cell.y())]);
            mark(image, s, d, hit ? HIT_COLOR : MISS_COLOR);
        }
        save(image, output.resolve("forecast.png"));
        String summary = String.format(Locale.ROOT,
                "previsao com os focos de %s a %s (%d ignicoes), %d passos por dia ate %s:%n"
                        + "  area queimada: %.1f ha (%.1f%% da area queimavel)%n"
                        + "  focos posteriores em area queimada: %d de %d (%.1f%%); ao acaso: %.1f%%; razao %.2f%n",
                s.firstDay, cutoff.minusDays(1), ignitions, stepsPerDay, s.lastDay,
                skill.burnedCells() * s.grid.cellSizeMeters() * s.grid.cellSizeMeters() / 10_000.0,
                100 * skill.burnedFraction(), skill.hits(), skill.detections(), 100 * skill.hitRate(),
                100 * skill.burnedFraction(), skill.ratio());
        System.out.print(summary);
        Files.writeString(output.resolve("forecast.txt"), summary, StandardCharsets.UTF_8);
    }

    /** Cruz de 5 pixels no lugar do foco (norte para cima, como no PNG). */
    private static void mark(BufferedImage image, RealScenario s, FireDetection d, int color) {
        var cell = s.grid.cellOf(d.latitude(), d.longitude());
        if (cell.isEmpty()) {
            return;
        }
        int px = cell.get().x();
        int py = image.getHeight() - 1 - cell.get().y();
        for (int k = -2; k <= 2; k++) {
            set(image, px + k, py, color);
            set(image, px, py + k, color);
        }
    }

    private static void set(BufferedImage image, int x, int y, int color) {
        if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) {
            image.setRGB(x, y, color);
        }
    }

    private static void save(BufferedImage image, Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        ImageIO.write(image, "png", file.toFile());
    }
}
