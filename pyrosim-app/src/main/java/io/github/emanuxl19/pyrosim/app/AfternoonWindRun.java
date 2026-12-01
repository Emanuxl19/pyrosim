package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.core.rothermel.ArrivalTime;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.core.rothermel.Firebrand;
import io.github.emanuxl19.pyrosim.core.rothermel.FuelModel;
import io.github.emanuxl19.pyrosim.core.rothermel.SurfaceFire;
import io.github.emanuxl19.pyrosim.core.rothermel.WindAdjustment;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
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
 * O vento da tarde muda o Rothermel e as brasas de Careiro? Uso: {@code ./gradlew :pyrosim-app:afternoon}.
 * <p>
 * As fases 24 e 25 usam o vento médio vetorial das 24 horas do dia, mas a umidade do morto é a da tarde. Aqui o vento
 * de cada dia pode ser também o da tarde: a média vetorial das 12 h às 18 h locais (16 h às 22 h UTC). O {@code B}
 * (horas de queima por dia) é escolhido de novo em ago–nov/2023 para cada vento e cada terreno, e as brasas da fase 25
 * rodam com o vento da tarde, com o {@code n} escolhido de novo em 2023, com 5 sementes.
 */
public final class AfternoonWindRun {

    /** A grade de {@code B} da fase 24 com meia hora a mais, decidida antes das rodadas. */
    static final double[] BURN_HOURS = {0.5, 1, 2, 3, 4, 6, 8, 12};
    /** Careiro (Amazonas) fica em UTC−4 o ano todo. */
    static final int LOCAL_UTC_OFFSET = -4;
    /** A distância de queda que passa uma via de uma célula: o alvo arredonda para o centro a 2 células (fase 25). */
    private static final double ROAD_CROSSING_METERS = 45;
    private static final double PHASE_24_BURN_HOURS = 2;
    private static final int SEEDS = 5;
    private static final int[][] SPANS = {{0, 4}, {4, 8}, {8, 10}};
    private static final String[] SPAN_NAMES = {"2023 (treino)", "2024-2025 (calmos)", "2026 (teste)"};
    private static final String[] TERRAINS = {"sem aceiro", "todas as ruas"};
    private static final double FEET = 0.3048;
    private static final byte WATER = 80;

    /** As horas UTC de cada dia cuja média vetorial é o vento do dia. */
    enum WindHours {
        DAY(0, 24, "vento do dia"),
        AFTERNOON(12 - LOCAL_UTC_OFFSET, 18 - LOCAL_UTC_OFFSET, "vento da tarde");

        final int fromUtc;
        final int toUtc;
        final String label;

        WindHours(int fromUtc, int toUtc, String label) {
            this.fromUtc = fromUtc;
            this.toUtc = toUtc;
            this.label = label;
        }

        Weather[] of(MonthScenario s) {
            return s.windBetween(fromUtc, toUtc);
        }
    }

    private AfternoonWindRun() {
    }

    /** O índice do maior valor; no empate, o primeiro. */
    static int best(double[] values) {
        int best = 0;
        for (int k = 1; k < values.length; k++) {
            if (values[k] > values[best]) {
                best = k;
            }
        }
        return best;
    }

    /**
     * O dia seco médio de um mês, como nas fases 24 e 25: a umidade do morto de 1 h dos dias sem chuva forte, e o vento
     * a 10 m (m/s) e a temperatura máxima (°C) médios de todos os dias. Dele saem a velocidade da cabeça no plano e a
     * distância máxima das brasas do capim (modelo 1, aberto) e do folhiço sob a copa (modelo 8).
     */
    record DryDay(double oneHour, double wind, double temperature) {

        static DryDay of(DeadMoisture[] moisture, double[] rain, double[] maxTemperature, double[] windSpeed) {
            double oneHour = 0;
            int dry = 0;
            double wind = 0;
            double temperature = 0;
            for (int d = 0; d < moisture.length; d++) {
                wind += windSpeed[d] / moisture.length;
                temperature += maxTemperature[d] / moisture.length;
                if (rain[d] < DeadMoisture.SOAKING_RAIN_MM) {
                    oneHour += moisture[d].oneHour();
                    dry++;
                }
            }
            return new DryDay(oneHour / Math.max(1, dry), wind, temperature);
        }

        private double twentyFoot() {
            return WindAdjustment.tenMeterToTwentyFoot(wind);
        }

        private SurfaceFire.Spread grass() {
            return SurfaceFire.spread(FuelModel.ANDERSON_1, new DeadMoisture(oneHour, oneHour + 0.01, oneHour + 0.02),
                    0, 0, twentyFoot() * WindAdjustment.factor(0, 0, 0, FuelModel.ANDERSON_1.depthFeet() * FEET), 0, 0,
                    0);
        }

        private SurfaceFire.Spread litter() {
            return SurfaceFire.spread(FuelModel.ANDERSON_8, new DeadMoisture(oneHour, oneHour + 0.01, oneHour + 0.02),
                    0, 0, twentyFoot() * WindAdjustment.factor(RothermelRun.FOREST_CANOPY_COVER,
                            RothermelRun.FOREST_CANOPY_HEIGHT_METERS, RothermelRun.FOREST_CROWN_RATIO,
                            FuelModel.ANDERSON_8.depthFeet() * FEET), 0, 0, 0);
        }

        /** A cabeça do capim no plano, m/s. */
        double grassRate() {
            return grass().headRate();
        }

        /** A cabeça do folhiço sob a copa no plano, m/s. */
        double litterRate() {
            return litter().headRate();
        }

        /** A distância máxima das brasas do capim, m. */
        double grassEmbers() {
            return Firebrand.surfaceFireMaxDistance(grass().flameLength(), twentyFoot(),
                    FuelModel.ANDERSON_1.depthFeet() * FEET, true);
        }

        /** A distância máxima das brasas do folhiço sob a copa, m. */
        double litterEmbers() {
            return Firebrand.surfaceFireMaxDistance(litter().flameLength(), twentyFoot(),
                    RothermelRun.FOREST_CANOPY_HEIGHT_METERS, false);
        }
    }

    /** A velocidade (m/s) de cada dia: o tamanho do vetor médio. */
    static double[] speeds(Weather[] wind) {
        double[] speed = new double[wind.length];
        for (int d = 0; d < wind.length; d++) {
            speed[d] = Math.hypot(wind[d].windX(), wind[d].windY());
        }
        return speed;
    }

    /** O {@code B} (índice da coluna) de maior IoU dos pixels somados nos meses do intervalo; no empate, o menor. */
    static int chooseBurnHours(BurnedAreaComparison[][] byMonth, int[] span) {
        double[] iou = new double[byMonth[span[0]].length];
        for (int k = 0; k < iou.length; k++) {
            iou[k] = RothermelRun.pooledIou(byMonth, span, k);
        }
        return best(iou);
    }

    /**
     * Os saltos dos meses do intervalo, por semente: brasas que acenderam, distância média (m), saltos de via e saltos
     * de água. Cada mês divide pelo número de sementes dele.
     */
    static double[] jumpTotals(EmberRun.Jumps[][] byMonth, int[] span) {
        double spots = 0;
        double meters = 0;
        double roads = 0;
        double rivers = 0;
        for (int m = span[0]; m < span[1]; m++) {
            double seeds = byMonth[m].length;
            for (EmberRun.Jumps j : byMonth[m]) {
                spots += j.spots() / seeds;
                meters += j.meters() / seeds;
                roads += j.roads() / seeds;
                rivers += j.rivers() / seeds;
            }
        }
        return new double[] {spots, spots > 0 ? meters / spots : 0, roads, rivers};
    }

    /** Quantos meses têm a brasa do capim do dia seco médio a {@code meters} ou mais. */
    static int crossingMonths(DryDay[] months, double meters) {
        int n = 0;
        for (DryDay d : months) {
            n += d.grassEmbers() >= meters ? 1 : 0;
        }
        return n;
    }

    /** A média do IoU e da área simulada (ha) das sementes. */
    static double[] seedMean(BurnedAreaComparison[] seeds) {
        double iou = 0;
        double area = 0;
        for (BurnedAreaComparison c : seeds) {
            iou += c.iou() / seeds.length;
            area += c.simulatedHectares() / seeds.length;
        }
        return new double[] {iou, area};
    }

    /** As colunas de {@code B} do relatório: a escolhida e, se for outra, a da fase 24. */
    static int[] shownBurnHours(int chosen, int phase24) {
        return chosen == phase24 ? new int[] {chosen} : new int[] {chosen, phase24};
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/vento-tarde");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        GeoGrid grid = MapArea.CAREIRO.grid;
        List<MonthScenario> base = new ArrayList<>();
        for (YearMonth month : RothermelRun.MONTHS) {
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
        RothermelRun.Terrain[] terrains = {
                RothermelRun.terrain(base.getFirst().landscape, classes, RothermelRun.Fuels.BASE, null),
                RothermelRun.terrain(roads.landscape(), classes, RothermelRun.Fuels.BASE, null)};
        List<List<MonthScenario>> scenarios = List.of(base, base.stream().map(s -> s.withFirebreaks(roads)).toList());
        int months = RothermelRun.MONTHS.size();
        WindHours[] winds = WindHours.values();
        // [vento][mes][dia]: o mesmo vento nos dois terrenos
        Weather[][][] wind = new Weather[winds.length][months][];
        for (int w = 0; w < winds.length; w++) {
            for (int m = 0; m < months; m++) {
                wind[w][m] = winds[w].of(base.get(m));
            }
        }

        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Vento da tarde no Rothermel de Careiro (%d x %d celulas de %.0f m), contra"
                + " o AQ1km: vento do dia = media vetorial das 0-24 h UTC (fases 24 e 25); vento da tarde = das %d as"
                + " %d h UTC (12-18 h locais)", grid.width(), grid.height(), grid.cellSizeMeters(),
                WindHours.AFTERNOON.fromUtc, WindHours.AFTERNOON.toUtc));

        report.add("");
        report.add("O VENTO DE CADA MES a 10 m (m/s): media vetorial (media das velocidades horarias), do dia e da tarde;"
                + " e o dia seco medio com o vento do dia -> o da tarde: cabeca do capim (1) e do folhico sob copa (8),"
                + " brasas do capim e do folhico");
        // [vento][mes]
        DryDay[][] dry = new DryDay[winds.length][months];
        for (int m = 0; m < months; m++) {
            MonthScenario s = base.get(m);
            DeadMoisture[] moisture = RothermelRun.moisture(s);
            double[] scalar = new double[winds.length];
            for (int w = 0; w < winds.length; w++) {
                dry[w][m] = DryDay.of(moisture, s.rain, s.maxTemperature, speeds(wind[w][m]));
                scalar[w] = RothermelRun.mean(s.speedBetween(winds[w].fromUtc, winds[w].toUtc));
            }
            DryDay day = dry[0][m];
            DryDay late = dry[1][m];
            report.add(String.format(Locale.ROOT, "  %s: dia %.1f (%.1f), tarde %.1f (%.1f) | capim %3.0f -> %3.0f m/h,"
                            + " folhico %.1f -> %.1f m/h | brasas do capim %2.0f -> %2.0f m, do folhico %.0f -> %.0f m",
                    s.month, day.wind(), scalar[0], late.wind(), scalar[1], day.grassRate() * 3600,
                    late.grassRate() * 3600, day.litterRate() * 3600, late.litterRate() * 3600, day.grassEmbers(),
                    late.grassEmbers(), day.litterEmbers(), late.litterEmbers()));
        }
        report.add(String.format(Locale.ROOT, "  meses em que a brasa do capim passa uma via de uma celula (>= %.0f m) no"
                + " dia seco medio: %d de %d com o vento do dia, %d com o da tarde", ROAD_CROSSING_METERS,
                crossingMonths(dry[0], ROAD_CROSSING_METERS), months, crossingMonths(dry[1], ROAD_CROSSING_METERS)));
        Files.write(output.resolve("vento-tarde.txt"), report, StandardCharsets.UTF_8);

        // Rothermel sem brasas: [vento][terreno][mes][B]
        BurnedAreaComparison[][][][] rothermel = new BurnedAreaComparison[winds.length][2][months][];
        int september = RothermelRun.MONTHS.indexOf(YearMonth.of(2026, 9));
        boolean[][] afternoonSeptember = null;
        for (int w = 0; w < winds.length; w++) {
            for (int t = 0; t < 2; t++) {
                for (int m = 0; m < months; m++) {
                    MonthScenario s = scenarios.get(t).get(m);
                    boolean[][] burned = RothermelRun.simulate(terrains[t], RothermelRun.moisture(s), wind[w][m],
                            s::detectionCells, BURN_HOURS);
                    rothermel[w][t][m] = new BurnedAreaComparison[BURN_HOURS.length];
                    for (int k = 0; k < BURN_HOURS.length; k++) {
                        rothermel[w][t][m][k] = BurnedAreaComparison.compare(grid, RothermelRun.state(burned[k]),
                                s.burned, CalibrationRun.PIXEL_THRESHOLD);
                    }
                    if (w == WindHours.AFTERNOON.ordinal() && t == 0 && m == september) {
                        afternoonSeptember = burned;
                    }
                }
                System.out.printf(Locale.ROOT, "Rothermel %s, %s pronto (%.0f s)%n", winds[w].label, TERRAINS[t],
                        (System.nanoTime() - t0) / 1e9);
            }
        }

        report.add("");
        report.add("CALIBRACAO: IoU somado de ago-nov/2023 para cada B (horas de queima por dia)");
        int[][] chosen = new int[winds.length][2];
        for (int w = 0; w < winds.length; w++) {
            for (int t = 0; t < 2; t++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-15s %-14s", winds[w].label,
                        TERRAINS[t]));
                for (int k = 0; k < BURN_HOURS.length; k++) {
                    line.append(String.format(Locale.ROOT, " %4.1f h %.3f |", BURN_HOURS[k],
                            RothermelRun.pooledIou(rothermel[w][t], SPANS[0], k)));
                }
                chosen[w][t] = chooseBurnHours(rothermel[w][t], SPANS[0]);
                line.append(String.format(Locale.ROOT, " escolhido %.1f h", BURN_HOURS[chosen[w][t]]));
                report.add(line.toString());
            }
        }

        report.add("");
        report.add("ROTHERMEL SEM BRASAS: IoU somado | area simulada / observada (ha), " + String.join(" | ", SPAN_NAMES));
        int phase24 = indexOf(BURN_HOURS, PHASE_24_BURN_HOURS);
        for (int w = 0; w < winds.length; w++) {
            for (int t = 0; t < 2; t++) {
                int own = chosen[w][t];
                for (int k : shownBurnHours(own, phase24)) {
                    StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-15s %-14s B %4.1f h %-11s",
                            winds[w].label, TERRAINS[t], BURN_HOURS[k], k == own ? "(escolhido)" : "(da fase 24)"));
                    for (int[] span : SPANS) {
                        line.append(String.format(Locale.ROOT, " | %.3f %6.0f / %6.0f",
                                RothermelRun.pooledIou(rothermel[w][t], span, k),
                                RothermelRun.hectares(rothermel[w][t], span, k, true),
                                RothermelRun.hectares(rothermel[w][t], span, k, false)));
                    }
                    report.add(line.toString());
                }
            }
        }
        Files.write(output.resolve("vento-tarde.txt"), report, StandardCharsets.UTF_8);

        // brasas com o vento da tarde e o B dele: [terreno][n][mes][semente]
        int afternoon = WindHours.AFTERNOON.ordinal();
        int[] embers = EmberRun.EMBERS;
        BurnedAreaComparison[][][][] comparison = new BurnedAreaComparison[2][embers.length][months][];
        EmberRun.Jumps[][][][] jumps = new EmberRun.Jumps[2][embers.length][months][];
        boolean sameAsRothermel = true;
        for (int t = 0; t < 2; t++) {
            double burnHours = BURN_HOURS[chosen[afternoon][t]];
            for (int m = 0; m < months; m++) {
                MonthScenario s = scenarios.get(t).get(m);
                DeadMoisture[] moisture = RothermelRun.moisture(s);
                RothermelRun.DayRates[] days = EmberRun.days(terrains[t], moisture, wind[afternoon][m]);
                for (int e = 0; e < embers.length; e++) {
                    int seeds = embers[e] == 0 ? 1 : SEEDS;
                    comparison[t][e][m] = new BurnedAreaComparison[seeds];
                    jumps[t][e][m] = new EmberRun.Jumps[seeds];
                    for (int k = 0; k < seeds; k++) {
                        ArrivalTime.Season season = EmberRun.season(terrains[t], cover, days, moisture,
                                s.maxTemperature, s::detectionCells, burnHours, embers[e], FireDemo.SEED + k);
                        comparison[t][e][m][k] = BurnedAreaComparison.compare(grid,
                                RothermelRun.state(season.burned()), s.burned, CalibrationRun.PIXEL_THRESHOLD);
                        jumps[t][e][m][k] = EmberRun.Jumps.of(season, grid.width(), grid.cellSizeMeters(), roadMask,
                                waterMask);
                    }
                }
                sameAsRothermel &= Double.compare(comparison[t][0][m][0].simulatedHectares(),
                        rothermel[afternoon][t][m][chosen[afternoon][t]].simulatedHectares()) == 0;
            }
            System.out.printf(Locale.ROOT, "brasas %s pronto (%.0f s)%n", TERRAINS[t], (System.nanoTime() - t0) / 1e9);
        }

        report.add("");
        report.add("BRASAS COM O VENTO DA TARDE (B escolhido acima para o vento da tarde): escolha de n em ago-nov/2023,"
                + " IoU somado medio das " + SEEDS + " sementes (menor a maior)");
        int[] chosenEmbers = new int[2];
        for (int t = 0; t < 2; t++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s B %.1f h", TERRAINS[t],
                    BURN_HOURS[chosen[afternoon][t]]));
            double[] means = new double[embers.length];
            for (int e = 0; e < embers.length; e++) {
                double[] iou = EmberRun.seedIous(comparison[t][e], SPANS[0]);
                means[e] = RothermelRun.mean(iou);
                line.append(String.format(Locale.ROOT, " | n %2d: %.3f (%.3f a %.3f)", embers[e], means[e],
                        RothermelRun.min(iou), RothermelRun.max(iou)));
            }
            chosenEmbers[t] = best(means);
            line.append(String.format(Locale.ROOT, " | escolhido n = %d", embers[chosenEmbers[t]]));
            report.add(line.toString());
        }
        report.add("  conferencia: n = 0 da a mesma area que o Rothermel da tarde sem brasas em todos os meses: "
                + (sameAsRothermel ? "sim" : "NAO"));

        report.add("");
        report.add("IoU SOMADO COM BRASAS, media das sementes (menor a maior) | area simulada media (ha), "
                + String.join(" | ", SPAN_NAMES));
        for (int t = 0; t < 2; t++) {
            for (int e = 0; e < embers.length; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d %-11s", TERRAINS[t],
                        embers[e], e == chosenEmbers[t] ? "(escolhido)" : ""));
                for (int[] span : SPANS) {
                    double[] iou = EmberRun.seedIous(comparison[t][e], span);
                    line.append(String.format(Locale.ROOT, " | %.3f (%.3f a %.3f) %6.0f", RothermelRun.mean(iou),
                            RothermelRun.min(iou), RothermelRun.max(iou), EmberRun.meanHectares(comparison[t][e], span)));
                }
                report.add(line.toString());
            }
        }
        report.add(String.format(Locale.ROOT, "  observado no AQ1km: %.0f | %.0f | %.0f ha",
                EmberRun.observedHectares(comparison[0][0], SPANS[0]),
                EmberRun.observedHectares(comparison[0][0], SPANS[1]),
                EmberRun.observedHectares(comparison[0][0], SPANS[2])));

        report.add("");
        report.add("SALTOS COM O VENTO DA TARDE, media por semente: brasas que acenderam | distancia media | quantas"
                + " pularam uma via | quantas pularam agua");
        for (int t = 0; t < 2; t++) {
            for (int e = 1; e < embers.length; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d", TERRAINS[t],
                        embers[e]));
                for (int p = 0; p < SPANS.length; p++) {
                    double[] total = jumpTotals(jumps[t][e], SPANS[p]);
                    line.append(String.format(Locale.ROOT, " | %s: %6.0f, %3.0f m, %5.0f via, %4.0f agua",
                            SPAN_NAMES[p], total[0], total[1], total[2], total[3]));
                }
                report.add(line.toString());
            }
        }

        report.add("");
        report.add("MES A MES, sem aceiro (IoU e area simulada, ha): vento do dia com o B dele | vento da tarde com o B"
                + " dele | vento da tarde com " + embers[embers.length - 1] + " brasas por celula (media das sementes)");
        for (int m = 0; m < months; m++) {
            BurnedAreaComparison day = rothermel[0][0][m][chosen[0][0]];
            BurnedAreaComparison late = rothermel[afternoon][0][m][chosen[afternoon][0]];
            double[] withEmbers = seedMean(comparison[0][embers.length - 1][m]);
            report.add(String.format(Locale.ROOT, "  %s %5.0f ha observados | dia %.3f %6.0f | tarde %.3f %6.0f |"
                            + " tarde com brasas %.3f %6.0f", RothermelRun.MONTHS.get(m), day.observedHectares(),
                    day.iou(), day.simulatedHectares(), late.iou(), late.simulatedHectares(), withEmbers[0],
                    withEmbers[1]));
        }

        Path image = output.resolve("vento-tarde-2026-09.png");
        RothermelRun.writeDoubled(image, RothermelRun.comparisonImage(base.get(september),
                RothermelRun.state(afternoonSeptember[chosen[afternoon][0]])));
        report.add("");
        report.add(String.format(Locale.ROOT, "set/2026 sem aceiro, vento da tarde, B %.1f h (vermelho: os dois; laranja:"
                + " so simulado; azul: so observado): %s", BURN_HOURS[chosen[afternoon][0]], image));
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("vento-tarde.txt"), report, StandardCharsets.UTF_8);
    }

    /** A posição de {@code value} na grade; fora dela é erro. */
    static int indexOf(double[] values, double value) {
        for (int k = 0; k < values.length; k++) {
            if (Double.compare(values[k], value) == 0) {
                return k;
            }
        }
        throw new IllegalArgumentException(value + " fora da grade");
    }
}
