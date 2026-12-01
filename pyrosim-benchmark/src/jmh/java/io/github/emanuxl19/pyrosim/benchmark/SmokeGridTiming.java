package io.github.emanuxl19.pyrosim.benchmark;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import java.util.Arrays;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * O tempo de uma grade da fumaça (125 × 125 pontos de 16 km) com uns 300 mil puffs de 0 a 10 dias, a ordem dos puffs
 * vivos de novembro de 2026 com a queima pelo ciclo do dia (fase 33): a grade em blocos contra a de puff em puff,
 * alternadas na mesma JVM, depois do aquecimento. Uso: {@code ./gradlew :pyrosim-benchmark:smokeGrid}.
 */
public final class SmokeGridTiming {

    private static final int GRID = 125;
    private static final int ROUNDS = 8;

    private SmokeGridTiming() {
    }

    public static void main(String[] args) {
        int puffsPerStep = args.length > 0 ? Integer.parseInt(args[0]) : 625;
        PuffModel model = new PuffModel((lat, lon, t, out) -> {
            out[0] = 4;
            out[1] = -1;
        }, PuffModel.Parameters.DEFAULT);
        SplittableRandom random = new SplittableRandom(33);
        // 10 dias de passos de meia hora, com puffs soltos em todo o quadrado de 2.000 km
        for (int step = 0; step < 480; step++) {
            for (int k = 0; k < puffsPerStep; k++) {
                model.release(-12 + 18 * random.nextDouble(), -69 + 18 * random.nextDouble(), 1e5 * random.nextDouble(),
                        0);
            }
            model.step(1800);
        }
        double[] latitudes = new double[GRID];
        double[] longitudes = new double[GRID];
        for (int i = 0; i < GRID; i++) {
            latitudes[i] = -12.2 + i * 0.1447;
            longitudes[i] = -68.9 + i * 0.1442;
        }
        System.out.printf(Locale.ROOT, "%d puffs vivos, grade de %d x %d%n", model.size(), GRID, GRID);
        double[] blocks = new double[GRID * GRID];
        double[] perPuff = new double[GRID * GRID];
        for (int warm = 0; warm < 3; warm++) {
            model.addConcentrationGrid(latitudes, longitudes, blocks);
            model.addConcentrationGridPerPuff(latitudes, longitudes, perPuff);
        }
        double[] blockSeconds = new double[ROUNDS];
        double[] perPuffSeconds = new double[ROUNDS];
        double worst = 0;
        for (int r = 0; r < ROUNDS; r++) {
            Arrays.fill(blocks, 0);
            Arrays.fill(perPuff, 0);
            long t0 = System.nanoTime();
            model.addConcentrationGridPerPuff(latitudes, longitudes, perPuff);
            long t1 = System.nanoTime();
            model.addConcentrationGrid(latitudes, longitudes, blocks);
            long t2 = System.nanoTime();
            perPuffSeconds[r] = (t1 - t0) / 1e9;
            blockSeconds[r] = (t2 - t1) / 1e9;
            double max = Arrays.stream(perPuff).max().orElse(0);
            for (int k = 0; k < perPuff.length; k++) {
                worst = Math.max(worst, Math.abs(blocks[k] - perPuff[k]) / max);
            }
        }
        System.out.printf(Locale.ROOT, "puff em puff: %s s (mediana %.3f s)%n", list(perPuffSeconds),
                median(perPuffSeconds));
        System.out.printf(Locale.ROOT, "em blocos:    %s s (mediana %.3f s)%n", list(blockSeconds),
                median(blockSeconds));
        System.out.printf(Locale.ROOT, "razao das medianas: %.2f; maior diferenca de uma celula: %.3g do maximo da "
                + "grade (tolerancia 1e-6)%n", median(perPuffSeconds) / median(blockSeconds), worst);
    }

    private static String list(double[] seconds) {
        StringBuilder s = new StringBuilder();
        for (double v : seconds) {
            s.append(String.format(Locale.ROOT, "%.3f ", v));
        }
        return s.toString().trim();
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
    }
}
