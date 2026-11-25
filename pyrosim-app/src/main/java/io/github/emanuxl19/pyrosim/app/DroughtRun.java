package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.WaterDeficit;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Seca acumulada e fogo. Uso: {@code ./gradlew :pyrosim-app:drought}.
 * <p>
 * <b>Parte A:</b> os focos diários do AQUA de agosto a outubro, de 2004 a 2026, na região da {@link RegionalCounts},
 * contra o déficit hídrico ({@link WaterDeficit}) e o fator de umidade do dia da fase 5, numa regressão de Poisson.
 * A validação deixa um ano inteiro de fora, e 2026 é o teste.
 * <p>
 * <b>Parte B:</b> o replay de Careiro com o termo de seca no modelo de umidade. O p0 e a escala são escolhidos juntos
 * em ago-nov/2023 pelo IoU médio, com os demais parâmetros da fase 5, e testados em setembro e outubro de 2026.
 */
public final class DroughtRun {

    private static final int FIRST = 2004;
    private static final int TEST = 2026;
    private static final LocalDate ERA5_START = LocalDate.of(2003, 1, 1);
    private static final LocalDate ERA5_END = LocalDate.of(TEST, 10, 31);
    private static final double[] SCALES = {Double.POSITIVE_INFINITY, 800, 400, 200, 100};
    /** Os p0 da busca da fase 5 ao redor do escolhido (0,6), para calibrar junto com a escala da seca. */
    private static final float[] P0 = {0.3f, 0.4f, 0.6f, 0.8f};

    private DroughtRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/seca");
        List<String> report = new ArrayList<>();
        partA(report);
        report.add("");
        partB(report);
        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("seca.txt"), report, StandardCharsets.UTF_8);
    }

    /** Déficit hídrico (mm) e fator de umidade do dia, médias dos 5 pontos do ERA5 da região, por data. */
    private static Map<LocalDate, double[]> regionalWeather() throws IOException {
        FuelMoistureModel phase5 = new FuelMoistureModel(12, CalibrationRun.RAIN_SCALE_MILLIMETERS, 0.5);
        double[][] points = RegionalCounts.era5Points();
        Map<LocalDate, double[]> weather = new HashMap<>();
        for (double[] point : points) {
            List<OpenMeteoDaily.Day> days = OpenMeteoDaily.daily(point[0], point[1], ERA5_START, ERA5_END);
            double[] rain = days.stream().mapToDouble(OpenMeteoDaily.Day::precipitationMillimeters).toArray();
            double[] deficit = WaterDeficit.daily(rain, 0);
            float[] factor = phase5.dailyFactors(days.stream().mapToDouble(OpenMeteoDaily.Day::maxTemperature)
                    .toArray(), days.stream().mapToDouble(OpenMeteoDaily.Day::minHumidity).toArray(), rain);
            for (int i = 0; i < days.size(); i++) {
                double[] sum = weather.computeIfAbsent(days.get(i).date(), d -> new double[2]);
                sum[0] += deficit[i] / points.length;
                sum[1] += factor[i] / points.length;
            }
        }
        return weather;
    }

    private static void partA(List<String> report) throws IOException {
        Map<LocalDate, double[]> weather = regionalWeather();
        int years = TEST - FIRST + 1;
        int days = RegionalCounts.SEASON_DAYS;
        double[][] counts = new double[years][];
        double[][][] features = new double[years][days][]; // [0] fator de umidade, [1] déficit / 100 mm
        for (int year = FIRST; year <= TEST; year++) {
            int[] daily = RegionalCounts.aquaDaily(year);
            counts[year - FIRST] = new double[days];
            for (int d = 0; d < days; d++) {
                double[] w = weather.get(LocalDate.of(year, 8, 1).plusDays(d));
                counts[year - FIRST][d] = daily[d];
                features[year - FIRST][d] = new double[] {w[1], w[0] / 100};
            }
        }

        report.add("PARTE A: focos diarios do AQUA (ago-out) na regiao contra a seca, regressao de Poisson");
        report.add("  ano  | focos | deficit medio ago / set / out (mm) | fator de umidade medio ago / set / out");
        for (int year = FIRST; year <= TEST; year++) {
            double[] deficit = monthMeans(features[year - FIRST], 1, 100);
            double[] factor = monthMeans(features[year - FIRST], 0, 1);
            report.add(String.format(Locale.ROOT, "  %d | %5.0f |     %4.0f / %4.0f / %4.0f              |"
                    + "       %.2f / %.2f / %.2f", year, sum(counts[year - FIRST]), deficit[0], deficit[1],
                    deficit[2], factor[0], factor[1], factor[2]));
        }

        Map<String, int[]> models = new java.util.LinkedHashMap<>();
        models.put("so intercepto", new int[] {});
        models.put("fator de umidade do dia (fase 5)", new int[] {0});
        models.put("deficit hidrico", new int[] {1});
        models.put("deficit + fator", new int[] {0, 1});

        int trainYears = TEST - FIRST;
        double[] observedLogTotal = new double[trainYears];
        for (int y = 0; y < trainYears; y++) {
            observedLogTotal[y] = Math.log(sum(counts[y]));
        }
        double[] climatology = LeastSquares.leaveOneOut(new double[trainYears][0], observedLogTotal);
        double climatologyError = squaredError(climatology, observedLogTotal);

        report.add("");
        report.add(String.format(Locale.ROOT, "validacao deixando um ano de fora em %d-%d; teste em %d:", FIRST,
                TEST - 1, TEST));
        double[] observed2026 = counts[TEST - FIRST];
        double[] observedShare = shares(observed2026);
        report.add(String.format(Locale.ROOT, "  %d observado: %.0f focos | fracao ago %.2f, set %.2f, out %.2f", TEST,
                sum(observed2026), observedShare[0], observedShare[1], observedShare[2]));
        for (var model : models.entrySet()) {
            double[] looLogTotal = new double[trainYears];
            double deviance = 0;
            double shareError = 0;
            List<Double> allPredicted = new ArrayList<>();
            List<Double> allObserved = new ArrayList<>();
            for (int out = 0; out < trainYears; out++) {
                var fit = fit(counts, features, model.getValue(), out);
                double[] predicted = predict(fit, features[out], model.getValue());
                looLogTotal[out] = Math.log(sum(predicted));
                deviance += PoissonRegression.deviance(counts[out], predicted);
                double[] ps = shares(predicted);
                double[] os = shares(counts[out]);
                for (int m = 0; m < 3; m++) {
                    shareError += Math.abs(ps[m] - os[m]) / 3 / trainYears;
                }
                for (int d = 0; d < days; d++) {
                    allPredicted.add(predicted[d]);
                    allObserved.add(counts[out][d]);
                }
            }
            var fit = fit(counts, features, model.getValue(), TEST - FIRST);
            double[] predicted2026 = predict(fit, features[TEST - FIRST], model.getValue());
            double[] share2026 = shares(predicted2026);
            StringBuilder coefficients = new StringBuilder();
            for (double c : fit.coefficients()) {
                coefficients.append(String.format(Locale.ROOT, " %+.3f", c));
            }
            double rho = Ranks.spearman(allPredicted.stream().mapToDouble(Double::doubleValue).toArray(),
                    allObserved.stream().mapToDouble(Double::doubleValue).toArray());
            report.add(String.format(Locale.ROOT, "  %-33s | total do ano: ganho sobre a media %+.2f | dias: desvio"
                    + " %6.1f, Spearman %s | erro na fracao do mes %.3f | %d: %5.0f focos, fracao %.2f / %.2f / %.2f"
                    + " | coef%s", model.getKey(), 1 - squaredError(looLogTotal, observedLogTotal) / climatologyError,
                    deviance / (trainYears * days), Double.isNaN(rho) ? " n/d " : String.format(Locale.ROOT, "%+.2f",
                            rho), shareError, TEST, sum(predicted2026), share2026[0], share2026[1], share2026[2],
                    coefficients));
        }
        report.add("  total do ano: o mesmo ganho sobre a media da fase 9 (log do total, deixando um ano de fora)");
    }

    /** Ajusta com todos os anos de treino menos {@code out} (o índice do ano de teste fica sempre de fora). */
    private static PoissonRegression fit(double[][] counts, double[][][] features, int[] chosen, int out) {
        List<double[]> x = new ArrayList<>();
        List<Double> y = new ArrayList<>();
        for (int year = 0; year < TEST - FIRST; year++) {
            if (year != out) {
                for (int d = 0; d < counts[year].length; d++) {
                    x.add(select(features[year][d], chosen));
                    y.add(counts[year][d]);
                }
            }
        }
        return PoissonRegression.fit(x.toArray(new double[0][]), y.stream().mapToDouble(Double::doubleValue).toArray());
    }

    private static double[] predict(PoissonRegression fit, double[][] yearFeatures, int[] chosen) {
        double[] predicted = new double[yearFeatures.length];
        for (int d = 0; d < predicted.length; d++) {
            predicted[d] = fit.predict(select(yearFeatures[d], chosen));
        }
        return predicted;
    }

    private static void partB(List<String> report) throws IOException {
        report.add("PARTE B: replay de Careiro com seca no modelo de umidade (EMC 12%, 6 passos/dia, atraso 0,5 dia)");
        List<MonthScenario> train = new ArrayList<>();
        for (YearMonth m : FocusHistory.season(2023)) {
            train.add(MonthScenario.careiro(m));
        }
        List<MonthScenario> test = List.of(MonthScenario.careiro(YearMonth.of(TEST, 9)),
                MonthScenario.careiro(YearMonth.of(TEST, 10)));
        for (MonthScenario s : train) {
            report.add(String.format(Locale.ROOT, "  %s: deficit medio em Careiro %.0f mm", s.month,
                    mean(s.waterDeficit)));
        }
        for (MonthScenario s : test) {
            report.add(String.format(Locale.ROOT, "  %s: deficit medio em Careiro %.0f mm", s.month,
                    mean(s.waterDeficit)));
        }

        // IoU médio em ago-nov/2023 para cada p0 e escala; a linha de p0 0,6 é a da fase 5 com a seca somada
        double[][] trainIou = new double[P0.length][SCALES.length];
        int bestP = 0;
        int bestS = 0;
        for (int p = 0; p < P0.length; p++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  p0 %.1f:", P0[p]));
            for (int k = 0; k < SCALES.length; k++) {
                for (MonthScenario s : train) {
                    trainIou[p][k] += replay(s, P0[p], SCALES[k]).iou() / train.size();
                }
                line.append(String.format(Locale.ROOT, " | %s %.3f", label(SCALES[k]), trainIou[p][k]));
                if (trainIou[p][k] > trainIou[bestP][bestS]) {
                    bestP = p;
                    bestS = k;
                }
            }
            report.add(line.toString());
        }
        int phase5 = 2; // p0 0,6
        int bestScaleAt06 = 0;
        for (int k = 1; k < SCALES.length; k++) {
            if (trainIou[phase5][k] > trainIou[phase5][bestScaleAt06]) {
                bestScaleAt06 = k;
            }
        }
        report.add(String.format(Locale.ROOT, "  IoU medio em ago-nov/2023 acima; com p0 0,6 a escolha e %s;"
                + " escolhendo p0 e escala juntos, p0 %.1f e %s", label(SCALES[bestScaleAt06]), P0[bestP],
                label(SCALES[bestS])));

        for (MonthScenario s : test) {
            report.add(String.format(Locale.ROOT, "  teste %s, fase 5 (p0 0,6, sem seca):    %s", s.month,
                    CalibrationRun.metrics(replay(s, 0.6f, Double.POSITIVE_INFINITY))));
            report.add(String.format(Locale.ROOT, "  teste %s, escolha conjunta (p0 %.1f, %s): %s", s.month,
                    P0[bestP], label(SCALES[bestS]), CalibrationRun.metrics(replay(s, P0[bestP], SCALES[bestS]))));
        }
        report.add("  diagnostico (olha 2026, nao escolhe nada): p0 0,6 com cada escala");
        for (MonthScenario s : test) {
            for (double scale : SCALES) {
                report.add(String.format(Locale.ROOT, "    %s, %-9s %s", s.month, label(scale),
                        CalibrationRun.metrics(replay(s, 0.6f, scale))));
            }
        }
    }

    private static BurnedAreaComparison replay(MonthScenario s, float p0, double scale) {
        float[] factors = s.moistureFactors(new FuelMoistureModel(12, CalibrationRun.RAIN_SCALE_MILLIMETERS, 0.5,
                scale));
        return BurnedAreaComparison.compare(s.grid, s.replay(CalibrationRun.params(p0), factors, 6, FireDemo.SEED),
                s.burned, CalibrationRun.PIXEL_THRESHOLD);
    }

    private static String label(double scale) {
        return Double.isInfinite(scale) ? "sem seca" : String.format(Locale.ROOT, "%.0f mm", scale);
    }

    /** Média de agosto, setembro e outubro de uma variável dos dias da estação, vezes {@code times}. */
    private static double[] monthMeans(double[][] yearFeatures, int index, double times) {
        int[] start = {0, 31, 61, 92};
        double[] means = new double[3];
        for (int m = 0; m < 3; m++) {
            for (int d = start[m]; d < start[m + 1]; d++) {
                means[m] += yearFeatures[d][index] * times / (start[m + 1] - start[m]);
            }
        }
        return means;
    }

    /** Fração de agosto (31 dias), setembro (30) e outubro (31) no total da estação. */
    private static double[] shares(double[] daily) {
        int[] start = {0, 31, 61, 92};
        double total = sum(daily);
        double[] shares = new double[3];
        for (int m = 0; m < 3; m++) {
            for (int d = start[m]; d < start[m + 1]; d++) {
                shares[m] += daily[d] / total;
            }
        }
        return shares;
    }

    private static double[] select(double[] all, int[] chosen) {
        double[] result = new double[chosen.length];
        for (int k = 0; k < chosen.length; k++) {
            result[k] = all[chosen[k]];
        }
        return result;
    }

    private static double sum(double[] values) {
        double total = 0;
        for (double v : values) {
            total += v;
        }
        return total;
    }

    private static double mean(double[] values) {
        return sum(values) / values.length;
    }

    private static double squaredError(double[] predicted, double[] observed) {
        double total = 0;
        for (int i = 0; i < observed.length; i++) {
            total += (predicted[i] - observed[i]) * (predicted[i] - observed[i]);
        }
        return total;
    }
}
