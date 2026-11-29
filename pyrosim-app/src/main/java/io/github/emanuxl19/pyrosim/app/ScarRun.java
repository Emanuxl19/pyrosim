package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.rothermel.ArrivalTime;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.EarthEngine;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.LandCoverRaster;
import io.github.emanuxl19.pyrosim.geo.MapBiomasFire;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * As brasas da fase 25 contra a área queimada do MapBiomas Fogo em 30 m (fase 31). Uso:
 * {@code ./gradlew :pyrosim-app:scars}, com a chave da conta de serviço do Earth Engine em
 * {@code ~/.pyrosim/earthengine.json} (ou em {@link EarthEngine#KEY_VARIABLE}).
 * <p>
 * As temporadas são as da fase 25 ({@link EmberRun}): os dois terrenos, {@code n} em {@link EmberRun#EMBERS}, 5
 * sementes e os 10 meses de 2023 a 2026. A referência principal é o monitor do MapBiomas (a única fonte de 2026); a
 * Coleção 5.1 entra em 2023–2025 como conferência, e o AQ1km como na fase 25.
 */
public final class ScarRun {

    /** A faixa de barreira mais larga que conta numa travessia, em células (90 m). */
    static final int MAX_RUN = 3;
    private static final int SEEDS = 5;
    private static final int[][] SPANS = {{0, 4}, {4, 8}, {8, 10}};
    private static final String[] SPAN_NAMES = {"2023 (treino)", "2024-2025", "2026 (teste)"};
    private static final byte WATER = 80;

    private ScarRun() {
    }

    /**
     * Quantas faixas de barreira de até {@code maxRun} células, numa linha ou numa coluna da grade, têm queimado na
     * célula logo antes e na logo depois. Faixa que encosta na borda não conta.
     */
    static int crossings(boolean[] burned, boolean[] barrier, int width, int height, int maxRun) {
        int count = 0;
        for (int y = 0; y < height; y++) {
            count += crossingsAlong(burned, barrier, y * width, 1, width, maxRun);
        }
        for (int x = 0; x < width; x++) {
            count += crossingsAlong(burned, barrier, x, width, height, maxRun);
        }
        return count;
    }

    /** As travessias numa linha (passo 1) ou numa coluna (passo = largura) de {@code length} células. */
    private static int crossingsAlong(boolean[] burned, boolean[] barrier, int start, int step, int length,
                                      int maxRun) {
        int count = 0;
        int i = 0;
        while (i < length) {
            if (!barrier[start + i * step]) {
                i++;
                continue;
            }
            int end = i;
            while (end < length && barrier[start + end * step]) {
                end++;
            }
            // a faixa vai de i até end − 1; precisa de uma célula de cada lado, dentro da grade
            if (end - i <= maxRun && i > 0 && end < length && burned[start + (i - 1) * step]
                    && burned[start + end * step]) {
                count++;
            }
            i = end;
        }
        return count;
    }

    /** As células que a simulação queimou (queimada ou queimando), na ordem da grade. */
    static boolean[] simulated(byte[] state) {
        boolean[] burned = new boolean[state.length];
        for (int i = 0; i < state.length; i++) {
            burned[i] = state[i] == CellState.BURNED || state[i] == CellState.BURNING;
        }
        return burned;
    }

    /** As células do raster com classe 1, na ordem da grade ({@code y * largura + x}, com y = 0 no sul). */
    static boolean[] observed(LandCoverRaster raster, GeoGrid grid) {
        boolean[] burned = new boolean[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                burned[y * grid.width() + x] = raster.classAt(latitude, grid.longitudeOf(x)) == 1;
            }
        }
        return burned;
    }

    private static int count(boolean[] mask) {
        int n = 0;
        for (boolean b : mask) {
            n += b ? 1 : 0;
        }
        return n;
    }

    /** O IoU célula a célula de duas máscaras somadas nos meses do intervalo. */
    static double pooledIou(List<boolean[]> a, List<boolean[]> b, int[] span) {
        long both = 0;
        long either = 0;
        for (int m = span[0]; m < span[1]; m++) {
            for (int i = 0; i < a.get(m).length; i++) {
                both += a.get(m)[i] && b.get(m)[i] ? 1 : 0;
                either += a.get(m)[i] || b.get(m)[i] ? 1 : 0;
            }
        }
        return either == 0 ? Double.NaN : (double) both / either;
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/cicatrizes");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        EarthEngine.ServiceAccount account = EarthEngine.account(System.getenv(), EarthEngine.defaultKeyFile());
        GeoGrid grid = MapArea.CAREIRO.grid;
        List<YearMonth> months = RothermelRun.MONTHS;
        List<MonthScenario> base = new ArrayList<>();
        for (YearMonth month : months) {
            MonthScenario first = base.isEmpty() ? null : base.getFirst();
            base.add(first == null ? MonthScenario.careiro(month)
                    : MonthScenario.load(MapArea.CAREIRO, month, first.landscape, first.landCover));
        }
        Firebreaks roads = Firebreaks.of(grid, base.getFirst().landscape, OsmMap.city(grid, MapArea.MANAUS.grid),
                Firebreaks.Roads.ALL);
        byte[] classes = base.getFirst().landCover;
        EmberRun.Cover cover = EmberRun.cover(classes);
        int cells = classes.length;
        boolean[] roadMask = new boolean[cells];
        boolean[] waterMask = new boolean[cells];
        for (int i = 0; i < cells; i++) {
            roadMask[i] = roads.isFirebreak(i);
            waterMask[i] = classes[i] == WATER;
        }
        String[] terrainNames = {"sem aceiro", "todas as ruas"};
        RothermelRun.Terrain[] terrains = {
                RothermelRun.terrain(base.getFirst().landscape, classes, RothermelRun.Fuels.BASE, null),
                RothermelRun.terrain(roads.landscape(), classes, RothermelRun.Fuels.BASE, null)};
        List<List<MonthScenario>> scenarios = List.of(base, base.stream().map(s -> s.withFirebreaks(roads)).toList());

        List<boolean[]> monitor = new ArrayList<>();
        List<boolean[]> collection = new ArrayList<>();
        List<boolean[]> aq1km = new ArrayList<>();
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "MapBiomas Fogo em 30 m no quadro de Careiro (%d x %d celulas de %.0f m),"
                + " pelo Earth Engine; temporadas da fase 25", grid.width(), grid.height(),
                grid.cellSizeMeters()));
        report.add("");
        report.add("AREA QUEIMADA OBSERVADA (ha) e travessias de vias | de agua (faixas de ate " + MAX_RUN
                + " celulas): monitor | colecao 5.1 | AQ1km (celulas dentro dos pixels queimados)");
        double cellHectares = grid.cellSizeMeters() * (double) grid.cellSizeMeters() / 10_000;
        for (int m = 0; m < months.size(); m++) {
            YearMonth month = months.get(m);
            boolean[] mon = observed(MapBiomasFire.forGrid(grid, month, MapBiomasFire.Source.MONITOR, account),
                    grid);
            boolean[] col = month.getYear() <= 2025 ? observed(MapBiomasFire.forGrid(grid, month,
                    MapBiomasFire.Source.COLLECTION, account), grid) : null;
            boolean[] aq = observed(base.get(m).burned, grid);
            monitor.add(mon);
            collection.add(col);
            aq1km.add(aq);
            report.add(String.format(Locale.ROOT, "  %s: monitor %5.0f ha, %3d | %3d; colecao %s; AQ1km %5.0f ha",
                    month, count(mon) * cellHectares, crossings(mon, roadMask, grid.width(), grid.height(), MAX_RUN),
                    crossings(mon, waterMask, grid.width(), grid.height(), MAX_RUN),
                    col == null ? "-" : String.format(Locale.ROOT, "%5.0f ha, %3d | %3d", count(col) * cellHectares,
                            crossings(col, roadMask, grid.width(), grid.height(), MAX_RUN),
                            crossings(col, waterMask, grid.width(), grid.height(), MAX_RUN)),
                    count(aq) * cellHectares));
        }
        report.add(String.format(Locale.ROOT, "  monitor x colecao 5.1, IoU das celulas somadas: 2023 %.3f |"
                + " 2024-2025 %.3f", pooledIou(monitor, collection, SPANS[0]), pooledIou(monitor, collection,
                SPANS[1])));
        // a orientação com o dado real: o monitor sobre o AQ1km, como veio e de cabeça para baixo
        List<boolean[]> flipped = monitor.stream().map(mask -> flipNorthSouth(mask, grid.width(), grid.height()))
                .toList();
        report.add(String.format(Locale.ROOT, "  monitor x AQ1km em 2023, IoU das celulas somadas: %.3f (ao acaso"
                + " %.3f); com o monitor de cabeca para baixo: %.3f", pooledIou(monitor, aq1km, SPANS[0]),
                chanceIou(monitor, aq1km, SPANS[0]), pooledIou(flipped, aq1km, SPANS[0])));
        Files.write(output.resolve("cicatrizes.txt"), report, StandardCharsets.UTF_8);

        // [terreno][n][mes][semente]: as células queimadas e as travessias de via e de água
        int nCount = EmberRun.EMBERS.length;
        double[][][][] simCrossings = new double[2][nCount][months.size()][2];
        BurnedAreaComparison[][][][] vsAq = new BurnedAreaComparison[2][nCount][months.size()][];
        List<List<List<List<boolean[]>>>> seeds = new ArrayList<>();
        for (int t = 0; t < 2; t++) {
            List<List<List<boolean[]>>> byN = new ArrayList<>();
            for (int e = 0; e < nCount; e++) {
                List<List<boolean[]>> byMonth = new ArrayList<>();
                for (int m = 0; m < months.size(); m++) {
                    byMonth.add(new ArrayList<>());
                }
                byN.add(byMonth);
            }
            seeds.add(byN);
            for (int m = 0; m < months.size(); m++) {
                MonthScenario s = scenarios.get(t).get(m);
                DeadMoisture[] moisture = RothermelRun.moisture(s);
                RothermelRun.DayRates[] days = EmberRun.days(terrains[t], moisture, s.dailyWind);
                for (int e = 0; e < nCount; e++) {
                    int seedCount = EmberRun.EMBERS[e] == 0 ? 1 : SEEDS;
                    vsAq[t][e][m] = new BurnedAreaComparison[seedCount];
                    for (int k = 0; k < seedCount; k++) {
                        ArrivalTime.Season season = EmberRun.season(terrains[t], cover, days, moisture,
                                s.maxTemperature, s::detectionCells, EmberRun.BURN_HOURS, EmberRun.EMBERS[e],
                                FireDemo.SEED + k);
                        byte[] state = RothermelRun.state(season.burned());
                        boolean[] sim = simulated(state);
                        seeds.get(t).get(e).get(m).add(sim);
                        vsAq[t][e][m][k] = BurnedAreaComparison.compare(grid, state, s.burned,
                                CalibrationRun.PIXEL_THRESHOLD);
                        simCrossings[t][e][m][0] += crossings(sim, roadMask, grid.width(), grid.height(), MAX_RUN)
                                / (double) seedCount;
                        simCrossings[t][e][m][1] += crossings(sim, waterMask, grid.width(), grid.height(), MAX_RUN)
                                / (double) seedCount;
                    }
                }
                System.out.printf(Locale.ROOT, "%s %s pronto (%.0f s)%n", terrainNames[t], s.month,
                        (System.nanoTime() - t0) / 1e9);
            }
        }

        report.add("");
        report.add("ESCOLHA DE n contra o MONITOR em ago-nov/2023 (IoU das celulas somadas, media das sementes, menor a"
                + " maior), e a da fase 25 contra o AQ1km (IoU dos pixels de 1 km)");
        int[] chosen = new int[2];
        for (int t = 0; t < 2; t++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s", terrainNames[t]));
            double[] meanIou = new double[nCount];
            double[] meanIouAq = new double[nCount];
            for (int e = 0; e < nCount; e++) {
                double[] iou = seedIous(seeds.get(t).get(e), monitor, SPANS[0]);
                meanIou[e] = mean(iou);
                meanIouAq[e] = mean(EmberRun.seedIous(vsAq[t][e], SPANS[0]));
                line.append(String.format(Locale.ROOT, " | n %2d: %.3f (%.3f a %.3f)", EmberRun.EMBERS[e], mean(iou),
                        min(iou), max(iou)));
            }
            chosen[t] = best(meanIou);
            int chosenAq = best(meanIouAq);
            line.append(String.format(Locale.ROOT, " | escolhido n = %d (contra o AQ1km: n = %d)",
                    EmberRun.EMBERS[chosen[t]], EmberRun.EMBERS[chosenAq]));
            report.add(line.toString());
        }

        report.add("");
        report.add("IoU DAS CELULAS SOMADAS, media das sementes (menor a maior), contra o monitor | IoU ao acaso com as"
                + " mesmas areas | area simulada media (ha): " + String.join(" | ", SPAN_NAMES));
        for (int t = 0; t < 2; t++) {
            for (int e = 0; e < nCount; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d %-11s",
                        terrainNames[t], EmberRun.EMBERS[e], e == chosen[t] ? "(escolhido)" : ""));
                for (int[] span : SPANS) {
                    double[] iou = seedIous(seeds.get(t).get(e), monitor, span);
                    line.append(String.format(Locale.ROOT, " | %.3f (%.3f a %.3f) acaso %.3f %6.0f", mean(iou),
                            min(iou), max(iou), mean(seedChanceIous(seeds.get(t).get(e), monitor, span)),
                            meanHectares(seeds.get(t).get(e), span) * cellHectares));
                }
                report.add(line.toString());
            }
        }
        report.add(String.format(Locale.ROOT, "  observado no monitor: %.0f | %.0f | %.0f ha",
                hectares(monitor, SPANS[0], cellHectares), hectares(monitor, SPANS[1], cellHectares),
                hectares(monitor, SPANS[2], cellHectares)));
        report.add("  contra a colecao 5.1, o mesmo IoU: " + collectionLine(seeds, collection, terrainNames));

        report.add("");
        report.add("TRAVESSIAS (vias | agua) por intervalo, e por 1.000 celulas queimadas entre parenteses: observadas no"
                + " monitor, e simuladas (media das sementes)");
        StringBuilder obs = new StringBuilder("  monitor              ");
        for (int[] span : SPANS) {
            int r = sumCrossings(monitor, roadMask, grid, span);
            int w = sumCrossings(monitor, waterMask, grid, span);
            double burnedCells = hectares(monitor, span, 1);
            obs.append(String.format(Locale.ROOT, " | %5d (%4.1f) | %4d (%4.1f)", r, perThousand(r, burnedCells), w,
                    perThousand(w, burnedCells)));
        }
        report.add(obs.toString());
        for (int t = 0; t < 2; t++) {
            for (int e = 0; e < nCount; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d    ",
                        terrainNames[t], EmberRun.EMBERS[e]));
                for (int[] span : SPANS) {
                    double r = 0;
                    double w = 0;
                    for (int m = span[0]; m < span[1]; m++) {
                        r += simCrossings[t][e][m][0];
                        w += simCrossings[t][e][m][1];
                    }
                    double burnedCells = meanHectares(seeds.get(t).get(e), span);
                    line.append(String.format(Locale.ROOT, " | %5.0f (%4.1f) | %4.0f (%4.1f)", r,
                            perThousand(r, burnedCells), w, perThousand(w, burnedCells)));
                }
                report.add(line.toString());
            }
        }
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("cicatrizes.txt"), report, StandardCharsets.UTF_8);
    }

    /**
     * O IoU esperado se as duas máscaras de cada mês tivessem as mesmas áreas e posições independentes: em comum
     * A·B/N e na união A + B − A·B/N, somados nos meses do intervalo.
     */
    static double chanceIou(List<boolean[]> a, List<boolean[]> b, int[] span) {
        double both = 0;
        double either = 0;
        for (int m = span[0]; m < span[1]; m++) {
            double n = a.get(m).length;
            double ca = count(a.get(m));
            double cb = count(b.get(m));
            both += ca * cb / n;
            either += ca + cb - ca * cb / n;
        }
        return either == 0 ? Double.NaN : both / either;
    }

    /** O IoU ao acaso de cada semente contra a referência. */
    static double[] seedChanceIous(List<List<boolean[]>> byMonth, List<boolean[]> reference, int[] span) {
        double[] iou = new double[byMonth.get(span[0]).size()];
        for (int k = 0; k < iou.length; k++) {
            List<boolean[]> simulated = new ArrayList<>();
            for (List<boolean[]> month : byMonth) {
                simulated.add(month.get(k));
            }
            iou[k] = chanceIou(simulated, reference, span);
        }
        return iou;
    }

    /** A máscara com as linhas na ordem inversa (o norte no lugar do sul): a conferência da orientação. */
    static boolean[] flipNorthSouth(boolean[] mask, int width, int height) {
        boolean[] flipped = new boolean[mask.length];
        for (int y = 0; y < height; y++) {
            System.arraycopy(mask, y * width, flipped, (height - 1 - y) * width, width);
        }
        return flipped;
    }

    /** Travessias por 1.000 células queimadas: a contagem cresce com a área, e as áreas são diferentes. */
    static double perThousand(double crossings, double burnedCells) {
        return burnedCells > 0 ? crossings / burnedCells * 1000 : Double.NaN;
    }

    /** A regra da fase 25: o índice do maior IoU médio; no empate, o primeiro (o menor {@code n}). */
    static int best(double[] meanIou) {
        int best = 0;
        for (int e = 1; e < meanIou.length; e++) {
            if (meanIou[e] > meanIou[best]) {
                best = e;
            }
        }
        return best;
    }

    /** O IoU somado do intervalo contra a referência, uma vez por semente. */
    static double[] seedIous(List<List<boolean[]>> byMonth, List<boolean[]> reference, int[] span) {
        int seedCount = byMonth.get(span[0]).size();
        double[] iou = new double[seedCount];
        for (int k = 0; k < seedCount; k++) {
            List<boolean[]> simulated = new ArrayList<>();
            for (List<boolean[]> month : byMonth) {
                simulated.add(month.get(k));
            }
            iou[k] = pooledIou(simulated, reference, span);
        }
        return iou;
    }

    private static String collectionLine(List<List<List<List<boolean[]>>>> seeds, List<boolean[]> collection,
                                         String[] terrainNames) {
        StringBuilder line = new StringBuilder();
        for (int t = 0; t < 2; t++) {
            line.append(terrainNames[t]).append(':');
            for (int e = 0; e < EmberRun.EMBERS.length; e++) {
                line.append(String.format(Locale.ROOT, " n %d %.3f/%.3f", EmberRun.EMBERS[e],
                        mean(seedIous(seeds.get(t).get(e), collection, SPANS[0])),
                        mean(seedIous(seeds.get(t).get(e), collection, SPANS[1]))));
            }
            line.append(t == 0 ? " | " : " (2023/2024-2025)");
        }
        return line.toString();
    }

    static int sumCrossings(List<boolean[]> masks, boolean[] barrier, GeoGrid grid, int[] span) {
        int sum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            sum += crossings(masks.get(m), barrier, grid.width(), grid.height(), MAX_RUN);
        }
        return sum;
    }

    static double meanHectares(List<List<boolean[]>> byMonth, int[] span) {
        double cellsSum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            for (boolean[] seed : byMonth.get(m)) {
                cellsSum += count(seed) / (double) byMonth.get(m).size();
            }
        }
        return cellsSum;
    }

    static double hectares(List<boolean[]> masks, int[] span, double cellHectares) {
        double sum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            sum += count(masks.get(m)) * cellHectares;
        }
        return sum;
    }

    static double mean(double[] v) {
        double s = 0;
        for (double x : v) {
            s += x;
        }
        return s / v.length;
    }

    static double min(double[] v) {
        double m = Double.POSITIVE_INFINITY;
        for (double x : v) {
            m = Math.min(m, x);
        }
        return m;
    }

    static double max(double[] v) {
        double m = Double.NEGATIVE_INFINITY;
        for (double x : v) {
            m = Math.max(m, x);
        }
        return m;
    }
}
