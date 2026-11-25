package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Testa a persistência espacial em Careiro: a densidade dos focos VIIRS de um período passado prevê onde surgem os
 * focos seguintes? Uso: {@code ./gradlew :pyrosim-app:persistence}.
 * <p>
 * O desvio do núcleo é escolhido sem olhar 2026, em 2024: a densidade de ago-nov/2023 contra os focos de ago-nov/2024
 * (persistência de um ano) e a de cada mês de 2024 contra o mês seguinte (persistência de um mês). Com esses
 * desvios, o teste em setembro e outubro de 2026 compara a densidade de 2023 (os mesmos focos que treinaram o modelo
 * por classe), a de 2025 (o ano anterior), a de 2023 a 2025 e a do mês anterior. Os focos vêm da
 * {@link FocusHistory}.
 */
public final class PersistenceRun {

    private static final double[] SIGMA_METERS = {150, 300, 600, 1200, 2400, 4800};
    private static final List<YearMonth> TEST = List.of(YearMonth.of(2026, 9), YearMonth.of(2026, 10));

    private final GeoGrid grid = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512,
            30f);
    private final FocusHistory history = new FocusHistory(grid);

    private PersistenceRun() {
    }

    public static void main(String[] args) throws IOException {
        new PersistenceRun().run(Path.of(args.length > 0 ? args[0] : "results/persistencia"));
    }

    private void run(Path output) throws IOException {
        List<String> report = new ArrayList<>();
        List<Integer> train2023 = history.inner(FocusHistory.season(2023));
        List<Integer> target2024 = history.inner(FocusHistory.season(2024));
        report.add(String.format(Locale.ROOT, "focos VIIRS na grade: ago-nov/2023 %d | ago-nov/2024 %d"
                + " | ago-nov/2025 %d | ago/2026 %d | set/2026 %d | out/2026 %d", train2023.size(), target2024.size(),
                history.inner(FocusHistory.season(2025)).size(),
                history.inner(List.of(YearMonth.of(2026, 8))).size(),
                history.inner(List.of(TEST.get(0))).size(), history.inner(List.of(TEST.get(1))).size()));

        double[] classScores = history.classScores(FocusHistory.season(2023));

        report.add("");
        report.add("validacao em 2024 (escolhe o desvio do nucleo sem olhar 2026):");
        report.add("  " + row("classe de cobertura (focos de 2023)", IgnitionModel.evaluate(classScores, target2024)));
        double annualSigma = 0;
        double annualAuc = -1;
        double monthlySigma = 0;
        double monthlyAuc = -1;
        for (double sigma : SIGMA_METERS) {
            var annual = IgnitionModel.evaluate(history.density(FocusHistory.season(2023), sigma), target2024);
            List<Integer> sizes = new ArrayList<>();
            List<IgnitionModel.Evaluation> months = new ArrayList<>();
            for (int month = 9; month <= 11; month++) {
                List<Integer> target = history.inner(List.of(YearMonth.of(2024, month)));
                sizes.add(target.size());
                double[] previous = history.density(List.of(YearMonth.of(2024, month - 1)), sigma);
                months.add(IgnitionModel.evaluate(previous, target));
            }
            var monthly = pooled(months, sizes);
            report.add(String.format(Locale.ROOT, "  desvio %4.0f m | 2023 -> 2024: AUC %.3f lift %.2f"
                    + " | mes anterior (set-nov/2024): AUC %.3f lift %.2f", sigma, annual.auc(), annual.liftTop20(),
                    monthly.auc(), monthly.liftTop20()));
            if (annual.auc() > annualAuc) {
                annualAuc = annual.auc();
                annualSigma = sigma;
            }
            if (monthly.auc() > monthlyAuc) {
                monthlyAuc = monthly.auc();
                monthlySigma = sigma;
            }
        }
        report.add(String.format(Locale.ROOT, "  escolhidos: %.0f m para um ano de distancia, %.0f m para um mes",
                annualSigma, monthlySigma));

        double[] from2023 = history.density(FocusHistory.season(2023), annualSigma);
        double[] from2025 = history.density(FocusHistory.season(2025), annualSigma);
        List<YearMonth> threeYears = new ArrayList<>(FocusHistory.season(2023));
        threeYears.addAll(FocusHistory.season(2024));
        threeYears.addAll(FocusHistory.season(2025));
        double[] from2023To2025 = history.density(threeYears, annualSigma);
        Map<String, double[][]> variants = new LinkedHashMap<>();
        variants.put("classe de cobertura (focos de 2023)", new double[][] {classScores, classScores});
        variants.put("persistencia de ago-nov/2023", new double[][] {from2023, from2023});
        variants.put("persistencia de ago-nov/2025", new double[][] {from2025, from2025});
        variants.put("persistencia de ago-nov/2023 a 2025", new double[][] {from2023To2025, from2023To2025});
        variants.put("persistencia do mes anterior", new double[][] {
                history.density(List.of(TEST.get(0).minusMonths(1)), monthlySigma),
                history.density(List.of(TEST.get(1).minusMonths(1)), monthlySigma)});

        report.add("");
        report.add("teste em 2026 (set | out | os dois juntos):");
        List<Integer> sizes = new ArrayList<>();
        for (YearMonth m : TEST) {
            sizes.add(history.inner(List.of(m)).size());
        }
        for (var variant : variants.entrySet()) {
            List<IgnitionModel.Evaluation> months = new ArrayList<>();
            for (int k = 0; k < TEST.size(); k++) {
                months.add(IgnitionModel.evaluate(variant.getValue()[k], history.inner(List.of(TEST.get(k)))));
            }
            var both = pooled(months, sizes);
            report.add(String.format(Locale.ROOT, "  %-36s AUC %.3f %.3f %.3f | lift %.2f %.2f %.2f", variant.getKey(),
                    months.get(0).auc(), months.get(1).auc(), both.auc(), months.get(0).liftTop20(),
                    months.get(1).liftTop20(), both.liftTop20()));
        }
        report.add("acaso: AUC 0,500 | lift 1,00 (maximo do lift: 5,00)");

        // depois do teste: quanto o resultado de 2026 depende do desvio escolhido com os poucos focos de 2024
        report.add("");
        report.add("sensibilidade ao desvio (diagnostico; olha 2026, nao escolhe nada):");
        for (double sigma : SIGMA_METERS) {
            double[] scores = history.density(FocusHistory.season(2023), sigma);
            List<IgnitionModel.Evaluation> months = new ArrayList<>();
            for (YearMonth m : TEST) {
                months.add(IgnitionModel.evaluate(scores, history.inner(List.of(m))));
            }
            var both = pooled(months, sizes);
            report.add(String.format(Locale.ROOT, "  persistencia de 2023, desvio %4.0f m: AUC %.3f %.3f %.3f"
                    + " | lift %.2f %.2f %.2f", sigma, months.get(0).auc(), months.get(1).auc(), both.auc(),
                    months.get(0).liftTop20(), months.get(1).liftTop20(), both.liftTop20()));
        }
        report.forEach(System.out::println);

        Files.createDirectories(output);
        Files.write(output.resolve("persistencia.txt"), report, StandardCharsets.UTF_8);
        // setembro em ciano, outubro em magenta, sobre a densidade de 2023
        BufferedImage image = IgnitionRun.map(grid, from2023, history.inner(List.of(TEST.get(0))));
        IgnitionRun.mark(image, history.inner(List.of(TEST.get(1))), 0xFF40FF);
        ImageIO.write(image, "png", output.resolve("persistencia-2023.png").toFile());
    }

    private static String row(String name, IgnitionModel.Evaluation e) {
        return String.format(Locale.ROOT, "%-36s AUC %.3f lift %.2f", name, e.auc(), e.liftTop20());
    }

    /** Junta avaliações de meses diferentes: AUC e lift são médias por foco, então pesam pelo número de focos. */
    private static IgnitionModel.Evaluation pooled(List<IgnitionModel.Evaluation> evaluations, List<Integer> sizes) {
        double auc = 0;
        double lift = 0;
        double total = 0;
        for (int i = 0; i < evaluations.size(); i++) {
            auc += evaluations.get(i).auc() * sizes.get(i);
            lift += evaluations.get(i).liftTop20() * sizes.get(i);
            total += sizes.get(i);
        }
        return new IgnitionModel.Evaluation(auc / total, lift / total);
    }
}
