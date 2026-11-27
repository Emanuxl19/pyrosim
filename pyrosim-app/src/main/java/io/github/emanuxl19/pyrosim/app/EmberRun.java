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
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

/**
 * As brasas pulam as vias e os rios de Careiro? Uso: {@code ./gradlew :pyrosim-app:embers}.
 * <p>
 * A temporada do Rothermel da fase 24 ({@link RothermelRun}, com 2 horas de queima por dia) ganha as brasas do fogo de
 * superfície ({@link Firebrand}): cada célula alcançada pela frente lança {@code n} brasas, que caem a favor do vento
 * até a distância máxima de Albini e acendem com a probabilidade de Schroeder. O {@code n} é escolhido em
 * ago–nov/2023, com 5 sementes, nos dois terrenos (sem aceiro e com todas as ruas sem combustível); cada brasa que
 * acende é contada como salto de via ou de rio quando a linha reta da origem até onde caiu atravessa uma célula de
 * via ou de água.
 */
public final class EmberRun {

    static final int[] EMBERS = {0, 1, 4, 16};
    /** As horas de queima por dia escolhidas na fase 24, sem reajuste. */
    static final double BURN_HOURS = 2;
    private static final int SEEDS = 5;
    private static final int[][] SPANS = {{0, 4}, {4, 8}, {8, 10}};
    private static final String[] SPAN_NAMES = {"2023 (treino)", "2024-2025 (calmos)", "2026 (teste)"};
    private static final double FEET = 0.3048;
    private static final byte WATER = 80;

    private EmberRun() {
    }

    /** A cobertura a favor do vento e a sombra de cada célula. */
    static final class Cover {
        final double[] height;
        final boolean[] open;
        final double[] shade;

        private Cover(double[] height, boolean[] open, double[] shade) {
            this.height = height;
            this.open = open;
            this.shade = shade;
        }
    }

    /**
     * Floresta e mangue: cobertura fechada da altura da copa da fase 24, com a sombra da cobertura dela; campo, pasto,
     * lavoura e alagável: aberta, da altura do leito do modelo 1; arbusto: aberta, do modelo 6; o resto, sem cobertura.
     */
    static Cover cover(byte[] classes) {
        double[] height = new double[classes.length];
        boolean[] open = new boolean[classes.length];
        double[] shade = new double[classes.length];
        for (int i = 0; i < classes.length; i++) {
            switch (classes[i] & 0xFF) {
                case 10, 95 -> {
                    height[i] = RothermelRun.FOREST_CANOPY_HEIGHT_METERS;
                    shade[i] = RothermelRun.FOREST_CANOPY_COVER;
                }
                case 30, 40, 90 -> {
                    height[i] = FuelModel.ANDERSON_1.depthFeet() * FEET;
                    open[i] = true;
                }
                case 20 -> {
                    height[i] = FuelModel.ANDERSON_6.depthFeet() * FEET;
                    open[i] = true;
                }
                default -> open[i] = true;
            }
        }
        return new Cover(height, open, shade);
    }

    /** As brasas de um mês: a chama e o vento de cada dia, a cobertura e a sombra de cada célula. */
    static final class MonthEmbers implements ArrivalTime.Embers {
        private final RothermelRun.Terrain terrain;
        private final Cover cover;
        private final RothermelRun.DayRates[] days;
        private final DeadMoisture[] moisture;
        private final double[] maxTemperature;

        MonthEmbers(RothermelRun.Terrain terrain, Cover cover, RothermelRun.DayRates[] days, DeadMoisture[] moisture,
                    double[] maxTemperature) {
            this.terrain = terrain;
            this.cover = cover;
            this.days = days;
            this.moisture = moisture;
            this.maxTemperature = maxTemperature;
        }

        @Override
        public double maxDistance(int cell, int day) {
            return Firebrand.surfaceFireMaxDistance(days[day].flameLength(cell), days[day].windTwentyFoot(),
                    cover.height[cell], cover.open[cell]);
        }

        @Override
        public double azimuth(int day) {
            return days[day].windAzimuth();
        }

        @Override
        public double ignitionProbability(int cell, int day) {
            return terrain.blocked[cell] ? 0
                    : Firebrand.ignitionProbability(maxTemperature[day], cover.shade[cell], moisture[day].oneHour());
        }
    }

    /** As velocidades de cada dia do mês. */
    static RothermelRun.DayRates[] days(RothermelRun.Terrain t, DeadMoisture[] moisture, Weather[] wind) {
        RothermelRun.DayRates[] days = new RothermelRun.DayRates[moisture.length];
        for (int d = 0; d < days.length; d++) {
            days[d] = new RothermelRun.DayRates(t, moisture[d], wind[d]);
        }
        return days;
    }

    /** A temporada do mês com {@code burnHours} horas de queima por dia e {@code embersPerCell} brasas por célula. */
    static ArrivalTime.Season season(RothermelRun.Terrain t, Cover c, DeadMoisture[] moisture, double[] maxTemperature,
                                     Weather[] wind, IntFunction<int[]> ignitions, double burnHours, int embersPerCell,
                                     long seed) {
        return season(t, c, days(t, moisture, wind), moisture, maxTemperature, ignitions, burnHours, embersPerCell,
                seed);
    }

    /** A mesma temporada com as velocidades de cada dia já montadas (o cache delas vale para todas as sementes). */
    static ArrivalTime.Season season(RothermelRun.Terrain t, Cover c, RothermelRun.DayRates[] days,
                                     DeadMoisture[] moisture, double[] maxTemperature, IntFunction<int[]> ignitions,
                                     double burnHours, int embersPerCell, long seed) {
        return new ArrivalTime.Season(t.width, t.height, t.cellMeters, t.blocked, burnHours * 3600, days,
                ignitions, new MonthEmbers(t, c, days, moisture, maxTemperature), embersPerCell, seed);
    }

    /** Se a linha reta entre os centros das duas células passa por uma célula marcada, sem contar as pontas. */
    static boolean crosses(int from, int to, int width, boolean[] mask) {
        int x0 = from % width;
        int y0 = from / width;
        int dx = to % width - x0;
        int dy = to / width - y0;
        int steps = 4 * Math.max(Math.abs(dx), Math.abs(dy));
        for (int s = 1; s < steps; s++) {
            int cell = (y0 + (int) Math.round((double) dy * s / steps)) * width
                    + x0 + (int) Math.round((double) dx * s / steps);
            if (cell != from && cell != to && mask[cell]) {
                return true;
            }
        }
        return false;
    }

    /** O que as brasas que acenderam fizeram num mês: quantas, a distância somada e quantas pularam via e rio. */
    record Jumps(int spots, double meters, int roads, int rivers) {

        static Jumps of(ArrivalTime.Season s, int width, double cellMeters, boolean[] road, boolean[] water) {
            int[] from = s.spotSources();
            int[] to = s.spotTargets();
            double meters = 0;
            int roads = 0;
            int rivers = 0;
            for (int k = 0; k < to.length; k++) {
                meters += Math.hypot(to[k] % width - from[k] % width, to[k] / width - from[k] / width) * cellMeters;
                roads += crosses(from[k], to[k], width, road) ? 1 : 0;
                rivers += crosses(from[k], to[k], width, water) ? 1 : 0;
            }
            return new Jumps(to.length, meters, roads, rivers);
        }
    }

    private static DeadMoisture[] moisture(MonthScenario s) {
        return RothermelRun.moisture(s);
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/brasas");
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
        Cover cover = cover(classes);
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

        List<String> report = new ArrayList<>();
        int roadCells = 0;
        int waterCells = 0;
        for (int i = 0; i < cells; i++) {
            roadCells += roadMask[i] ? 1 : 0;
            waterCells += waterMask[i] ? 1 : 0;
        }
        report.add(String.format(Locale.ROOT, "Brasas no quadro de Careiro (%d x %d celulas de %.0f m): Rothermel da fase"
                + " 24 com B = %.0f h; %d celulas de via (todas as ruas do OpenStreetMap, (c) colaboradores do"
                + " OpenStreetMap) e %d de agua", grid.width(), grid.height(), grid.cellSizeMeters(), BURN_HOURS,
                roadCells, waterCells));
        report.add(String.format(Locale.ROOT, "  cobertura a favor do vento: floresta fechada de %.0f m com sombra de"
                + " %.0f%%; capim aberto de %.2f m; arbusto aberto de %.2f m; desvio de 15 graus; %d sementes",
                RothermelRun.FOREST_CANOPY_HEIGHT_METERS, 100 * RothermelRun.FOREST_CANOPY_COVER,
                FuelModel.ANDERSON_1.depthFeet() * FEET, FuelModel.ANDERSON_6.depthFeet() * FEET, SEEDS));

        report.add("");
        report.add("A FISICA NO DIA SECO MEDIO DE CADA MES (plano; vento de 20 pes do dia medio; temperatura maxima"
                + " media): chama, distancia maxima das brasas e probabilidade de ignicao");
        for (MonthScenario s : base) {
            DeadMoisture[] m = moisture(s);
            double oneHour = 0;
            double wind = 0;
            double temperature = 0;
            int dry = 0;
            for (int d = 0; d < m.length; d++) {
                wind += Math.hypot(s.dailyWind[d].windX(), s.dailyWind[d].windY()) / m.length;
                temperature += s.maxTemperature[d] / m.length;
                if (s.rain[d] < DeadMoisture.SOAKING_RAIN_MM) {
                    oneHour += m[d].oneHour();
                    dry++;
                }
            }
            oneHour /= Math.max(1, dry);
            DeadMoisture mean = new DeadMoisture(oneHour, oneHour + 0.01, oneHour + 0.02);
            double twenty = WindAdjustment.tenMeterToTwentyFoot(wind);
            SurfaceFire.Spread grass = SurfaceFire.spread(FuelModel.ANDERSON_1, mean, 0, 0,
                    twenty * WindAdjustment.factor(0, 0, 0, FuelModel.ANDERSON_1.depthFeet() * FEET), 0, 0, 0);
            SurfaceFire.Spread litter = SurfaceFire.spread(FuelModel.ANDERSON_8, mean, 0, 0,
                    twenty * WindAdjustment.factor(RothermelRun.FOREST_CANOPY_COVER,
                            RothermelRun.FOREST_CANOPY_HEIGHT_METERS, RothermelRun.FOREST_CROWN_RATIO,
                            FuelModel.ANDERSON_8.depthFeet() * FEET), 0, 0, 0);
            report.add(String.format(Locale.ROOT, "  %s: capim chama %.2f m, brasas ate %.0f m, ignicao %.2f | folhico"
                            + " sob copa chama %.2f m, brasas ate %.0f m, ignicao %.2f", s.month, grass.flameLength(),
                    Firebrand.surfaceFireMaxDistance(grass.flameLength(), twenty,
                            FuelModel.ANDERSON_1.depthFeet() * FEET, true),
                    Firebrand.ignitionProbability(temperature, 0, oneHour), litter.flameLength(),
                    Firebrand.surfaceFireMaxDistance(litter.flameLength(), twenty,
                            RothermelRun.FOREST_CANOPY_HEIGHT_METERS, false),
                    Firebrand.ignitionProbability(temperature, RothermelRun.FOREST_CANOPY_COVER, oneHour)));
        }
        Files.write(output.resolve("brasas.txt"), report, StandardCharsets.UTF_8);

        // [terreno][n][mes][semente]
        BurnedAreaComparison[][][][] comparison = new BurnedAreaComparison[2][EMBERS.length][][];
        Jumps[][][][] jumps = new Jumps[2][EMBERS.length][][];
        int september = RothermelRun.MONTHS.indexOf(YearMonth.of(2026, 9));
        ArrivalTime.Season[] septemberRoads = new ArrivalTime.Season[EMBERS.length];
        for (int t = 0; t < 2; t++) {
            for (int e = 0; e < EMBERS.length; e++) {
                comparison[t][e] = new BurnedAreaComparison[RothermelRun.MONTHS.size()][];
                jumps[t][e] = new Jumps[RothermelRun.MONTHS.size()][];
            }
            for (int m = 0; m < RothermelRun.MONTHS.size(); m++) {
                MonthScenario s = scenarios.get(t).get(m);
                DeadMoisture[] moisture = moisture(s);
                RothermelRun.DayRates[] days = days(terrains[t], moisture, s.dailyWind);
                for (int e = 0; e < EMBERS.length; e++) {
                    int seeds = EMBERS[e] == 0 ? 1 : SEEDS;
                    comparison[t][e][m] = new BurnedAreaComparison[seeds];
                    jumps[t][e][m] = new Jumps[seeds];
                    for (int k = 0; k < seeds; k++) {
                        ArrivalTime.Season season = season(terrains[t], cover, days, moisture, s.maxTemperature,
                                s::detectionCells, BURN_HOURS, EMBERS[e], FireDemo.SEED + k);
                        comparison[t][e][m][k] = BurnedAreaComparison.compare(grid,
                                RothermelRun.state(season.burned()), s.burned, CalibrationRun.PIXEL_THRESHOLD);
                        jumps[t][e][m][k] = Jumps.of(season, grid.width(), grid.cellSizeMeters(), roadMask,
                                waterMask);
                        if (t == 1 && m == september && k == 0) {
                            septemberRoads[e] = season;
                        }
                    }
                }
                System.out.printf(Locale.ROOT, "%s %s pronto (%.0f s)%n", terrainNames[t], s.month,
                        (System.nanoTime() - t0) / 1e9);
            }
        }

        report.add("");
        report.add("ESCOLHA DE n (brasas por celula) em ago-nov/2023: IoU somado, media das sementes (menor a maior)");
        int[] chosen = new int[2];
        for (int t = 0; t < 2; t++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s", terrainNames[t]));
            double best = -1;
            for (int e = 0; e < EMBERS.length; e++) {
                double[] iou = seedIous(comparison[t][e], SPANS[0]);
                line.append(String.format(Locale.ROOT, " | n %2d: %.3f (%.3f a %.3f)", EMBERS[e], mean(iou), min(iou),
                        max(iou)));
                if (mean(iou) > best) {
                    best = mean(iou);
                    chosen[t] = e;
                }
            }
            line.append(String.format(Locale.ROOT, " | escolhido n = %d", EMBERS[chosen[t]]));
            report.add(line.toString());
        }

        report.add("");
        report.add("IoU SOMADO, media das sementes (menor a maior) | area simulada media (ha), " + String.join(" | ",
                SPAN_NAMES));
        for (int t = 0; t < 2; t++) {
            for (int e = 0; e < EMBERS.length; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d %-11s",
                        terrainNames[t], EMBERS[e], e == chosen[t] ? "(escolhido)" : ""));
                for (int[] span : SPANS) {
                    double[] iou = seedIous(comparison[t][e], span);
                    line.append(String.format(Locale.ROOT, " | %.3f (%.3f a %.3f) %6.0f", mean(iou), min(iou),
                            max(iou), meanHectares(comparison[t][e], span)));
                }
                report.add(line.toString());
            }
        }
        report.add(String.format(Locale.ROOT, "  observado no AQ1km: %.0f | %.0f | %.0f ha",
                observedHectares(comparison[0][0], SPANS[0]), observedHectares(comparison[0][0], SPANS[1]),
                observedHectares(comparison[0][0], SPANS[2])));
        Files.write(output.resolve("brasas.txt"), report, StandardCharsets.UTF_8);

        report.add("");
        report.add("SALTOS, media por semente: brasas que acenderam | distancia media | quantas pularam uma via |"
                + " quantas pularam agua");
        for (int t = 0; t < 2; t++) {
            for (int e = 1; e < EMBERS.length; e++) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s n %2d", terrainNames[t],
                        EMBERS[e]));
                for (int p = 0; p < SPANS.length; p++) {
                    double spots = 0;
                    double meters = 0;
                    double roadJumps = 0;
                    double riverJumps = 0;
                    for (int m = SPANS[p][0]; m < SPANS[p][1]; m++) {
                        for (Jumps j : jumps[t][e][m]) {
                            spots += j.spots / (double) SEEDS;
                            meters += j.meters / SEEDS;
                            roadJumps += j.roads / (double) SEEDS;
                            riverJumps += j.rivers / (double) SEEDS;
                        }
                    }
                    line.append(String.format(Locale.ROOT, " | %s: %6.0f, %3.0f m, %5.0f via, %4.0f agua",
                            SPAN_NAMES[p], spots, spots > 0 ? meters / spots : 0, roadJumps, riverJumps));
                }
                report.add(line.toString());
            }
        }

        report.add("");
        report.add("MES A MES (IoU medio e area media, ha): sem brasas | " + EMBERS[EMBERS.length - 1]
                + " brasas por celula, nos dois terrenos");
        for (int m = 0; m < RothermelRun.MONTHS.size(); m++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %s %5.0f ha observados",
                    RothermelRun.MONTHS.get(m), comparison[0][0][m][0].observedHectares()));
            for (int t = 0; t < 2; t++) {
                for (int e : new int[] {0, EMBERS.length - 1}) {
                    double iou = 0;
                    double area = 0;
                    for (BurnedAreaComparison c : comparison[t][e][m]) {
                        iou += c.iou() / comparison[t][e][m].length;
                        area += c.simulatedHectares() / comparison[t][e][m].length;
                    }
                    line.append(String.format(Locale.ROOT, " | %s n %d: %.3f %5.0f", terrainNames[t], EMBERS[e], iou,
                            area));
                }
            }
            report.add(line.toString());
        }

        int shown = chosen[1] == 0 ? EMBERS.length - 1 : chosen[1];
        Path image = output.resolve("brasas-2026-09.png");
        writeEmbers(image, scenarios.get(1).get(september), septemberRoads[shown], roadMask);
        report.add("");
        report.add(String.format(Locale.ROOT, "set/2026 com todas as ruas, n = %d, semente %d (vermelho: os dois;"
                + " laranja: so simulado; azul: so observado; branco: via; magenta: acesa por brasa): %s",
                EMBERS[shown], FireDemo.SEED, image));
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("brasas.txt"), report, StandardCharsets.UTF_8);
    }

    /** O IoU somado do intervalo de meses, uma vez por semente. */
    static double[] seedIous(BurnedAreaComparison[][] byMonth, int[] span) {
        double[] iou = new double[byMonth[span[0]].length];
        for (int k = 0; k < iou.length; k++) {
            iou[k] = RothermelRun.pooledIou(byMonth, span, k);
        }
        return iou;
    }

    static double meanHectares(BurnedAreaComparison[][] byMonth, int[] span) {
        double sum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            for (BurnedAreaComparison c : byMonth[m]) {
                sum += c.simulatedHectares() / byMonth[m].length;
            }
        }
        return sum;
    }

    static double observedHectares(BurnedAreaComparison[][] byMonth, int[] span) {
        double sum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            sum += byMonth[m][0].observedHectares();
        }
        return sum;
    }

    /** A comparação com o AQ1km, com as vias em branco e as células acesas por brasa em magenta. */
    private static void writeEmbers(Path file, MonthScenario s, ArrivalTime.Season season, boolean[] road)
            throws IOException {
        BufferedImage image = RothermelRun.comparisonImage(s, RothermelRun.state(season.burned()));
        int width = s.grid.width();
        int height = s.grid.height();
        for (int i = 0; i < road.length; i++) {
            if (road[i]) {
                image.setRGB(i % width, height - 1 - i / width, 0xF5F5F5);
            }
        }
        for (int target : season.spotTargets()) {
            image.setRGB(target % width, height - 1 - target / width, 0xE040FB);
        }
        RothermelRun.writeDoubled(file, image);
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
}
