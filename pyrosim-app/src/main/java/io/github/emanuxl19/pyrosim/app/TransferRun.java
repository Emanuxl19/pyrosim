package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Por que a propagação calibrada em 2023 queima pouco em 2026. Uso: {@code ./gradlew :pyrosim-app:transfer}.
 * <p>
 * <b>Parte A</b>, mês a mês em 2023 e 2026: hectares queimados por foco, as classes de cobertura que queimaram e
 * quantos focos caíram em dias que o modelo de umidade considera úmidos, pelo ponto do ERA5 em Careiro e pela média
 * de 3 x 3 pontos em volta. <b>Parte B</b>: o p0 recalibrado em ago-nov/2023 com três fontes de tempo (o ponto, a
 * área 3 x 3 e umidade constante) e testado em setembro e outubro de 2026. Uma quarta fonte, o ponto com a chuva
 * efetiva do FFMC (a chuva menos 0,5 mm), é diagnóstico: foi decidida depois de ver o resultado das outras em 2026.
 */
public final class TransferRun {

    private static final float[] P0 = {0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f};
    /** Chuva que o combustível fino intercepta sem molhar (Van Wagner, 1987, no FFMC do sistema canadense). */
    private static final double FFMC_RAIN_THRESHOLD_MM = 0.5;
    private static final String[] GROUPS = {"floresta", "pasto", "alagavel", "outra veg.", "resto"};
    private static final FuelMoistureModel MOISTURE = new FuelMoistureModel(12, CalibrationRun.RAIN_SCALE_MILLIMETERS,
            0.5);

    private TransferRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/transferencia");
        List<MonthScenario> train = new ArrayList<>();
        for (YearMonth m : FocusHistory.season(2023)) {
            train.add(MonthScenario.careiro(m));
        }
        List<MonthScenario> test = List.of(MonthScenario.careiro(YearMonth.of(2026, 9)),
                MonthScenario.careiro(YearMonth.of(2026, 10)));
        GeoGrid grid = train.get(0).grid;
        byte[] classes = RealLandscape.classes(grid, WorldCover.forGrid(grid));

        List<String> report = new ArrayList<>();
        report.add("PARTE A: mes a mes (focos so de NPP e NOAA-20; area queimada do AQ1km)");
        report.add("  mes     | focos | area obs. | ha/foco | area queimada por classe (floresta / pasto / alagavel"
                + " / outra / resto) | focos por classe");
        List<MonthScenario> all = new ArrayList<>(train);
        all.addAll(test);
        for (MonthScenario s : all) {
            List<Integer> cells = focusCells(s);
            double observed = observedHectares(s);
            report.add(String.format(Locale.ROOT, "  %s | %5d | %6.0f ha | %7.1f | %s | %s", s.month, cells.size(),
                    observed, observed / Math.max(1, cells.size()), shares(burnedGroups(s, classes)),
                    shares(focusGroups(cells, classes))));
        }
        report.add("  focos em dias umidos (fator > 1) e fator medio, pelo ponto do ERA5 e pela area 3 x 3:");
        for (MonthScenario s : all) {
            float[] point = s.moistureFactors(MOISTURE);
            float[] area = s.areaMoistureFactors(MOISTURE);
            int[] perDay = s.detectionsPerDay(InpeFocos.viirsNppNoaa20());
            report.add(String.format(Locale.ROOT, "  %s | ponto: %3.0f%% dos focos em dia umido, fator medio %.2f"
                    + " (nos dias de foco %.2f) | area: %3.0f%%, fator medio %.2f (nos dias de foco %.2f)", s.month,
                    100 * wetShare(point, perDay), mean(point), focusWeighted(point, perDay),
                    100 * wetShare(area, perDay), mean(area), focusWeighted(area, perDay)));
        }

        Map<String, Function<MonthScenario, float[]>> sources = new LinkedHashMap<>();
        sources.put("ponto do ERA5 (fase 5)", s -> s.moistureFactors(MOISTURE));
        sources.put("area 3 x 3 do ERA5", s -> s.areaMoistureFactors(MOISTURE));
        sources.put("umidade constante (1,0)", s -> {
            float[] constant = new float[s.days()];
            Arrays.fill(constant, 1f);
            return constant;
        });
        // diagnóstico, decidido depois de ver 2026: chuva efetiva do FFMC canadense (a chuva menos 0,5 mm)
        sources.put("ponto, chuva efetiva -0,5 mm", s -> MOISTURE.dailyFactors(s.maxTemperature, s.minHumidity,
                Arrays.stream(s.rain).map(r -> Math.max(0, r - FFMC_RAIN_THRESHOLD_MM)).toArray()));

        report.add("");
        report.add("PARTE B: p0 recalibrado em ago-nov/2023 pelo IoU medio (EMC 12%, 6 passos/dia), teste em 2026");
        for (var source : sources.entrySet()) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-24s IoU 2023:", source.getKey()));
            float best = P0[0];
            double bestIou = -1;
            for (float p0 : P0) {
                double iou = 0;
                for (MonthScenario s : train) {
                    iou += replay(s, p0, source.getValue().apply(s)).iou() / train.size();
                }
                line.append(String.format(Locale.ROOT, " p0 %.1f %.3f |", p0, iou));
                if (iou > bestIou) {
                    bestIou = iou;
                    best = p0;
                }
            }
            report.add(line.toString());
            for (MonthScenario s : test) {
                report.add(String.format(Locale.ROOT, "    escolhido p0 %.1f -> %s: %s", best, s.month,
                        CalibrationRun.metrics(replay(s, best, source.getValue().apply(s)))));
            }
        }
        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("transferencia.txt"), report, StandardCharsets.UTF_8);
    }

    private static BurnedAreaComparison replay(MonthScenario s, float p0, float[] factors) {
        return BurnedAreaComparison.compare(s.grid, s.replay(CalibrationRun.params(p0), factors, 6, FireDemo.SEED),
                s.burned, CalibrationRun.PIXEL_THRESHOLD);
    }

    /** Células dos focos de NPP e NOAA-20 do mês. */
    private static List<Integer> focusCells(MonthScenario s) {
        List<Integer> cells = new ArrayList<>();
        for (FireDetection f : s.detections) {
            if (InpeFocos.viirsNppNoaa20().test(f)) {
                s.grid.cellOf(f.latitude(), f.longitude()).ifPresent(c -> cells.add(c.y() * s.grid.width() + c.x()));
            }
        }
        return cells;
    }

    /** Células de 30 m dentro dos pixels queimados do AQ1km, por grupo de cobertura. */
    private static double[] burnedGroups(MonthScenario s, byte[] classes) {
        double[] counts = new double[GROUPS.length];
        for (int y = 0; y < s.grid.height(); y++) {
            for (int x = 0; x < s.grid.width(); x++) {
                if (s.burned.classAt(s.grid.latitudeOf(y), s.grid.longitudeOf(x)) == 1) {
                    counts[IgnitionModel.category(classes[y * s.grid.width() + x] & 0xFF, false)]++;
                }
            }
        }
        return counts;
    }

    private static double[] focusGroups(List<Integer> cells, byte[] classes) {
        double[] counts = new double[GROUPS.length];
        for (int cell : cells) {
            counts[IgnitionModel.category(classes[cell] & 0xFF, false)]++;
        }
        return counts;
    }

    private static String shares(double[] counts) {
        double total = Arrays.stream(counts).sum();
        StringBuilder text = new StringBuilder();
        for (int g = 0; g < counts.length; g++) {
            text.append(String.format(Locale.ROOT, "%s%2.0f%%", g == 0 ? "" : " / ",
                    total == 0 ? 0 : 100 * counts[g] / total));
        }
        return text.toString();
    }

    private static double observedHectares(MonthScenario s) {
        return BurnedAreaComparison.compare(s.grid, new byte[s.grid.width() * s.grid.height()], s.burned,
                CalibrationRun.PIXEL_THRESHOLD).observedHectares();
    }

    /** Fração dos focos que caiu em dias com fator acima de 1 (combustível mais úmido que o dia de referência). */
    private static double wetShare(float[] factors, int[] perDay) {
        double wet = 0;
        double total = 0;
        for (int d = 0; d < factors.length; d++) {
            total += perDay[d];
            wet += factors[d] > 1 ? perDay[d] : 0;
        }
        return total == 0 ? 0 : wet / total;
    }

    /** Fator médio pesado pelos focos de cada dia. */
    private static double focusWeighted(float[] factors, int[] perDay) {
        double sum = 0;
        double total = 0;
        for (int d = 0; d < factors.length; d++) {
            sum += factors[d] * perDay[d];
            total += perDay[d];
        }
        return total == 0 ? Double.NaN : sum / total;
    }

    private static double mean(float[] values) {
        double sum = 0;
        for (float v : values) {
            sum += v;
        }
        return sum / values.length;
    }
}
