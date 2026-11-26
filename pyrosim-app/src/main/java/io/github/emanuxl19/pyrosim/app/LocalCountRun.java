package io.github.emanuxl19.pyrosim.app;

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
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Quantos focos Careiro terá no mês? Uso: {@code ./gradlew :pyrosim-app:localcount}.
 * <p>
 * Os focos diários do AQUA na grade de Careiro, de agosto a outubro de 2004 a 2025, numa regressão de Poisson
 * contra o tempo do ERA5 do dia ({@link LocalCounts}). A validação deixa um ano inteiro de fora; o modelo é escolhido
 * pelo ganho sobre a média no log do total da estação, e 2026 é o teste. O nível B da previsão (fases 7 e 8) é
 * representado pela variável "dia seco em Careiro".
 */
public final class LocalCountRun {

    private static final int[] SEPTEMBER = {31, 61};
    private static final int[] OCTOBER = {61, 92};
    private static final List<YearMonth> SHOWN = List.of(YearMonth.of(2024, 9), YearMonth.of(2024, 10),
            YearMonth.of(2025, 9), YearMonth.of(2025, 10), YearMonth.of(2026, 9), YearMonth.of(2026, 10));

    /** Modelos comparados: índices das variáveis de {@link LocalCounts#FEATURES}. */
    static final Map<String, int[]> MODELS = new LinkedHashMap<>();

    static {
        MODELS.put("so intercepto", new int[] {});
        MODELS.put("fator regional", new int[] {0});
        MODELS.put("fator regional, 30 dias", new int[] {1});
        MODELS.put("deficit regional", new int[] {2});
        MODELS.put("fator em Careiro", new int[] {3});
        MODELS.put("dia seco em Careiro", new int[] {4});
    }

    private LocalCountRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/contagem-local");
        LocalCounts local = LocalCounts.load();
        SeasonTable t = local.table;
        List<String> report = new ArrayList<>();
        report.add("focos do AQUA na grade de Careiro (15,36 km), ago-out, e o tempo do ERA5 (variaveis:");
        for (int k = 0; k < LocalCounts.FEATURES.size(); k++) {
            report.add(String.format(Locale.ROOT, "  [%d] %s", k, LocalCounts.FEATURES.get(k)));
        }
        report.add(")");
        report.add("  ano  | ago-out | set | out | [0] set / out | [1] set / out | [2] set / out | [3] set / out"
                + " | [4] dias set / out");
        for (int year = t.firstYear(); year <= t.lastYear(); year++) {
            report.add(String.format(Locale.ROOT, "  %d | %7.0f | %3.0f | %3.0f |   %.2f / %.2f |   %.2f / %.2f |"
                    + "   %.2f / %.2f |   %.2f / %.2f |      %2.0f / %2.0f", year, t.total(year),
                    t.total(year, SEPTEMBER[0], SEPTEMBER[1]), t.total(year, OCTOBER[0], OCTOBER[1]),
                    mean(t, year, 0, SEPTEMBER), mean(t, year, 0, OCTOBER), mean(t, year, 1, SEPTEMBER),
                    mean(t, year, 1, OCTOBER), mean(t, year, 2, SEPTEMBER), mean(t, year, 2, OCTOBER),
                    mean(t, year, 3, SEPTEMBER), mean(t, year, 3, OCTOBER),
                    mean(t, year, 4, SEPTEMBER) * 30, mean(t, year, 4, OCTOBER) * 31));
        }

        int trainYears = LocalCounts.TEST - LocalCounts.FIRST;
        double[] observedLog = new double[trainYears];
        for (int y = 0; y < trainYears; y++) {
            observedLog[y] = Math.log(t.total(LocalCounts.FIRST + y));
        }
        double climatologyError = squaredError(LeastSquares.leaveOneOut(new double[trainYears][0], observedLog),
                observedLog);

        report.add("");
        report.add(String.format(Locale.ROOT, "validacao deixando um ano de fora em %d-%d (o ano de teste %d fica sempre"
                + " de fora):", LocalCounts.FIRST, LocalCounts.TEST - 1, LocalCounts.TEST));
        report.add("  total: ganho sobre a media no log do total da estacao | meses: erro medio de log(1 + focos)"
                + " em setembro e outubro");
        StringBuilder observedLine = new StringBuilder("  observado:");
        for (YearMonth m : SHOWN) {
            observedLine.append(String.format(Locale.ROOT, " %s %.0f |", m, monthTotal(t, m)));
        }
        report.add(observedLine.toString());
        String best = null;
        double bestGain = Double.NEGATIVE_INFINITY;
        for (var model : MODELS.entrySet()) {
            int[] chosen = model.getValue();
            double[] looLog = new double[trainYears];
            double[] looTotal = new double[trainYears];
            double monthError = 0;
            for (int y = 0; y < trainYears; y++) {
                int year = LocalCounts.FIRST + y;
                PoissonRegression fit = t.fit(chosen, Set.of(year, LocalCounts.TEST));
                double[] predicted = t.predict(fit, year, chosen);
                looTotal[y] = sum(predicted, 0, predicted.length);
                looLog[y] = Math.log(looTotal[y]);
                for (int[] month : List.of(SEPTEMBER, OCTOBER)) {
                    monthError += Math.abs(Math.log1p(sum(predicted, month[0], month[1]))
                            - Math.log1p(t.total(year, month[0], month[1]))) / (2 * trainYears);
                }
            }
            double[] observedTotal = new double[trainYears];
            for (int y = 0; y < trainYears; y++) {
                observedTotal[y] = t.total(LocalCounts.FIRST + y);
            }
            StringBuilder months = new StringBuilder();
            double shownError = 0;
            for (YearMonth m : SHOWN) {
                double predicted = sum(local.dailyAqua(m, chosen));
                shownError += Math.abs(Math.log1p(predicted) - Math.log1p(monthTotal(t, m))) / SHOWN.size();
                months.append(String.format(Locale.ROOT, " %s %.1f |", m, predicted));
            }
            months.append(String.format(Locale.ROOT, " erro nesses meses %.2f |", shownError));
            StringBuilder coefficients = new StringBuilder();
            for (double c : t.fit(chosen, Set.of(LocalCounts.TEST)).coefficients()) {
                coefficients.append(String.format(Locale.ROOT, " %+.3f", c));
            }
            double gain = 1 - squaredError(looLog, observedLog) / climatologyError;
            if (gain > bestGain) {
                bestGain = gain;
                best = model.getKey();
            }
            report.add(String.format(Locale.ROOT, "  %-24s | total: ganho %+.2f, Spearman dos anos %+.2f | meses: erro"
                    + " %.2f |%s coef%s", model.getKey(), gain,
                    Ranks.spearman(looTotal, observedTotal), monthError, months, coefficients));
        }

        report.add(String.format(Locale.ROOT, "  escolhido pelo ganho no total: %s (o nivel D da previsao usa as"
                + " variaveis %s); os meses de 2024 a 2026 e o erro neles nao escolhem nada", best,
                Arrays.toString(LocalCounts.MODEL)));

        // fase 15: a contagem do mês só com o que se sabe no último dia do mês anterior
        report.add("");
        report.add(String.format(Locale.ROOT, "sem o tempo do mes (o que se sabe no ultimo dia do mes anterior),"
                + " setembro e outubro de %d-%d, deixando um ano de fora:", LocalCounts.FIRST, LocalCounts.TEST - 1));
        report.add("  erro medio de log(1 + focos) nesses meses | previsto nos meses de 2024 a 2026 | erro nesses meses");
        Map<String, ToDoubleFunction<YearMonth>> forecasts = new LinkedHashMap<>();
        forecasts.put("tempo do mes (ERA5, fase 14)", m -> sum(local.dailyAqua(m, LocalCounts.MODEL)));
        forecasts.put(LocalCounts.Forecast.CONSTANT.toString(), local::constantAqua);
        forecasts.put(LocalCounts.Forecast.CLIMATOLOGY.toString(), local::climatologyAqua);
        forecasts.put(LocalCounts.Forecast.PERSISTENCE.toString(), local::persistenceAqua);
        String bestForecast = null;
        double bestForecastError = Double.POSITIVE_INFINITY;
        for (var forecast : forecasts.entrySet()) {
            double error = 0;
            for (int year = LocalCounts.FIRST; year < LocalCounts.TEST; year++) {
                for (int month = 9; month <= 10; month++) {
                    YearMonth m = YearMonth.of(year, month);
                    error += Math.abs(Math.log1p(forecast.getValue().applyAsDouble(m))
                            - Math.log1p(local.monthAqua(m))) / (2 * trainYears);
                }
            }
            StringBuilder months = new StringBuilder();
            double shownError = 0;
            for (YearMonth m : SHOWN) {
                double predicted = forecast.getValue().applyAsDouble(m);
                shownError += Math.abs(Math.log1p(predicted) - Math.log1p(local.monthAqua(m))) / SHOWN.size();
                months.append(String.format(Locale.ROOT, " %s %.1f |", m, predicted));
            }
            if (!forecast.getKey().startsWith("tempo do mes") && error < bestForecastError) {
                bestForecastError = error;
                bestForecast = forecast.getKey();
            }
            report.add(String.format(Locale.ROOT, "  %-28s | erro %.2f |%s erro nesses meses %.2f", forecast.getKey(),
                    error, months, shownError));
        }
        StringBuilder persistence = new StringBuilder();
        for (double c : local.persistenceFit(LocalCounts.TEST).coefficients()) {
            persistence.append(String.format(Locale.ROOT, " %+.3f", c));
        }
        report.add("  fator dos 30 dias antes, ajustado em " + LocalCounts.FIRST + "-" + (LocalCounts.TEST - 1)
                + ": coef" + persistence);
        report.add(String.format(Locale.ROOT, "  fator dos 30 dias antes de cada mes: %s",
                previousFactors(local)));
        report.add(String.format(Locale.ROOT, "  escolhida pelo erro nos meses de %d-%d, entre as que nao usam o tempo"
                + " do mes: %s (o nivel E da previsao usa: %s)", LocalCounts.FIRST, LocalCounts.TEST - 1, bestForecast,
                LocalCounts.FORECAST));

        double ratio = local.viirsPerAqua();
        report.add("");
        report.add(String.format(Locale.ROOT, "conversao: %.1f focos VIIRS (NPP e NOAA-20) por foco do AQUA em Careiro,"
                + " ago-out/%d", ratio, LocalCounts.CONVERSION_YEAR));
        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("contagem-local.txt"), report, StandardCharsets.UTF_8);
    }

    private static String previousFactors(LocalCounts local) {
        StringBuilder line = new StringBuilder();
        for (YearMonth m : SHOWN) {
            line.append(String.format(Locale.ROOT, "%s %.2f | ", m, local.previousFactor(m)));
        }
        line.append(String.format(Locale.ROOT, "2023-09 %.2f | 2023-10 %.2f", local.previousFactor(YearMonth.of(2023, 9)),
                local.previousFactor(YearMonth.of(2023, 10))));
        return line.toString();
    }

    private static double monthTotal(SeasonTable t, YearMonth m) {
        int[] range = m.getMonthValue() == 9 ? SEPTEMBER : OCTOBER;
        return t.total(m.getYear(), range[0], range[1]);
    }

    /** Média de uma variável nos dias do trecho da estação. */
    private static double mean(SeasonTable t, int year, int feature, int[] range) {
        double total = 0;
        for (int d = range[0]; d < range[1]; d++) {
            total += t.features(year, d)[feature];
        }
        return total / (range[1] - range[0]);
    }

    private static double sum(double[] values) {
        return sum(values, 0, values.length);
    }

    private static double sum(double[] values, int from, int to) {
        double total = 0;
        for (int i = from; i < to; i++) {
            total += values[i];
        }
        return total;
    }

    private static double squaredError(double[] predicted, double[] observed) {
        double total = 0;
        for (int i = 0; i < observed.length; i++) {
            total += (predicted[i] - observed[i]) * (predicted[i] - observed[i]);
        }
        return total;
    }
}
