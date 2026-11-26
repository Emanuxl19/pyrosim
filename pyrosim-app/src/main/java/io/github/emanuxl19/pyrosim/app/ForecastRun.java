package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Previsão da área queimada em Careiro sem os focos observados do mês: as ignições são sorteadas de um mapa, e a
 * propagação usa os parâmetros calibrados na fase 5. Uso: {@code ./gradlew :pyrosim-app:forecast}.
 * <p>
 * Três níveis:
 * <ul>
 *   <li><b>A, onde:</b> o dia tem em média kappa vezes os focos VIIRS observados nele. Só o lugar é previsto, o que
 *   isola o valor do mapa.</li>
 *   <li><b>B, previsão completa:</b> o dia tem em média kappa vezes a média de focos por dia de 2023, separada em
 *   dias secos (fator de umidade até 1) e úmidos. Nenhum dado de fogo do mês entra.</li>
 *   <li><b>C, previsão pela perda de floresta:</b> a estação de Careiro prevista pelo modelo de perda da
 *   {@link RegionalCounts} (treinado em 2023 a 2025), na fração regional do mês e igual em todos os dias.</li>
 *   <li><b>D, previsão pelo tempo da série longa:</b> os focos do AQUA em Careiro previstos dia a dia pelo fator de
 *   umidade regional ({@link LocalCounts}, treinado em 2004 a 2025 sem o ano do mês), vezes a conversão do AQUA
 *   para o VIIRS medida em 2023.</li>
 *   <li><b>E, previsão sem o tempo do mês:</b> como o D, mas só com o que se sabe no último dia do mês anterior
 *   ({@link LocalCounts#forecastAqua}), igual em todos os dias.</li>
 * </ul>
 * O kappa (ignições por foco) é escolhido para cada mapa em ago-nov/2023, para que a área simulada bata com a
 * observada. No mapa de persistência, essa escolha é dentro da amostra, porque o mapa vem dos focos de 2023. A
 * variante concentrada eleva a densidade a um expoente gamma, escolhido para que a fração do peso de sorteio nos 20%
 * de células de maior densidade seja a mesma fração dos focos de 2023 que caem ali.
 * <p>
 * A propagação usa, por padrão, o tempo diário do ERA5 com p0 0,6 (fase 5). Com {@code --moisture=constant}, usa
 * umidade constante com p0 0,7 (fase 12); com {@code --moisture=effective}, o tempo diário com a chuva efetiva do
 * FFMC e p0 0,6 (fase 13). Os p0 são os escolhidos em 2023 na fase 11, e o kappa é recalibrado em 2023 em cada modo.
 */
public final class ForecastRun {

    /** Chuva que a copa intercepta no FFMC do sistema canadense (Van Wagner, 1987). */
    private static final double FFMC_INTERCEPTION_MM = 0.5;
    private static final double REFERENCE_EMC = 12;
    private static final int STEPS_PER_DAY = 6;
    private static final double LAG_DAYS = 0.5;
    /** Desvio do núcleo da persistência escolhido na fase 6, com os focos de 2024. */
    private static final double PERSISTENCE_SIGMA_METERS = 2400;
    private static final double[] KAPPA = {0.05, 0.1, 0.2, 0.5, 1, 2};
    private static final int CALIBRATION_MEMBERS = 3;
    private static final int MEMBERS = 10;
    private static final List<YearMonth> TEST = List.of(YearMonth.of(2026, 9), YearMonth.of(2026, 10));
    private static final List<YearMonth> QUIET = List.of(YearMonth.of(2024, 9), YearMonth.of(2024, 10),
            YearMonth.of(2025, 9), YearMonth.of(2025, 10));

    /** Fator de umidade da propagação, com o p0 escolhido em 2023 para ele (fase 11) e a pasta de saída padrão. */
    private enum Moisture {
        DAILY(0.6f, "tempo diario do ERA5 e p0 0,6 (fase 5)", "results/previsao"),
        CONSTANT(0.7f, "umidade constante e p0 0,7 (fase 12)", "results/previsao-constante"),
        EFFECTIVE(0.6f, "tempo diario com chuva efetiva do FFMC (-0,5 mm) e p0 0,6 (fase 13)",
                "results/previsao-chuva-efetiva");

        final float p0;
        final String description;
        final String output;

        Moisture(float p0, String description, String output) {
            this.p0 = p0;
            this.description = description;
            this.output = output;
        }
    }

    private final Moisture mode;
    private final SpreadParameters params;
    private final FuelMoistureModel moisture =
            new FuelMoistureModel(REFERENCE_EMC, CalibrationRun.RAIN_SCALE_MILLIMETERS, LAG_DAYS);
    private final Map<YearMonth, MonthScenario> scenarios = new HashMap<>();

    /** Resultado de um conjunto de rodadas num mês. */
    private record Ensemble(List<BurnedAreaComparison> members, double pixelAuc, double expectedIgnitions,
                            double[] cellFrequency) {
        double meanIou() {
            return members.stream().mapToDouble(BurnedAreaComparison::iou).average().orElse(0);
        }

        double sdIou() {
            double mean = meanIou();
            return Math.sqrt(members.stream().mapToDouble(c -> (c.iou() - mean) * (c.iou() - mean)).sum()
                    / Math.max(1, members.size() - 1));
        }

        double meanHectares() {
            return members.stream().mapToDouble(BurnedAreaComparison::simulatedHectares).average().orElse(0);
        }
    }

    private ForecastRun(Moisture mode) {
        this.mode = mode;
        this.params = CalibrationRun.params(mode.p0);
    }

    /** Opções: {@code --moisture=daily} (padrão, fases 7 e 8), {@code constant} ou {@code effective}, e a pasta de saída. */
    public static void main(String[] args) throws IOException {
        Moisture mode = Moisture.DAILY;
        String output = null;
        for (String arg : args) {
            if (arg.startsWith("--moisture=")) {
                mode = Moisture.valueOf(arg.substring("--moisture=".length()).toUpperCase(Locale.ROOT));
            } else if (arg.startsWith("--")) {
                throw new IllegalArgumentException("opção desconhecida: " + arg);
            } else {
                output = arg;
            }
        }
        new ForecastRun(mode).run(Path.of(output != null ? output : mode.output));
    }

    /** Fator de umidade da propagação no modo escolhido. */
    private float[] spreadFactors(MonthScenario s) {
        return switch (mode) {
            case DAILY -> s.moistureFactors(moisture);
            case EFFECTIVE -> s.effectiveRainFactors(moisture, FFMC_INTERCEPTION_MM);
            case CONSTANT -> {
                float[] constant = new float[s.days()];
                Arrays.fill(constant, 1f);
                yield constant;
            }
        };
    }

    private void run(Path output) throws IOException {
        long t0 = System.nanoTime();
        Files.createDirectories(output);
        List<String> report = new ArrayList<>();
        report.add("propagacao com " + mode.description);
        MonthScenario first = scenario(TEST.get(0));
        GeoGrid grid = first.grid;
        double[] burnable = first.burnable();
        FocusHistory history = new FocusHistory(grid);
        double[] density = history.density(FocusHistory.season(2023), PERSISTENCE_SIGMA_METERS);
        boolean[] top = FirePersistence.top(density, 0.2);
        // gamma: o peso de sorteio no topo de 20% fica com a mesma fração que os focos de 2023 têm ali
        double target = shareOfFocos(history.inner(FocusHistory.season(2023)), top);
        double gamma = FirePersistence.exponentFor(density, burnable, top, target);
        Map<String, double[]> weights = new LinkedHashMap<>();
        weights.put("persistencia de 2023", times(density, burnable));
        weights.put(String.format(Locale.ROOT, "persistencia, gamma %.1f", gamma),
                FirePersistence.sharpen(density, burnable, gamma));
        weights.put("classe de cobertura", times(history.classScores(FocusHistory.season(2023)), burnable));
        weights.put("uniforme", burnable);
        report.add(String.format(Locale.ROOT, "fracao nos 20%% de celulas de maior densidade de 2023: focos de"
                + " ago-nov/2023 %.2f | set/2026 %.2f | out/2026 %.2f", target,
                shareOfFocos(history.inner(List.of(TEST.get(0))), top),
                shareOfFocos(history.inner(List.of(TEST.get(1))), top)));
        Map<String, IgnitionSampler> maps = new LinkedHashMap<>();
        for (var w : weights.entrySet()) {
            report.add(String.format(Locale.ROOT, "  peso de sorteio, %-26s %.2f", w.getKey(),
                    FirePersistence.topShare(w.getValue(), top)));
            maps.put(w.getKey(), new IgnitionSampler(w.getValue()));
        }

        // contagem do nível B: focos por dia seco e por dia úmido em ago-nov/2023
        double dryFocos = 0;
        double wetFocos = 0;
        int dryDays = 0;
        int wetDays = 0;
        for (YearMonth m : FocusHistory.season(2023)) {
            MonthScenario s = scenario(m);
            float[] factors = s.moistureFactors(moisture);
            int[] counts = s.detectionsPerDay(InpeFocos.viirsNppNoaa20());
            for (int d = 0; d < s.days(); d++) {
                if (factors[d] <= 1) {
                    dryFocos += counts[d];
                    dryDays++;
                } else {
                    wetFocos += counts[d];
                    wetDays++;
                }
            }
        }
        double perDryDay = dryFocos / Math.max(1, dryDays);
        double perWetDay = wetFocos / Math.max(1, wetDays);
        report.add(String.format(Locale.ROOT, "ago-nov/2023: %d dias secos (fator <= 1) com %.1f focos/dia;"
                + " %d dias umidos com %.1f focos/dia", dryDays, perDryDay, wetDays, perWetDay));

        report.add("");
        report.add(String.format(Locale.ROOT, "kappa (ignicoes por foco), escolhido em ago-nov/2023 pela area"
                + " (%d rodadas por mes):", CALIBRATION_MEMBERS));
        Map<String, Double> kappa = new LinkedHashMap<>();
        for (var map : maps.entrySet()) {
            double best = 0;
            double bestError = Double.POSITIVE_INFINITY;
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-22s", map.getKey()));
            for (double k : KAPPA) {
                double error = 0;
                double iou = 0;
                for (YearMonth m : FocusHistory.season(2023)) {
                    MonthScenario s = scenario(m);
                    Ensemble e = ensemble(s, map.getValue(), observedCounts(s, k), CALIBRATION_MEMBERS);
                    error += Math.abs(Math.log(Math.max(1e-3, e.meanHectares() / observedHectares(s))));
                    iou += e.meanIou();
                }
                error /= 4;
                line.append(String.format(Locale.ROOT, " | k %.2f: erro %.2f IoU %.3f", k, error, iou / 4));
                if (error < bestError) {
                    bestError = error;
                    best = k;
                }
            }
            kappa.put(map.getKey(), best);
            report.add(line.toString());
        }
        report.add("  escolhidos: " + kappa);

        // contagem do nível C: modelo de perda de floresta da fase 8, treinado nas estações de 2023 a 2025
        RegionalCounts regional = RegionalCounts.load();
        PoissonRegression countModel = regional.fit(RegionalCounts.TRAIN, RegionalCounts.LOSS_MODEL);
        Map<Integer, Double> season = new HashMap<>();
        StringBuilder seasons = new StringBuilder("nivel C, focos de ago-nov em Careiro (NPP e NOAA-20) previstos pela"
                + " perda de floresta:");
        for (int year = 2024; year <= RegionalCounts.TEST; year++) {
            season.put(year, countModel.predict(regional.features(year, regional.careiroBlock,
                    RegionalCounts.LOSS_MODEL)));
            seasons.append(String.format(Locale.ROOT, " %d %.0f (observado %.0f)%s", year, season.get(year),
                    regional.focos(year, regional.careiroBlock), year == RegionalCounts.TEST ? "" : " |"));
        }
        report.add("");
        report.add(seasons.toString());

        // contagem do nível D: focos do AQUA em Careiro previstos pelo tempo (fase 14), convertidos para o VIIRS
        LocalCounts local = LocalCounts.load();
        double viirsPerAqua = local.viirsPerAqua();
        StringBuilder localLine = new StringBuilder(String.format(Locale.ROOT, "nivel D, focos VIIRS (NPP e NOAA-20)"
                + " previstos pelo fator de umidade regional na serie do AQUA 2004-2025, x %.1f VIIRS por AQUA"
                + " (ago-out/%d):", viirsPerAqua, LocalCounts.CONVERSION_YEAR));
        for (YearMonth m : concat(TEST, QUIET)) {
            localLine.append(String.format(Locale.ROOT, " %s %.0f (observado %d) |", m,
                    viirsPerAqua * Arrays.stream(local.dailyAqua(m, LocalCounts.MODEL)).sum(),
                    Arrays.stream(scenario(m).detectionsPerDay(InpeFocos.viirsNppNoaa20())).sum()));
        }
        report.add(localLine.toString());
        StringBuilder forecastLine = new StringBuilder(String.format(Locale.ROOT, "nivel E, focos VIIRS previstos sem o"
                + " tempo do mes (%s), x %.1f:", LocalCounts.FORECAST, viirsPerAqua));
        for (YearMonth m : concat(TEST, QUIET)) {
            forecastLine.append(String.format(Locale.ROOT, " %s %.0f |", m, viirsPerAqua * local.forecastAqua(m)));
        }
        report.add(forecastLine.toString());

        report.add("");
        report.add(String.format(Locale.ROOT, "teste (%d rodadas por variante; IoU medio +- desvio, area simulada,"
                + " AUC da frequencia de queima por pixel):", MEMBERS));
        for (YearMonth m : TEST) {
            MonthScenario s = scenario(m);
            report.add(header(m, s));
            report.add("    replay com os focos observados (mesma propagacao): " + CalibrationRun.metrics(BurnedAreaComparison
                    .compare(grid, s.replay(params, spreadFactors(s), STEPS_PER_DAY, FireDemo.SEED),
                            s.burned, CalibrationRun.PIXEL_THRESHOLD)));
            report.add("    pixel com foco = queimado: " + CalibrationRun.metrics(BurnedAreaComparison.compare(grid,
                    s.pixelsWithDetections(), s.burned, CalibrationRun.PIXEL_THRESHOLD)));
            for (var map : maps.entrySet()) {
                double k = kappa.get(map.getKey());
                Ensemble a = ensemble(s, map.getValue(), observedCounts(s, k), MEMBERS);
                Ensemble b = ensemble(s, map.getValue(), climatology(s, k, perDryDay, perWetDay), MEMBERS);
                Ensemble c = ensemble(s, map.getValue(), fromCountModel(s, k, season.get(m.getYear()),
                        regional.monthShare(RegionalCounts.TRAIN, m.getMonthValue())), MEMBERS);
                Ensemble dLevel = ensemble(s, map.getValue(), fromLocalCounts(m, k, local, viirsPerAqua), MEMBERS);
                Ensemble e = ensemble(s, map.getValue(), withoutMonthWeather(s, k, local, viirsPerAqua), MEMBERS);
                report.add("    A " + row(map.getKey(), a, s));
                report.add("    B " + row(map.getKey(), b, s));
                report.add("    C " + row(map.getKey(), c, s));
                report.add("    D " + row(map.getKey(), dLevel, s));
                report.add("    E " + row(map.getKey(), e, s));
                if (map.getKey().startsWith("persistencia") && m.equals(TEST.get(0))) {
                    String slug = map.getKey().contains("gamma") ? "concentrada" : "persistencia";
                    ImageIO.write(frequencyMap(s, a.cellFrequency()), "png",
                            output.resolve("previsao-A-" + m + "-" + slug + ".png").toFile());
                    ImageIO.write(frequencyMap(s, b.cellFrequency()), "png",
                            output.resolve("previsao-B-" + m + "-" + slug + ".png").toFile());
                    ImageIO.write(frequencyMap(s, c.cellFrequency()), "png",
                            output.resolve("previsao-C-" + m + "-" + slug + ".png").toFile());
                    ImageIO.write(frequencyMap(s, dLevel.cellFrequency()), "png",
                            output.resolve("previsao-D-" + m + "-" + slug + ".png").toFile());
                    ImageIO.write(frequencyMap(s, e.cellFrequency()), "png",
                            output.resolve("previsao-E-" + m + "-" + slug + ".png").toFile());
                }
            }
        }

        report.add("");
        report.add("anos calmos, mapa de persistencia de 2023:");
        IgnitionSampler persistence = maps.get("persistencia de 2023");
        double k = kappa.get("persistencia de 2023");
        for (YearMonth m : QUIET) {
            MonthScenario s = scenario(m);
            report.add(header(m, s));
            report.add("    A " + row("persistencia de 2023",
                    ensemble(s, persistence, observedCounts(s, k), MEMBERS), s));
            report.add("    B " + row("persistencia de 2023", ensemble(s, persistence,
                    climatology(s, k, perDryDay, perWetDay), MEMBERS), s));
            report.add("    C " + row("persistencia de 2023 (estacao de treino)", ensemble(s, persistence,
                    fromCountModel(s, k, season.get(m.getYear()), regional.monthShare(RegionalCounts.TRAIN,
                            m.getMonthValue())), MEMBERS), s));
            report.add("    D " + row("persistencia de 2023", ensemble(s, persistence,
                    fromLocalCounts(m, k, local, viirsPerAqua), MEMBERS), s));
            report.add("    E " + row("persistencia de 2023", ensemble(s, persistence,
                    withoutMonthWeather(s, k, local, viirsPerAqua), MEMBERS), s));
        }
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("previsao.txt"), report, StandardCharsets.UTF_8);
    }

    private MonthScenario scenario(YearMonth month) throws IOException {
        MonthScenario s = scenarios.get(month);
        if (s == null) {
            s = MonthScenario.careiro(month);
            scenarios.put(month, s);
        }
        return s;
    }

    /** Fração dos focos que caem nas células marcadas. */
    private static double shareOfFocos(List<Integer> cells, boolean[] top) {
        return cells.stream().filter(c -> top[c]).count() / (double) cells.size();
    }

    private static double[] times(double[] a, double[] b) {
        double[] result = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            result[i] = a[i] * b[i];
        }
        return result;
    }

    /** Nível A: kappa vezes os focos observados em cada dia. */
    private static double[] observedCounts(MonthScenario s, double kappa) {
        int[] counts = s.detectionsPerDay(InpeFocos.viirsNppNoaa20());
        double[] expected = new double[counts.length];
        for (int d = 0; d < counts.length; d++) {
            expected[d] = kappa * counts[d];
        }
        return expected;
    }

    /** Nível B: kappa vezes a média de focos de 2023 em dias secos ou úmidos, pelo fator de umidade do dia. */
    private double[] climatology(MonthScenario s, double kappa, double perDryDay, double perWetDay) {
        float[] factors = s.moistureFactors(moisture);
        double[] expected = new double[factors.length];
        for (int d = 0; d < factors.length; d++) {
            expected[d] = kappa * (factors[d] <= 1 ? perDryDay : perWetDay);
        }
        return expected;
    }

    /** Nível C: kappa vezes a estação prevista pelo modelo de perda, na fração do mês, igual em todos os dias. */
    private static double[] fromCountModel(MonthScenario s, double kappa, double season, double monthShare) {
        double[] expected = new double[s.days()];
        Arrays.fill(expected, kappa * season * monthShare / s.days());
        return expected;
    }

    /** Nível D: kappa vezes os focos do AQUA previstos para cada dia, convertidos para o VIIRS. */
    private static double[] fromLocalCounts(YearMonth m, double kappa, LocalCounts local, double viirsPerAqua) {
        double[] aqua = local.dailyAqua(m, LocalCounts.MODEL);
        double[] expected = new double[aqua.length];
        for (int d = 0; d < aqua.length; d++) {
            expected[d] = kappa * viirsPerAqua * aqua[d];
        }
        return expected;
    }

    /** Nível E: kappa vezes os focos do AQUA previstos sem o tempo do mês, convertidos e iguais em todos os dias. */
    private static double[] withoutMonthWeather(MonthScenario s, double kappa, LocalCounts local, double viirsPerAqua) {
        double[] expected = new double[s.days()];
        Arrays.fill(expected, kappa * viirsPerAqua * local.forecastAqua(s.month) / s.days());
        return expected;
    }

    private static List<YearMonth> concat(List<YearMonth> a, List<YearMonth> b) {
        List<YearMonth> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    private Ensemble ensemble(MonthScenario s, IgnitionSampler sampler, double[] expected, int members) {
        float[] factors = spreadFactors(s);
        List<BurnedAreaComparison> results = new ArrayList<>();
        double[] pixelFrequency = null;
        boolean[] observed = null;
        double[] cellFrequency = new double[s.grid.width() * s.grid.height()];
        for (int m = 0; m < members; m++) {
            byte[] state = s.forecast(params, factors, STEPS_PER_DAY, FireDemo.SEED + m, expected, sampler, 1000 + m);
            results.add(BurnedAreaComparison.compare(s.grid, state, s.burned, CalibrationRun.PIXEL_THRESHOLD));
            var pixels = BurnedAreaComparison.pixels(s.grid, state, s.burned, CalibrationRun.PIXEL_THRESHOLD);
            if (pixelFrequency == null) {
                pixelFrequency = new double[pixels.ids().length];
                observed = pixels.observed();
            }
            for (int i = 0; i < pixelFrequency.length; i++) {
                pixelFrequency[i] += pixels.simulated()[i] ? 1.0 / members : 0;
            }
            for (int i = 0; i < state.length; i++) {
                cellFrequency[i] += state[i] == CellState.BURNED || state[i] == CellState.BURNING ? 1.0 / members : 0;
            }
        }
        boolean anyBurned = false;
        boolean anyUnburned = false;
        for (boolean o : observed) {
            anyBurned |= o;
            anyUnburned |= !o;
        }
        double auc = anyBurned && anyUnburned ? Roc.auc(pixelFrequency, observed) : Double.NaN;
        double total = 0;
        for (double e : expected) {
            total += e;
        }
        return new Ensemble(results, auc, total, cellFrequency);
    }

    private static double observedHectares(MonthScenario s) {
        return BurnedAreaComparison.compare(s.grid, new byte[s.grid.width() * s.grid.height()], s.burned,
                CalibrationRun.PIXEL_THRESHOLD).observedHectares();
    }

    /** Sem pixel queimado no AQ1km, IoU e razão de área não têm sentido: uma rodada sem fogo "acerta" o vazio. */
    private static String row(String name, Ensemble e, MonthScenario s) {
        double observed = observedHectares(s);
        String skill = observed == 0 ? "IoU n/d (nada queimado no AQ1km)"
                : String.format(Locale.ROOT, "IoU %.3f +- %.3f", e.meanIou(), e.sdIou());
        String ratio = observed == 0 ? "n/d" : String.format(Locale.ROOT, "x%.2f", e.meanHectares() / observed);
        return String.format(Locale.ROOT, "%-22s %5.0f ignicoes | %s | area %6.0f ha (%s) | AUC por pixel %s", name,
                e.expectedIgnitions(), skill, e.meanHectares(), ratio,
                Double.isNaN(e.pixelAuc()) ? "n/d" : String.format(Locale.ROOT, "%.3f", e.pixelAuc()));
    }

    private String header(YearMonth m, MonthScenario s) {
        int dry = 0;
        for (float factor : s.moistureFactors(moisture)) {
            dry += factor <= 1 ? 1 : 0;
        }
        return String.format(Locale.ROOT, "  %s: %d focos VIIRS (%d sem o NOAA-21), %d dias secos de %d, area"
                + " observada %.0f ha", m, s.detections.size(),
                Arrays.stream(s.detectionsPerDay(InpeFocos.viirsNppNoaa20())).sum(), dry, s.days(),
                observedHectares(s));
    }

    /** Frequência de queima por célula (do escuro ao laranja) e contorno dos pixels queimados do AQ1km, em ciano. */
    private static BufferedImage frequencyMap(MonthScenario s, double[] frequency) {
        GeoGrid grid = s.grid;
        BufferedImage image = IgnitionRun.map(grid, frequency, List.of());
        boolean[] seen = new boolean[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                seen[y * grid.width() + x] = s.burned.classAt(grid.latitudeOf(y), grid.longitudeOf(x)) == 1;
            }
        }
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                int i = y * grid.width() + x;
                boolean edge = seen[i] && (x == 0 || y == 0 || x == grid.width() - 1 || y == grid.height() - 1
                        || !seen[i - 1] || !seen[i + 1] || !seen[i - grid.width()] || !seen[i + grid.width()]);
                if (edge) {
                    image.setRGB(x, grid.height() - 1 - y, 0x00E5FF);
                }
            }
        }
        return image;
    }
}
