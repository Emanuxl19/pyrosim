package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Treina o modelo de ignição com os focos de agosto a novembro de 2023 em Careiro e testa nos de setembro e outubro
 * de 2026. Uso: {@code ./gradlew :pyrosim-app:ignition}.
 */
public final class IgnitionRun {

    private static final String[] GROUP_NAMES = {"floresta", "pasto", "alagavel", "outra vegetacao", "resto"};
    /** 5 células de 30 m: borda é estar a até 150 m de floresta e de vegetação que não é floresta. */
    private static final int EDGE_RADIUS = 5;

    private IgnitionRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/ignicao");
        GeoGrid grid = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f);
        byte[] classes = RealLandscape.classes(grid, WorldCover.forGrid(grid));
        int[] categories = IgnitionModel.categories(classes, grid.width(), grid.height(), EDGE_RADIUS);
        int[] withoutEdge = categories.clone();
        for (int i = 0; i < withoutEdge.length; i++) {
            withoutEdge[i] %= IgnitionModel.GROUPS;
        }

        List<Integer> train = cells(grid, YearMonth.of(2023, 8), YearMonth.of(2023, 9), YearMonth.of(2023, 10),
                YearMonth.of(2023, 11));
        List<Integer> test = cells(grid, YearMonth.of(2026, 9), YearMonth.of(2026, 10));
        IgnitionModel model = IgnitionModel.train(categories, train);
        IgnitionModel classOnly = IgnitionModel.train(withoutEdge, train);

        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "treino: %d focos VIIRS (ago-nov/2023); teste: %d (set-out/2026)",
                train.size(), test.size()));
        report.add("taxa de ignicao por categoria (focos de treino por celula):");
        long[] cells = new long[IgnitionModel.CATEGORIES];
        long[] trainFires = new long[IgnitionModel.CATEGORIES];
        long[] testFires = new long[IgnitionModel.CATEGORIES];
        for (int c : categories) {
            cells[c]++;
        }
        train.forEach(c -> trainFires[categories[c]]++);
        test.forEach(c -> testFires[categories[c]]++);
        for (int c = 0; c < IgnitionModel.CATEGORIES; c++) {
            if (cells[c] > 0) {
                report.add(String.format(Locale.ROOT, "  %-16s %-8s %6.1f%% das celulas | treino %3d focos | teste %3d | taxa %.5f",
                        GROUP_NAMES[c % IgnitionModel.GROUPS], c >= IgnitionModel.GROUPS ? "borda" : "interior",
                        100.0 * cells[c] / categories.length, trainFires[c], testFires[c], model.rateOf(c)));
            }
        }
        var inSample = model.evaluate(train);
        var outOfSample = model.evaluate(test);
        var classOnlyTest = classOnly.evaluate(test);
        report.add(String.format(Locale.ROOT, "classe + borda, no treino (2023): AUC %.3f | lift dos 20%% %.2f",
                inSample.auc(), inSample.liftTop20()));
        report.add(String.format(Locale.ROOT, "classe + borda, no teste (2026):  AUC %.3f | lift dos 20%% %.2f",
                outOfSample.auc(), outOfSample.liftTop20()));
        report.add(String.format(Locale.ROOT, "so a classe, no teste (2026):     AUC %.3f | lift dos 20%% %.2f",
                classOnlyTest.auc(), classOnlyTest.liftTop20()));
        report.add("acaso: AUC 0,500 | lift 1,00");
        report.forEach(System.out::println);

        Files.createDirectories(output);
        Files.write(output.resolve("ignicao.txt"), report, StandardCharsets.UTF_8);
        ImageIO.write(map(grid, model.scores(), test), "png", output.resolve("ignicao.png").toFile());
    }

    private static List<Integer> cells(GeoGrid grid, YearMonth... months) throws IOException {
        List<Integer> cells = new ArrayList<>();
        for (YearMonth m : months) {
            for (FireDetection f : InpeFocos.read(InpeFocos.monthlyBrazil(m), InpeFocos.inside(grid).and(InpeFocos.viirs()))) {
                grid.cellOf(f.latitude(), f.longitude()).ifPresent(c -> cells.add(c.y() * grid.width() + c.x()));
            }
        }
        return cells;
    }

    /** Nota por célula em escala de cinza a laranja (norte para cima), com os focos de teste em ciano. */
    static BufferedImage map(GeoGrid grid, double[] scores, List<Integer> test) {
        double max = 0;
        for (int i = 0; i < grid.width() * grid.height(); i++) {
            max = Math.max(max, scores[i]);
        }
        BufferedImage image = new BufferedImage(grid.width(), grid.height(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                double t = Math.sqrt(scores[y * grid.width() + x] / max);
                int r = (int) (40 + 215 * t);
                int g = (int) (40 + 110 * t);
                int b = (int) (40 * (1 - t));
                image.setRGB(x, grid.height() - 1 - y, (r << 16) | (g << 8) | b);
            }
        }
        mark(image, test, 0x00E5FF);
        return image;
    }

    /** Desenha uma cruz de 3 pixels na cor {@code rgb} em cada célula (índice da grade, norte para cima). */
    static void mark(BufferedImage image, List<Integer> cells, int rgb) {
        for (int cell : cells) {
            int x = cell % image.getWidth();
            int y = image.getHeight() - 1 - cell / image.getWidth();
            for (int k = -1; k <= 1; k++) {
                set(image, x + k, y, rgb);
                set(image, x, y + k, rgb);
            }
        }
    }

    private static void set(BufferedImage image, int x, int y, int rgb) {
        if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) {
            image.setRGB(x, y, rgb);
        }
    }
}
