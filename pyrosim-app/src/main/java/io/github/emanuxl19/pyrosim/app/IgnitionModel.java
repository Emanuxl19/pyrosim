package io.github.emanuxl19.pyrosim.app;

import java.util.Arrays;
import java.util.List;

/**
 * Onde surgem focos novos: taxa de ignição por categoria de célula, estimada com os focos de um período e testada
 * em outro.
 * <p>
 * A categoria combina a classe de cobertura (floresta, pasto, área alagável, outra vegetação ou o resto) com o fato
 * de a célula estar numa <b>borda</b>: a até {@code edgeRadius} células dela há floresta e também vegetação queimável
 * que não é floresta. Desmatamento e queimada de pasto costumam começar nas bordas.
 */
final class IgnitionModel {

    static final int GROUPS = 5;
    static final int CATEGORIES = 2 * GROUPS;

    /** Avaliação nos focos de teste: AUC (0,5 = acaso) e quantas vezes mais focos caem nos 20% de nota mais alta. */
    record Evaluation(double auc, double liftTop20) {
    }

    private final int[] categories;
    private final double[] rate;

    private IgnitionModel(int[] categories, double[] rate) {
        this.categories = categories;
        this.rate = rate;
    }

    private static int group(int landCoverClass) {
        return switch (landCoverClass) {
            case 10 -> 0;          // floresta
            case 30 -> 1;          // campo e pasto
            case 90 -> 2;          // área alagável herbácea
            case 20, 40, 95 -> 3;  // arbusto, agricultura, mangue
            default -> 4;          // água, urbano, solo exposto, sem dado
        };
    }

    static int category(int landCoverClass, boolean edge) {
        return group(landCoverClass) + (edge ? GROUPS : 0);
    }

    /** Categoria de cada célula; a borda olha um quadrado de lado {@code 2 * edgeRadius + 1} em volta. */
    static int[] categories(byte[] classes, int width, int height, int edgeRadius) {
        int n = width * height;
        // somas acumuladas 2D de "é floresta" e "é vegetação queimável que não é floresta", para contar em O(1)
        int[] forest = new int[(width + 1) * (height + 1)];
        int[] other = new int[(width + 1) * (height + 1)];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int g = group(classes[y * width + x] & 0xFF);
                int i = (y + 1) * (width + 1) + x + 1;
                forest[i] = forest[i - 1] + forest[i - width - 1] - forest[i - width - 2] + (g == 0 ? 1 : 0);
                other[i] = other[i - 1] + other[i - width - 1] - other[i - width - 2] + (g >= 1 && g <= 3 ? 1 : 0);
            }
        }
        int[] result = new int[n];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int x0 = Math.max(0, x - edgeRadius);
                int x1 = Math.min(width, x + edgeRadius + 1);
                int y0 = Math.max(0, y - edgeRadius);
                int y1 = Math.min(height, y + edgeRadius + 1);
                boolean edge = box(forest, width, x0, y0, x1, y1) > 0 && box(other, width, x0, y0, x1, y1) > 0;
                result[y * width + x] = category(classes[y * width + x] & 0xFF, edge);
            }
        }
        return result;
    }

    private static int box(int[] sums, int width, int x0, int y0, int x1, int y1) {
        int w = width + 1;
        return sums[y1 * w + x1] - sums[y0 * w + x1] - sums[y1 * w + x0] + sums[y0 * w + x0];
    }

    /** Taxa por categoria = (focos + 1) / (células + 2), com suavização de Laplace para categorias sem foco. */
    static IgnitionModel train(int[] categories, List<Integer> trainingCells) {
        int categoryCount = Arrays.stream(categories).max().orElse(0) + 1;
        long[] cells = new long[categoryCount];
        long[] fires = new long[categoryCount];
        for (int c : categories) {
            cells[c]++;
        }
        for (int cell : trainingCells) {
            fires[categories[cell]]++;
        }
        double[] rate = new double[categoryCount];
        for (int c = 0; c < categoryCount; c++) {
            rate[c] = (fires[c] + 1.0) / (cells[c] + 2.0);
        }
        return new IgnitionModel(categories, rate);
    }

    double score(int cell) {
        return rate[categories[cell]];
    }

    double rateOf(int category) {
        return category < rate.length ? rate[category] : 0;
    }

    /** Nota de cada célula da grade: a taxa da sua categoria. */
    double[] scores() {
        double[] scores = new double[categories.length];
        for (int i = 0; i < scores.length; i++) {
            scores[i] = rate[categories[i]];
        }
        return scores;
    }

    Evaluation evaluate(List<Integer> testCells) {
        return evaluate(scores(), testCells);
    }

    /**
     * AUC e lift dos 20% de uma nota qualquer por célula, contra todas as células da grade. Células de nota igual
     * empatam: cada foco de teste conta as células de nota menor e metade das empatadas, e o topo de 20% que corta
     * um grupo empatado leva a fração proporcional dos focos desse grupo.
     */
    static Evaluation evaluate(double[] scores, List<Integer> testCells) {
        if (testCells.isEmpty()) {
            throw new IllegalArgumentException("a avaliação exige pelo menos um foco de teste");
        }
        double[] sorted = scores.clone();
        Arrays.sort(sorted);
        double topFraction = 0.2;
        double cutoff = (1 - topFraction) * sorted.length;
        double auc = 0;
        double captured = 0;
        for (int cell : testCells) {
            int below = countBelow(sorted, scores[cell], false);
            int upTo = countBelow(sorted, scores[cell], true);
            auc += below + 0.5 * (upTo - below);
            captured += Math.max(0, upTo - Math.max(below, cutoff)) / (upTo - below);
        }
        double tests = testCells.size();
        return new Evaluation(auc / tests / sorted.length, captured / tests / topFraction);
    }

    /** Quantas notas da lista ordenada são menores que {@code score} (com {@code inclusive}, menores ou iguais). */
    private static int countBelow(double[] sorted, double score, boolean inclusive) {
        int low = 0;
        int high = sorted.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (sorted[middle] < score || (inclusive && sorted[middle] == score)) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
