package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Calibra em Careiro contra a área queimada do AQ1km e avalia os parâmetros escolhidos em outros meses.
 * Por padrão, ajusta em outubro de 2023 e avalia em setembro de 2026. Uso: {@code ./gradlew :pyrosim-app:calibrate}.
 * <p>
 * Busca em grade nos três parâmetros mais incertos: p0, a EMC de referência (quão seco está o combustível) e os
 * passos por dia (a escala de tempo). Ficam fixos alpha, kWind, kSlope, o fator diagonal 0,3 da fase 1, a escala de
 * chuva (5 mm) e o atraso de secagem ({@code --lag=}, padrão 0,5 dia: o pasto é combustível fino, que seca em horas).
 * Comparação por pixel de 1 km, com limiar de 20% de células queimadas.
 */
public final class CalibrationRun {

    static final double PIXEL_THRESHOLD = 0.2;
    static final double RAIN_SCALE_MILLIMETERS = 5;
    /** Atraso de secagem em dias; 2 na primeira rodada, 0,5 depois do diagnóstico de 2026 (ver docs/fase-5.md). */
    static double lagDays = 0.5;
    private static final float[] P0 = {0.3f, 0.4f, 0.5f, 0.6f, 0.8f};
    private static final double[] REFERENCE_EMC = {6, 8, 10, 12};
    private static final int[] STEPS_PER_DAY = {6, 12, 24};

    private CalibrationRun() {
    }

    static SpreadParameters params(float p0) {
        return new SpreadParameters(p0, 1f, 0.15f, 3.5f, 0.3f);
    }

    static BurnedAreaComparison evaluate(MonthScenario s, float p0, double referenceEmc, int stepsPerDay) {
        float[] factors = s.moistureFactors(new FuelMoistureModel(referenceEmc, RAIN_SCALE_MILLIMETERS, lagDays));
        return BurnedAreaComparison.compare(s.grid, s.replay(params(p0), factors, stepsPerDay, FireDemo.SEED),
                s.burned, PIXEL_THRESHOLD);
    }

    /** Combinação de parâmetros avaliada em vários meses; o objetivo é o IoU médio. */
    record MultiTrial(float p0, double referenceEmc, int stepsPerDay, List<BurnedAreaComparison> results) {
        double meanIou() {
            return results.stream().mapToDouble(BurnedAreaComparison::iou).average().orElse(0);
        }
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of("results/calibracao");
        List<YearMonth> trainMonths = List.of(YearMonth.of(2023, 10));
        List<YearMonth> testMonths = List.of(YearMonth.of(2026, 9));
        for (String arg : args) {
            if (arg.startsWith("--lag=")) {
                lagDays = Double.parseDouble(arg.substring(6));
            } else if (arg.startsWith("--output=")) {
                output = Path.of(arg.substring(9));
            } else if (arg.startsWith("--train=")) {
                trainMonths = Arrays.stream(arg.substring(8).split(",")).map(YearMonth::parse).toList();
            } else if (arg.startsWith("--test=")) {
                testMonths = Arrays.stream(arg.substring(7).split(",")).map(YearMonth::parse).toList();
            } else {
                throw new IllegalArgumentException("opção desconhecida: " + arg);
            }
        }
        if (trainMonths.isEmpty() || testMonths.isEmpty()
                || trainMonths.stream().distinct().count() != trainMonths.size()
                || testMonths.stream().distinct().count() != testMonths.size()
                || trainMonths.stream().anyMatch(testMonths::contains)) {
            throw new IllegalArgumentException("informe listas de meses de treino e de teste sem repetição nem sobreposição");
        }
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "calibracao em %s (atraso de secagem %.1f dia), teste em %s",
                trainMonths, lagDays, testMonths));

        List<MonthScenario> train = new ArrayList<>();
        for (YearMonth m : trainMonths) {
            MonthScenario s = MonthScenario.careiro(m);
            train.add(s);
            report.add("  " + header("treino " + m, s));
        }
        List<MultiTrial> trials = new ArrayList<>();
        long t0 = System.nanoTime();
        for (float p0 : P0) {
            for (double emc : REFERENCE_EMC) {
                for (int steps : STEPS_PER_DAY) {
                    List<BurnedAreaComparison> results = new ArrayList<>();
                    for (MonthScenario s : train) {
                        results.add(evaluate(s, p0, emc, steps));
                    }
                    trials.add(new MultiTrial(p0, emc, steps, results));
                }
            }
        }
        trials.sort(Comparator.comparingDouble(MultiTrial::meanIou).reversed());
        report.add(String.format(Locale.ROOT, "%d combinacoes x %d meses em %.0f s; as 6 melhores pelo IoU medio:",
                trials.size(), train.size(), (System.nanoTime() - t0) / 1e9));
        trials.stream().limit(6).forEach(t -> report.add(String.format(Locale.ROOT,
                "  p0 %.1f | EMC ref %4.1f%% | %2d passos/dia | IoU medio %.3f", t.p0(), t.referenceEmc(),
                t.stepsPerDay(), t.meanIou())));
        MultiTrial best = trials.get(0);
        for (int i = 0; i < train.size(); i++) {
            MonthScenario s = train.get(i);
            report.add("  treino " + s.month + ": calibrado " + metrics(best.results().get(i)));
            report.add("  treino " + s.month + ": focos     " + metrics(BurnedAreaComparison.compare(s.grid,
                    s.pixelsWithDetections(), s.burned, PIXEL_THRESHOLD)));
        }

        report.add("");
        report.add(String.format(Locale.ROOT, "teste com os parametros do treino (p0 %.1f, EMC %.1f%%, %d passos/dia):",
                best.p0(), best.referenceEmc(), best.stepsPerDay()));
        for (YearMonth m : testMonths) {
            MonthScenario s = MonthScenario.careiro(m);
            report.add("  " + header("teste " + m, s));
            report.add("    modelo calibrado: " + metrics(evaluate(s, best.p0(), best.referenceEmc(), best.stepsPerDay())));
            report.add("    focos (pixel com foco = queimado): " + metrics(BurnedAreaComparison.compare(s.grid,
                    s.pixelsWithDetections(), s.burned, PIXEL_THRESHOLD)));
            report.add("    parametros da fase 4 (vento diario, umidade fixa): " + metrics(phase4Parameters(s)));
        }

        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("calibracao.txt"), report, StandardCharsets.UTF_8);
    }

    /** Parâmetros da fase 4 e umidade constante (x0,7), reaplicados neste cenário com vento diário. */
    private static BurnedAreaComparison phase4Parameters(MonthScenario s) {
        float[] constant = new float[s.days()];
        Arrays.fill(constant, RealScenario.DROUGHT_MOISTURE_FACTOR);
        return BurnedAreaComparison.compare(s.grid, s.replay(FireDemo.PARAMS, constant, 24, FireDemo.SEED),
                s.burned, PIXEL_THRESHOLD);
    }

    private static String header(String title, MonthScenario s) {
        return String.format(Locale.ROOT, "%s: %d focos VIIRS, area queimada observada %.0f ha", title,
                s.detections.size(), BurnedAreaComparison.compare(s.grid, new byte[s.grid.width() * s.grid.height()],
                        s.burned, PIXEL_THRESHOLD).observedHectares());
    }

    static String metrics(BurnedAreaComparison c) {
        return String.format(Locale.ROOT, "IoU %.3f | precisao %.2f | cobertura %.2f | area simulada %6.0f ha (x%.2f)",
                c.iou(), c.precision(), c.recall(), c.simulatedHectares(), c.areaRatio());
    }
}
