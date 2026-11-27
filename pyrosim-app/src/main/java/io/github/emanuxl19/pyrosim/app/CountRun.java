package io.github.emanuxl19.pyrosim.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Quanto queima: a quantidade de focos VIIRS de agosto a novembro nos blocos da {@link RegionalCounts}, prevista com
 * o que se sabe antes de agosto. Uso: {@code ./gradlew :pyrosim-app:count}.
 * <p>
 * Quatro regressões de Poisson, treinadas nas estações de 2023 a 2025 e testadas em 2026: só intercepto,
 * persistência (focos da estação anterior), perda de floresta (do ano anterior e acumulada) e as duas juntas.
 */
public final class CountRun {

    private CountRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/contagem");
        RegionalCounts data = RegionalCounts.load();
        int blocks = data.blocks();
        int careiro = data.careiroBlock;

        List<String> report = new ArrayList<>();
        report.add(data.description);
        report.add("focos VIIRS (NPP e NOAA-20) de ago-nov e perda de floresta do ano anterior, na regiao e em"
                + " Careiro:");
        for (int year = RegionalCounts.FIRST_SEASON + 1; year <= RegionalCounts.LAST_SEASON; year++) {
            double regionFocos = 0;
            double regionLoss = 0;
            int empty = 0;
            for (int b = 0; b < blocks; b++) {
                regionFocos += data.focos(year, b);
                regionLoss += data.lossHectares(b, year - 1);
                empty += data.focos(year, b) == 0 ? 1 : 0;
            }
            report.add(String.format(Locale.ROOT, "  %d: regiao %6.0f focos (%d blocos sem foco), perda em %d %7.0f ha"
                    + " | Careiro %4.0f focos, perda %5.0f ha", year, regionFocos, empty, year - 1, regionLoss,
                    data.focos(year, careiro), data.lossHectares(careiro, year - 1)));
        }
        report.add(String.format(Locale.ROOT, "fracao dos focos por mes (2023 a 2025): ago %.2f | set %.2f | out %.2f"
                + " | nov %.2f", data.monthShare(RegionalCounts.TRAIN, 8), data.monthShare(RegionalCounts.TRAIN, 9),
                data.monthShare(RegionalCounts.TRAIN, 10), data.monthShare(RegionalCounts.TRAIN, 11)));

        // blocos ativos: tiveram foco em alguma estação conhecida antes do teste
        List<Integer> active = new ArrayList<>();
        for (int b = 0; b < blocks; b++) {
            for (int year = RegionalCounts.FIRST_SEASON; year < RegionalCounts.TEST; year++) {
                if (data.focos(year, b) > 0) {
                    active.add(b);
                    break;
                }
            }
        }
        report.add(String.format(Locale.ROOT, "%d blocos ativos (com foco em alguma estacao de %d a %d)",
                active.size(), RegionalCounts.FIRST_SEASON, RegionalCounts.TEST - 1));

        Map<String, int[]> models = new LinkedHashMap<>();
        models.put("so intercepto", new int[] {});
        models.put("persistencia", new int[] {0});
        models.put("perda (ano anterior e acumulada)", RegionalCounts.LOSS_MODEL);
        models.put("persistencia + perda", new int[] {0, 1, 2});

        report.add("");
        report.add("regressao de Poisson em log(1 + x), treino nas estacoes " + RegionalCounts.TRAIN + ", teste em "
                + RegionalCounts.TEST + ":");
        report.add("  variaveis: [0] focos da estacao anterior, [1] perda no ano anterior (ha),"
                + " [2] perda acumulada (ha)");
        for (var model : models.entrySet()) {
            var fit = data.fit(RegionalCounts.TRAIN, model.getValue());
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-34s coef", model.getKey()));
            for (double coefficient : fit.coefficients()) {
                line.append(String.format(Locale.ROOT, " %+.3f", coefficient));
            }
            report.add(line.toString());
            for (int year = RegionalCounts.FIRST_SEASON + 1; year <= RegionalCounts.LAST_SEASON; year++) {
                double[] observed = new double[blocks];
                double[] predicted = new double[blocks];
                for (int b = 0; b < blocks; b++) {
                    observed[b] = data.focos(year, b);
                    predicted[b] = fit.predict(data.features(year, b, model.getValue()));
                }
                double[] activeObserved = active.stream().mapToDouble(b -> observed[b]).toArray();
                double[] activePredicted = active.stream().mapToDouble(b -> predicted[b]).toArray();
                String role = year == RegionalCounts.TEST ? " (teste)"
                        : RegionalCounts.TRAIN.contains(year) ? " (treino)" : "";
                report.add(String.format(Locale.ROOT, "    %d%s: Spearman %s (ativos %s) | desvio por bloco %6.2f"
                        + " | total %6.0f previsto, %6.0f observado | Careiro %5.0f previsto, %4.0f observado", year,
                        role, spearman(predicted, observed), spearman(activePredicted, activeObserved),
                        PoissonRegression.deviance(observed, predicted) / blocks, sum(predicted), sum(observed),
                        predicted[careiro], observed[careiro]));
            }
        }
        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("contagem.txt"), report, StandardCharsets.UTF_8);
    }

    /** Spearman, ou "n/d" quando as previsões são todas iguais (modelo só com intercepto). */
    private static String spearman(double[] predicted, double[] observed) {
        double rho = Ranks.spearman(predicted, observed);
        return Double.isNaN(rho) ? "  n/d " : String.format(Locale.ROOT, "%+.3f", rho);
    }

    private static double sum(double[] values) {
        double total = 0;
        for (double v : values) {
            total += v;
        }
        return total;
    }
}
