package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.export.StatePng;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * As estradas como aceiro mudam a área queimada? Uso: {@code ./gradlew :pyrosim-app:firebreak}.
 * <p>
 * No quadro de Careiro, onde o p0 foi escolhido, o replay com os focos VIIRS de cada mês roda em três terrenos: sem
 * aceiro (o de sempre), com as vias principais do OpenStreetMap de barreira e com todas as ruas
 * ({@link Firebreaks}). Parte A: o mesmo p0 de cada modo de umidade ({@link SpreadMode}), para ver só o efeito do
 * aceiro. Parte B: o p0 escolhido de novo em ago-nov/2023 para cada terreno, pelo IoU médio, como na fase 11, e o
 * teste nos outros meses. A referência é a de sempre: o AQ1km, com pixel queimado a partir de 20% de célula queimada.
 */
public final class FirebreakRun {

    private static final List<YearMonth> MONTHS = List.of(
            YearMonth.of(2023, 8), YearMonth.of(2023, 9), YearMonth.of(2023, 10), YearMonth.of(2023, 11),
            YearMonth.of(2024, 9), YearMonth.of(2024, 10), YearMonth.of(2025, 9), YearMonth.of(2025, 10),
            YearMonth.of(2026, 9), YearMonth.of(2026, 10));
    private static final int TRAIN = 4;
    private static final float[] P0 = {0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f};
    private static final int SEEDS = 5;
    /** Classes do mapa da diferença ({@link #difference}). */
    static final byte SAME = 0;
    static final byte FIREBREAK = 1;
    static final byte SAVED = 2;
    static final byte ONLY_WITH = 3;

    private FirebreakRun() {
    }

    /** Uma rodada já feita: o terreno, o modo, o p0, o mês e a semente da propagação. */
    private record Key(Firebreaks.Roads roads, SpreadMode mode, float p0, YearMonth month, long seed) {
    }

    /** O resultado de uma rodada: a comparação com o AQ1km e quantas células de aceiro o fogo encostou. */
    private record Result(BurnedAreaComparison comparison, int touchedFirebreaks) {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/aceiro");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        GeoGrid grid = MapArea.CAREIRO.grid;
        List<MonthScenario> base = new ArrayList<>();
        for (YearMonth month : MONTHS) {
            MonthScenario first = base.isEmpty() ? null : base.getFirst();
            base.add(first == null ? MonthScenario.careiro(month)
                    : MonthScenario.load(MapArea.CAREIRO, month, first.landscape, first.landCover));
        }
        // as ruas do quadro de Manaus, já no cache, desenhadas na grade de Careiro
        byte[] osm = OsmMap.city(grid, MapArea.MANAUS.grid);
        Map<Firebreaks.Roads, Firebreaks> firebreaks = new EnumMap<>(Firebreaks.Roads.class);
        Map<Firebreaks.Roads, List<MonthScenario>> scenarios = new EnumMap<>(Firebreaks.Roads.class);
        for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
            Firebreaks f = Firebreaks.of(grid, base.getFirst().landscape, osm, roads);
            firebreaks.put(roads, f);
            scenarios.put(roads, base.stream().map(s -> s.withFirebreaks(f)).toList());
        }

        List<String> report = new ArrayList<>();
        int cells = grid.width() * grid.height();
        int burnable = 0;
        for (int i = 0; i < cells; i++) {
            burnable += base.getFirst().landscape.isBarrier(i) ? 0 : 1;
        }
        report.add(String.format(Locale.ROOT, "aceiros no quadro de Careiro (%d x %d celulas de %.0f m; %d podem queimar"
                + " sem aceiro); vias do OpenStreetMap (c) colaboradores do OpenStreetMap", grid.width(),
                grid.height(), grid.cellSizeMeters(), burnable));
        int totalDetections = base.stream().mapToInt(s -> s.detections.size()).sum();
        for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
            Firebreaks f = firebreaks.get(roads);
            int onRoad = 0;
            for (MonthScenario s : base) {
                for (FireDetection d : s.detections) {
                    onRoad += f.onFirebreak(d.latitude(), d.longitude()) ? 1 : 0;
                }
            }
            report.add(String.format(Locale.ROOT, "  %-16s %6d celulas de aceiro (%.2f%% das que queimavam, %.0f km de"
                            + " via de 30 m); %d de %d focos dos %d meses caem no aceiro e acendem a celula do lado",
                    roads.label, f.cells(), 100.0 * f.cells() / burnable, f.cells() * grid.cellSizeMeters() / 1000,
                    onRoad, totalDetections, MONTHS.size()));
        }

        Map<Key, Result> done = new HashMap<>();
        report.add("");
        report.add("PARTE A: o mesmo p0 de cada modo, com e sem aceiro (IoU | area simulada / observada | celulas de"
                + " aceiro que o fogo encostou)");
        for (int m = 0; m < MONTHS.size(); m++) {
            report.add(String.format(Locale.ROOT, "%s (%d focos VIIRS; %.0f ha observados)", MONTHS.get(m),
                    base.get(m).detections.size(), observedHectares(base.get(m))));
            for (SpreadMode mode : SpreadMode.values()) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-18s", label(mode)));
                for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
                    Result r = run(done, scenarios.get(roads).get(m), firebreaks.get(roads), mode, mode.p0);
                    line.append(String.format(Locale.ROOT, " | %s IoU %.3f %5.0f / %5.0f ha %4d", roads.label,
                            r.comparison.iou(), r.comparison.simulatedHectares(), r.comparison.observedHectares(),
                            r.touchedFirebreaks));
                }
                report.add(line.toString());
            }
            System.out.printf(Locale.ROOT, "%s pronto (%.0f s)%n", MONTHS.get(m), (System.nanoTime() - t0) / 1e9);
            Files.write(output.resolve("aceiro.txt"), report, StandardCharsets.UTF_8);
        }

        // o mapa do mês de teste com mais fogo, no modo de melhor IoU em 2026
        int september = MONTHS.indexOf(YearMonth.of(2026, 9));
        Path image = output.resolve("aceiro-2026-09.png");
        writeDifference(image, scenarios.get(Firebreaks.Roads.ALL).get(september),
                scenarios.get(Firebreaks.Roads.NONE).get(september), firebreaks.get(Firebreaks.Roads.ALL),
                SpreadMode.CONSTANT);
        report.add("");
        report.add("mapa da diferenca em set/2026, umidade constante, todas as ruas: " + image);
        report.add("");
        report.add("PARTE B: p0 escolhido de novo em ago-nov/2023 para cada terreno (IoU medio dos 4 meses)");
        Map<SpreadMode, Map<Firebreaks.Roads, Float>> chosen = new EnumMap<>(SpreadMode.class);
        for (SpreadMode mode : SpreadMode.values()) {
            chosen.put(mode, new EnumMap<>(Firebreaks.Roads.class));
            for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-18s %-16s IoU 2023:",
                        label(mode), roads.label));
                float best = P0[0];
                double bestIou = -1;
                for (float p0 : P0) {
                    double iou = 0;
                    for (int m = 0; m < TRAIN; m++) {
                        iou += run(done, scenarios.get(roads).get(m), firebreaks.get(roads), mode, p0)
                                .comparison.iou() / TRAIN;
                    }
                    line.append(String.format(Locale.ROOT, " %.1f %.3f |", p0, iou));
                    if (iou > bestIou) {
                        bestIou = iou;
                        best = p0;
                    }
                }
                chosen.get(mode).put(roads, best);
                line.append(String.format(Locale.ROOT, " escolhido %.1f", best));
                report.add(line.toString());
            }
            System.out.printf(Locale.ROOT, "calibracao de %s pronta (%.0f s)%n", label(mode),
                    (System.nanoTime() - t0) / 1e9);
            Files.write(output.resolve("aceiro.txt"), report, StandardCharsets.UTF_8);
        }
        report.add("  teste com o p0 escolhido (IoU | area simulada / observada):");
        for (int m = TRAIN; m < MONTHS.size(); m++) {
            report.add("  " + MONTHS.get(m));
            for (SpreadMode mode : SpreadMode.values()) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "    %-18s", label(mode)));
                for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
                    float p0 = chosen.get(mode).get(roads);
                    BurnedAreaComparison c = run(done, scenarios.get(roads).get(m), firebreaks.get(roads), mode, p0)
                            .comparison;
                    line.append(String.format(Locale.ROOT, " | %s p0 %.1f IoU %.3f %5.0f / %5.0f ha", roads.label, p0,
                            c.iou(), c.simulatedHectares(), c.observedHectares()));
                }
                report.add(line.toString());
            }
        }

        report.add("");
        report.add("IoU dos meses juntos (pixels somados): 2023 (treino) | 2024-2025 (calmos) | 2026 (teste)");
        for (SpreadMode mode : SpreadMode.values()) {
            for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
                for (boolean recalibrated : new boolean[] {false, true}) {
                    float p0 = recalibrated ? chosen.get(mode).get(roads) : mode.p0;
                    StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-18s %-16s p0 %.1f %-12s",
                            label(mode), roads.label, p0, recalibrated ? "(escolhido)" : "(da fase)"));
                    int[][] spans = {{0, TRAIN}, {TRAIN, MONTHS.size() - 2}, {MONTHS.size() - 2, MONTHS.size()}};
                    for (int[] span : spans) {
                        List<BurnedAreaComparison> comparisons = new ArrayList<>();
                        for (int m = span[0]; m < span[1]; m++) {
                            comparisons.add(run(done, scenarios.get(roads).get(m), firebreaks.get(roads), mode, p0)
                                    .comparison);
                        }
                        line.append(String.format(Locale.ROOT, " | %.3f", pooledIou(comparisons)));
                    }
                    report.add(line.toString());
                }
            }
        }
        report.add("");
        report.add("PARTE C: o efeito passa do sorteio da propagacao? " + SEEDS + " sementes, p0 da fase. IoU somado"
                + " (media, menor e maior), diferenca para o terreno sem aceiro com a mesma semente, e a area"
                + " simulada como fracao da sem aceiro");
        int[][] parts = {{0, TRAIN}, {MONTHS.size() - 2, MONTHS.size()}};
        String[] partNames = {"2023", "2026"};
        for (SpreadMode mode : SpreadMode.values()) {
            for (Firebreaks.Roads roads : Firebreaks.Roads.values()) {
                if (roads == Firebreaks.Roads.NONE) {
                    continue;
                }
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-18s %-16s", label(mode),
                        roads.label));
                for (int p = 0; p < parts.length; p++) {
                    double[] iou = new double[SEEDS];
                    double[] difference = new double[SEEDS];
                    double area = 0;
                    double areaWithout = 0;
                    for (int k = 0; k < SEEDS; k++) {
                        List<BurnedAreaComparison> with = new ArrayList<>();
                        List<BurnedAreaComparison> without = new ArrayList<>();
                        for (int m = parts[p][0]; m < parts[p][1]; m++) {
                            with.add(run(done, scenarios.get(roads).get(m), firebreaks.get(roads), mode, mode.p0,
                                    FireDemo.SEED + k).comparison);
                            without.add(run(done, scenarios.get(Firebreaks.Roads.NONE).get(m),
                                    firebreaks.get(Firebreaks.Roads.NONE), mode, mode.p0, FireDemo.SEED + k).comparison);
                        }
                        iou[k] = pooledIou(with);
                        difference[k] = iou[k] - pooledIou(without);
                        area += with.stream().mapToDouble(BurnedAreaComparison::simulatedHectares).sum();
                        areaWithout += without.stream().mapToDouble(BurnedAreaComparison::simulatedHectares).sum();
                    }
                    line.append(String.format(Locale.ROOT, " | %s IoU %.3f (%.3f a %.3f) dif %+.3f (%+.3f a %+.3f)"
                                    + " area x%.2f", partNames[p], mean(iou), min(iou), max(iou), mean(difference),
                            min(difference), max(difference), area / areaWithout));
                }
                report.add(line.toString());
            }
            System.out.printf(Locale.ROOT, "sementes de %s prontas (%.0f s)%n", label(mode),
                    (System.nanoTime() - t0) / 1e9);
        }
        report.add(String.format(Locale.ROOT, "%d replays; tempo total: %.0f s", done.size(),
                (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("aceiro.txt"), report, StandardCharsets.UTF_8);
    }

    /**
     * Cada célula no mapa da diferença: {@link #FIREBREAK} se é aceiro, {@link #SAVED} se queimou só sem aceiro (o que
     * o aceiro salvou), {@link #ONLY_WITH} se queimou só com aceiro e {@link #SAME} no resto. Queimado conta
     * {@code BURNED} e {@code BURNING}.
     */
    static byte[] difference(byte[] with, byte[] without, Firebreaks f) {
        byte[] classes = new byte[with.length];
        for (int i = 0; i < with.length; i++) {
            boolean burntWith = with[i] == CellState.BURNED || with[i] == CellState.BURNING;
            boolean burntWithout = without[i] == CellState.BURNED || without[i] == CellState.BURNING;
            classes[i] = f.isFirebreak(i) ? FIREBREAK : burntWithout && !burntWith ? SAVED
                    : burntWith && !burntWithout ? ONLY_WITH : SAME;
        }
        return classes;
    }

    /**
     * PNG do fim do mês com aceiro, em dobro (2 pixels por célula), com as vias em branco, o que queimou só sem
     * aceiro em âmbar e o que queimou só com aceiro em magenta.
     */
    private static void writeDifference(Path file, MonthScenario with, MonthScenario without, Firebreaks f,
                                        SpreadMode mode) throws IOException {
        byte[] stateWith = with.replay(mode.params(), mode.factors(with), SpreadMode.STEPS_PER_DAY, FireDemo.SEED);
        byte[] stateWithout = without.replay(mode.params(), mode.factors(without), SpreadMode.STEPS_PER_DAY,
                FireDemo.SEED);
        BufferedImage base = StatePng.render(with.landscape, stateWith);
        byte[] classes = difference(stateWith, stateWithout, f);
        int width = with.grid.width();
        int height = with.grid.height();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = switch (classes[y * width + x]) {
                    case FIREBREAK -> 0xF5F5F5;
                    case SAVED -> 0xFFC107;
                    case ONLY_WITH -> 0xE040FB;
                    default -> -1;
                };
                if (color >= 0) {
                    base.setRGB(x, height - 1 - y, color);
                }
            }
        }
        BufferedImage doubled = new BufferedImage(width * 2, height * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = doubled.createGraphics();
        g.drawImage(base, 0, 0, width * 2, height * 2, null);
        g.dispose();
        if (!ImageIO.write(doubled, "png", file.toFile())) {
            throw new IOException("nenhum escritor de PNG disponível");
        }
    }

    /** IoU dos pixels somados: um mês sem nada observado nem simulado não vale 1 na média. */
    static double pooledIou(List<BurnedAreaComparison> comparisons) {
        long both = 0;
        long union = 0;
        for (BurnedAreaComparison c : comparisons) {
            both += c.bothPixels();
            union += c.simulatedPixels() + c.observedPixels() - c.bothPixels();
        }
        return union == 0 ? 1 : (double) both / union;
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.length;
    }

    private static double min(double[] values) {
        double m = Double.MAX_VALUE;
        for (double v : values) {
            m = Math.min(m, v);
        }
        return m;
    }

    private static double max(double[] values) {
        double m = -Double.MAX_VALUE;
        for (double v : values) {
            m = Math.max(m, v);
        }
        return m;
    }

    private static Result run(Map<Key, Result> done, MonthScenario s, Firebreaks f, SpreadMode mode, float p0) {
        return run(done, s, f, mode, p0, FireDemo.SEED);
    }

    private static Result run(Map<Key, Result> done, MonthScenario s, Firebreaks f, SpreadMode mode, float p0,
                              long seed) {
        Key key = new Key(f.roads(), mode, p0, s.month, seed);
        Result cached = done.get(key);
        if (cached != null) {
            return cached;
        }
        byte[] state = s.replay(CalibrationRun.params(p0), mode.factors(s), SpreadMode.STEPS_PER_DAY, seed);
        Result r = new Result(BurnedAreaComparison.compare(s.grid, state, s.burned, CalibrationRun.PIXEL_THRESHOLD),
                touched(state, f, s.grid.width(), s.grid.height()));
        done.put(key, r);
        return r;
    }

    /** Células de aceiro com pelo menos um dos 8 vizinhos queimado ou queimando no fim do mês. */
    static int touched(byte[] state, Firebreaks f, int width, int height) {
        int count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (f.isFirebreak(y * width + x) && burntAround(state, x, y, width, height)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean burntAround(byte[] state, int x, int y, int width, int height) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < width && ny < height) {
                    byte b = state[ny * width + nx];
                    if (b == CellState.BURNED || b == CellState.BURNING) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static double observedHectares(MonthScenario s) {
        return BurnedAreaComparison.compare(s.grid, new byte[s.grid.width() * s.grid.height()], s.burned,
                CalibrationRun.PIXEL_THRESHOLD).observedHectares();
    }

    private static String label(SpreadMode mode) {
        return switch (mode) {
            case DAILY -> "tempo diario";
            case CONSTANT -> "umidade constante";
            case EFFECTIVE -> "chuva efetiva";
        };
    }
}
