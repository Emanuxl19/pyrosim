package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * A propagação calibrada em Careiro vale no quadro de 61 km com Manaus? Uso: {@code ./gradlew :pyrosim-app:region}.
 * <p>
 * Para cada mês e modo de umidade ({@link SpreadMode}), o replay com os focos VIIRS do mês roda no quadro de Careiro
 * (onde o p0 foi escolhido, em ago-nov/2023) e no de Manaus ({@link MapArea#MANAUS}), com o mesmo tempo do ERA5 do
 * ponto de Careiro. No quadro de Manaus, a comparação com o AQ1km é feita em duas partes: as células dentro da caixa
 * de Careiro e as de fora. A referência é a de sempre: pixel com foco no mês = queimado.
 */
public final class RegionRun {

    private static final List<YearMonth> MONTHS = List.of(
            YearMonth.of(2023, 8), YearMonth.of(2023, 9), YearMonth.of(2023, 10), YearMonth.of(2023, 11),
            YearMonth.of(2024, 9), YearMonth.of(2024, 10), YearMonth.of(2025, 9), YearMonth.of(2025, 10),
            YearMonth.of(2026, 9), YearMonth.of(2026, 10));
    private static final String[] PARTS = {"Careiro", "Manaus, dentro", "Manaus, fora"};

    private RegionRun() {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/regiao");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        MemoryProbe.Sample start = MemoryProbe.sample("inicio", false);
        List<String> report = new ArrayList<>();
        report.add("propagacao calibrada (EMC 12%, " + SpreadMode.STEPS_PER_DAY + " passos/dia) no quadro de Careiro ("
                + describe(MapArea.CAREIRO.grid) + ") e no de Manaus (" + describe(MapArea.MANAUS.grid) + ")");
        report.add("Manaus, dentro = celulas do quadro de Manaus com o centro na caixa de Careiro; fora = o resto");
        report.add("cada linha: IoU | precisao | cobertura | area simulada / observada; tempo do ERA5 sempre do ponto"
                + " de Careiro");
        IntPredicate inside = MapArea.MANAUS.cellsInside(MapArea.CAREIRO.grid);
        IntPredicate[] filters = {cell -> true, inside, inside.negate()};

        // pixels somados nos meses, por modo e parte, e os da referência dos focos: {ambos, simulados, observados}
        Map<SpreadMode, long[][]> sums = new EnumMap<>(SpreadMode.class);
        for (SpreadMode mode : SpreadMode.values()) {
            sums.put(mode, new long[PARTS.length][3]);
        }
        long[][] referenceSums = new long[PARTS.length][3];

        for (YearMonth month : MONTHS) {
            MonthScenario careiro = MonthScenario.careiro(month);
            MonthScenario manaus = MonthScenario.load(MapArea.MANAUS, month);
            MonthScenario[] scenarios = {careiro, manaus, manaus};
            report.add("");
            int focosInside = (int) manaus.detections.stream().filter(f -> isInside(f, MapArea.CAREIRO.grid)).count();
            report.add(String.format(Locale.ROOT, "%s: focos VIIRS %d em Careiro; %d no quadro de Manaus (%d dentro, %d"
                            + " fora); area observada %.0f / %.0f / %.0f ha", month, careiro.detections.size(),
                    manaus.detections.size(), focosInside, manaus.detections.size() - focosInside,
                    observedHectares(careiro, filters[0]), observedHectares(manaus, filters[1]),
                    observedHectares(manaus, filters[2])));

            byte[] careiroFocos = careiro.pixelsWithDetections();
            byte[] manausFocos = manaus.pixelsWithDetections();
            byte[][] references = {careiroFocos, manausFocos, manausFocos};
            for (int part = 0; part < PARTS.length; part++) {
                BurnedAreaComparison c = compare(scenarios[part], references[part], filters[part]);
                add(referenceSums[part], c);
                report.add(String.format(Locale.ROOT, "  %-16s focos (referencia)  %s", PARTS[part], metrics(c)));
            }
            for (SpreadMode mode : SpreadMode.values()) {
                byte[] careiroState = careiro.replay(mode.params(), mode.factors(careiro), SpreadMode.STEPS_PER_DAY,
                        FireDemo.SEED);
                byte[] manausState = manaus.replay(mode.params(), mode.factors(manaus), SpreadMode.STEPS_PER_DAY,
                        FireDemo.SEED);
                byte[][] states = {careiroState, manausState, manausState};
                for (int part = 0; part < PARTS.length; part++) {
                    BurnedAreaComparison c = compare(scenarios[part], states[part], filters[part]);
                    add(sums.get(mode)[part], c);
                    report.add(String.format(Locale.ROOT, "  %-16s %-19s %s", PARTS[part], label(mode), metrics(c)));
                }
            }
            System.out.printf(Locale.ROOT, "%s pronto (%.0f s)%n", month, (System.nanoTime() - t0) / 1e9);
            System.out.println(MemoryProbe.describe(MemoryProbe.sample(month.toString(), false), start));
            // salva a cada mês: se a rodada for interrompida, os meses prontos ficam no arquivo
            Files.write(output.resolve("regiao.txt"), report, StandardCharsets.UTF_8);
        }

        report.add("");
        report.add("IoU dos " + MONTHS.size() + " meses juntos (pixels somados; o IoU medio daria 1 a um mes sem nada"
                + " observado nem simulado):");
        StringBuilder header = new StringBuilder(String.format(Locale.ROOT, "  %-19s", ""));
        for (String part : PARTS) {
            header.append(String.format(Locale.ROOT, " | %-14s", part));
        }
        report.add(header.toString());
        report.add(meanLine("focos (referencia)", referenceSums));
        for (SpreadMode mode : SpreadMode.values()) {
            report.add(meanLine(label(mode), sums.get(mode)));
        }
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));

        report.forEach(System.out::println);
        Files.write(output.resolve("regiao.txt"), report, StandardCharsets.UTF_8);
    }

    private static BurnedAreaComparison compare(MonthScenario s, byte[] state, IntPredicate cells) {
        return BurnedAreaComparison.compare(s.grid, state, s.burned, CalibrationRun.PIXEL_THRESHOLD, cells);
    }

    private static double observedHectares(MonthScenario s, IntPredicate cells) {
        return compare(s, new byte[s.grid.width() * s.grid.height()], cells).observedHectares();
    }

    private static boolean isInside(FireDetection f, GeoGrid grid) {
        return f.latitude() >= grid.south() && f.latitude() < grid.north()
                && f.longitude() >= grid.west() && f.longitude() < grid.east();
    }

    private static String label(SpreadMode mode) {
        return switch (mode) {
            case DAILY -> "tempo diario";
            case CONSTANT -> "umidade constante";
            case EFFECTIVE -> "chuva efetiva";
        };
    }

    private static String metrics(BurnedAreaComparison c) {
        return String.format(Locale.ROOT, "IoU %.3f | prec %.2f | cob %.2f | %6.0f / %6.0f ha", c.iou(), c.precision(),
                c.recall(), c.simulatedHectares(), c.observedHectares());
    }

    private static void add(long[] sums, BurnedAreaComparison c) {
        sums[0] += c.bothPixels();
        sums[1] += c.simulatedPixels();
        sums[2] += c.observedPixels();
    }

    private static String meanLine(String label, long[][] sums) {
        StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-19s", label));
        for (long[] s : sums) {
            double union = s[1] + s[2] - s[0];
            line.append(String.format(Locale.ROOT, " | %-14.3f", union == 0 ? 1 : s[0] / union));
        }
        return line.toString();
    }

    private static String describe(GeoGrid grid) {
        return String.format(Locale.ROOT, "%d x %d celulas de %.0f m, %.1f km de lado", grid.width(), grid.height(),
                grid.cellSizeMeters(), grid.width() * grid.cellSizeMeters() / 1000);
    }
}
