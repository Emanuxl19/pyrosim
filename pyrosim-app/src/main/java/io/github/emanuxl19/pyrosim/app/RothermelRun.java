package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.core.rothermel.ArrivalTime;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.core.rothermel.FireEllipse;
import io.github.emanuxl19.pyrosim.core.rothermel.FuelModel;
import io.github.emanuxl19.pyrosim.core.rothermel.SurfaceFire;
import io.github.emanuxl19.pyrosim.core.rothermel.WindAdjustment;
import io.github.emanuxl19.pyrosim.export.StatePng;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import javax.imageio.ImageIO;

/**
 * O Rothermel acerta a área queimada de Careiro melhor que o autômato? Uso: {@code ./gradlew :pyrosim-app:rothermel}.
 * <p>
 * Em cada mês da comparação regional, a frente anda pelo tempo mínimo de chegada ({@link ArrivalTime}) com a
 * velocidade do Rothermel ({@link SurfaceFire}) de cada célula: combustível pela classe do WorldCover, umidade do
 * morto pela tarde do ERA5, vento do dia a meia chama e a encosta do relevo. A frente anda {@code B} horas por dia, e
 * {@code B} é o único ajuste, escolhido em ago–nov/2023. O autômato das fases 5 a 21 roda ao lado, nos três modos de
 * umidade e com 5 sementes, contra o mesmo AQ1km.
 */
public final class RothermelRun {

    static final List<YearMonth> MONTHS = List.of(
            YearMonth.of(2023, 8), YearMonth.of(2023, 9), YearMonth.of(2023, 10), YearMonth.of(2023, 11),
            YearMonth.of(2024, 9), YearMonth.of(2024, 10), YearMonth.of(2025, 9), YearMonth.of(2025, 10),
            YearMonth.of(2026, 9), YearMonth.of(2026, 10));
    private static final int[][] SPANS = {{0, 4}, {4, 8}, {8, 10}};
    static final double[] BURN_HOURS = {1, 2, 3, 4, 6, 8, 12};
    /** A copa da floresta de terra firme para o fator de vento abrigado: valores típicos, fixados antes das rodadas. */
    static final double FOREST_CANOPY_COVER = 0.8;
    static final double FOREST_CANOPY_HEIGHT_METERS = 25;
    static final double FOREST_CROWN_RATIO = 0.5;
    private static final int SEEDS = 5;
    private static final double FEET = 0.3048;

    /** Que modelo de Anderson vai em cada classe: o de base e as duas sensibilidades. */
    enum Fuels {
        BASE(FuelModel.ANDERSON_8, FuelModel.ANDERSON_1, "floresta 8, capim 1"),
        FOREST_9(FuelModel.ANDERSON_9, FuelModel.ANDERSON_1, "floresta 9, capim 1"),
        GRASS_3(FuelModel.ANDERSON_8, FuelModel.ANDERSON_3, "floresta 8, capim 3");

        final FuelModel forest;
        final FuelModel grass;
        final String label;

        Fuels(FuelModel forest, FuelModel grass, String label) {
            this.forest = forest;
            this.grass = grass;
            this.label = label;
        }
    }

    private RothermelRun() {
    }

    /** O modelo de combustível de uma classe do WorldCover; cidade, água, solo exposto, neve e musgo não têm. */
    static FuelModel fuelOf(int landCoverClass, Fuels fuels) {
        return switch (landCoverClass & 0xFF) {
            case 10, 95 -> fuels.forest;
            case 20 -> FuelModel.ANDERSON_6;
            case 30, 40, 90 -> fuels.grass;
            default -> FuelModel.NONE;
        };
    }

    private static boolean forest(int landCoverClass) {
        int c = landCoverClass & 0xFF;
        return c == 10 || c == 95;
    }

    /** O terreno do Rothermel: combustível, fator de vento, declividade e o que não queima, por célula. */
    static final class Terrain {
        final int width;
        final int height;
        final double cellMeters;
        /** Os modelos que aparecem no terreno, e o de cada célula (índice nesta lista). */
        final List<FuelModel> models;
        final byte[] model;
        final double[] windFactor;
        final double[] slopeTan;
        /** Direção morro acima, em radianos do norte no sentido horário. */
        final double[] upslopeAzimuth;
        final boolean[] blocked;

        private Terrain(int width, int height, double cellMeters, List<FuelModel> models, byte[] model,
                        double[] windFactor, double[] slopeTan, double[] upslopeAzimuth, boolean[] blocked) {
            this.width = width;
            this.height = height;
            this.cellMeters = cellMeters;
            this.models = models;
            this.model = model;
            this.windFactor = windFactor;
            this.slopeTan = slopeTan;
            this.upslopeAzimuth = upslopeAzimuth;
            this.blocked = blocked;
        }
    }

    /**
     * O terreno a partir do relevo e das classes. Bloqueia a barreira do terreno, a célula sem combustível e as de
     * {@code extraBlocked} ({@code null} sem nenhuma). A declividade é a diferença central do relevo (de um lado só na
     * borda); o fator de vento é o abrigado sob a floresta e o aberto no resto.
     */
    static Terrain terrain(Landscape landscape, byte[] classes, Fuels fuels, boolean[] extraBlocked) {
        int width = landscape.width();
        int height = landscape.height();
        double cell = landscape.cellSizeMeters();
        int n = width * height;
        List<FuelModel> models = new ArrayList<>();
        byte[] model = new byte[n];
        double[] windFactor = new double[n];
        double[] slopeTan = new double[n];
        double[] upslope = new double[n];
        boolean[] blocked = new boolean[n];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                FuelModel fuel = fuelOf(classes[i], fuels);
                if (!models.contains(fuel)) {
                    models.add(fuel);
                }
                model[i] = (byte) models.indexOf(fuel);
                blocked[i] = fuel == FuelModel.NONE || landscape.isBarrier(i)
                        || extraBlocked != null && extraBlocked[i];
                double depth = fuel.depthFeet() * FEET;
                windFactor[i] = forest(classes[i]) ? WindAdjustment.factor(FOREST_CANOPY_COVER,
                        FOREST_CANOPY_HEIGHT_METERS, FOREST_CROWN_RATIO, depth) : WindAdjustment.factor(0, 0, 0, depth);
                int x0 = Math.max(x - 1, 0);
                int x1 = Math.min(x + 1, width - 1);
                int y0 = Math.max(y - 1, 0);
                int y1 = Math.min(y + 1, height - 1);
                double east = x1 == x0 ? 0
                        : (landscape.elevation(y * width + x1) - landscape.elevation(y * width + x0)) / ((x1 - x0) * cell);
                double north = y1 == y0 ? 0
                        : (landscape.elevation(y1 * width + x) - landscape.elevation(y0 * width + x)) / ((y1 - y0) * cell);
                slopeTan[i] = Math.hypot(east, north);
                upslope[i] = Math.atan2(east, north);
            }
        }
        return new Terrain(width, height, landscape.cellSizeMeters(), List.copyOf(models), model, windFactor, slopeTan,
                upslope, blocked);
    }

    /**
     * As velocidades de um dia: o leito de cada modelo com a umidade do dia ({@link SurfaceFire.Fuelbed}), e o vento e
     * a encosta de cada célula na primeira vez que a frente passa por ela (guardados em {@code float}).
     */
    static final class DayRates implements ArrivalTime.SpreadRates {
        private final Terrain terrain;
        private final SurfaceFire.Fuelbed[] beds;
        private final double windTwentyFoot;
        private final double windAzimuth;
        private float[] head;
        private float[] headAzimuth;
        private float[] eccentricity;
        private float[] flameLength;
        private boolean[] done;

        DayRates(Terrain terrain, DeadMoisture moisture, Weather wind) {
            this.terrain = terrain;
            this.beds = new SurfaceFire.Fuelbed[terrain.models.size()];
            for (int k = 0; k < beds.length; k++) {
                beds[k] = SurfaceFire.fuelbed(terrain.models.get(k), moisture, 0, 0);
            }
            this.windTwentyFoot = WindAdjustment.tenMeterToTwentyFoot(Math.hypot(wind.windX(), wind.windY()));
            this.windAzimuth = Math.atan2(wind.windX(), wind.windY());
        }

        @Override
        public double rate(int cell, double azimuth) {
            if (terrain.blocked[cell]) {
                return 0;
            }
            compute(cell);
            return head[cell] <= 0 ? 0 : FireEllipse.rateAt(head[cell], headAzimuth[cell], eccentricity[cell], azimuth);
        }

        /** O comprimento de chama (m) do fogo de cabeça na célula, no dia; zero na célula bloqueada. */
        double flameLength(int cell) {
            if (terrain.blocked[cell]) {
                return 0;
            }
            compute(cell);
            return flameLength[cell];
        }

        /** O vento do dia a 20 pés, m/s. */
        double windTwentyFoot() {
            return windTwentyFoot;
        }

        /** Para onde o vento do dia sopra, em radianos do norte no sentido horário. */
        double windAzimuth() {
            return windAzimuth;
        }

        private void compute(int cell) {
            if (done == null) {
                int n = terrain.model.length;
                head = new float[n];
                headAzimuth = new float[n];
                eccentricity = new float[n];
                flameLength = new float[n];
                done = new boolean[n];
            }
            if (!done[cell]) {
                done[cell] = true;
                SurfaceFire.Spread s = beds[terrain.model[cell]].spread(windTwentyFoot * terrain.windFactor[cell],
                        windAzimuth, terrain.slopeTan[cell], terrain.upslopeAzimuth[cell]);
                head[cell] = (float) s.headRate();
                headAzimuth[cell] = (float) s.headAzimuth();
                eccentricity[cell] = (float) s.eccentricity();
                flameLength[cell] = (float) s.flameLength();
            }
        }
    }

    /**
     * O mês, uma temporada para cada número de horas de queima ({@link ArrivalTime.Season}): as velocidades de cada
     * dia saem da umidade e do vento daquele dia, e os focos do dia acendem no começo dele. Devolve as células
     * queimadas de cada temporada, na ordem de {@code burnHours}.
     */
    static boolean[][] simulate(Terrain t, DeadMoisture[] moisture, Weather[] wind, IntFunction<int[]> ignitions,
                                double[] burnHours) {
        ArrivalTime.SpreadRates[] days = new ArrivalTime.SpreadRates[moisture.length];
        int[][] cells = new int[moisture.length][];
        for (int d = 0; d < days.length; d++) {
            days[d] = new DayRates(t, moisture[d], wind[d]);
            cells[d] = ignitions.apply(d);
        }
        boolean[][] burned = new boolean[burnHours.length][];
        for (int k = 0; k < burned.length; k++) {
            burned[k] = new ArrivalTime.Season(t.width, t.height, t.cellMeters, t.blocked, burnHours[k] * 3600, days,
                    d -> cells[d]).burned();
        }
        return burned;
    }

    /** O estado no formato do autômato: queimado em {@link CellState#BURNED}. */
    static byte[] state(boolean[] burned) {
        byte[] state = new byte[burned.length];
        for (int i = 0; i < state.length; i++) {
            state[i] = burned[i] ? CellState.BURNED : CellState.UNBURNED;
        }
        return state;
    }

    /** A umidade do morto de cada dia do mês, pela tarde do ERA5 (Simard), encharcada depois de chuva forte. */
    static DeadMoisture[] moisture(MonthScenario s) {
        DeadMoisture[] m = new DeadMoisture[s.days()];
        for (int d = 0; d < m.length; d++) {
            m[d] = DeadMoisture.afternoon(s.maxTemperature[d], s.minHumidity[d], s.rain[d]);
        }
        return m;
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/rothermel");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        GeoGrid grid = MapArea.CAREIRO.grid;
        List<MonthScenario> base = new ArrayList<>();
        for (YearMonth month : MONTHS) {
            MonthScenario first = base.isEmpty() ? null : base.getFirst();
            base.add(first == null ? MonthScenario.careiro(month)
                    : MonthScenario.load(MapArea.CAREIRO, month, first.landscape, first.landCover));
        }
        Firebreaks roads = Firebreaks.of(grid, base.getFirst().landscape, OsmMap.city(grid, MapArea.MANAUS.grid),
                Firebreaks.Roads.ALL);
        List<MonthScenario> withRoads = base.stream().map(s -> s.withFirebreaks(roads)).toList();
        byte[] classes = base.getFirst().landCover;

        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Rothermel no quadro de Careiro (%d x %d celulas de %.0f m), contra o AQ1km"
                + " (pixel queimado a partir de %.0f%% de celula queimada)", grid.width(), grid.height(),
                grid.cellSizeMeters(), 100 * CalibrationRun.PIXEL_THRESHOLD));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (byte c : classes) {
            counts.merge(fuelOf(c, Fuels.BASE).code() + (forest(c) ? " sob copa" : ""), 1, Integer::sum);
        }
        counts.forEach((code, n) -> report.add(String.format(Locale.ROOT, "  %-12s %6d celulas (%.1f%%)", code, n,
                100.0 * n / classes.length)));
        report.add(String.format(Locale.ROOT, "  copa da floresta: %.0f%% de cobertura, %.0f m, razao de copa %.1f;"
                        + " todas as ruas do OpenStreetMap: %d celulas (c) colaboradores do OpenStreetMap",
                100 * FOREST_CANOPY_COVER, FOREST_CANOPY_HEIGHT_METERS, FOREST_CROWN_RATIO, roads.cells()));

        report.add("");
        report.add("O TEMPO DE CADA MES (Careiro, ERA5) e a velocidade da cabeca no plano, no dia seco medio");
        for (MonthScenario s : base) {
            DeadMoisture[] m = moisture(s);
            int soaked = 0;
            double oneHour = 0;
            double wind = 0;
            for (int d = 0; d < m.length; d++) {
                wind += Math.hypot(s.dailyWind[d].windX(), s.dailyWind[d].windY()) / m.length;
                if (s.rain[d] >= DeadMoisture.SOAKING_RAIN_MM) {
                    soaked++;
                } else {
                    oneHour += m[d].oneHour();
                }
            }
            oneHour /= Math.max(1, m.length - soaked);
            DeadMoisture dry = new DeadMoisture(oneHour, oneHour + 0.01, oneHour + 0.02);
            double twenty = WindAdjustment.tenMeterToTwentyFoot(wind);
            double grass = SurfaceFire.spread(FuelModel.ANDERSON_1, dry, 0, 0,
                    twenty * WindAdjustment.factor(0, 0, 0, FuelModel.ANDERSON_1.depthFeet() * FEET), 0, 0, 0)
                    .headRate();
            double litter = SurfaceFire.spread(FuelModel.ANDERSON_8, dry, 0, 0, twenty * WindAdjustment.factor(
                    FOREST_CANOPY_COVER, FOREST_CANOPY_HEIGHT_METERS, FOREST_CROWN_RATIO,
                    FuelModel.ANDERSON_8.depthFeet() * FEET), 0, 0, 0).headRate();
            report.add(String.format(Locale.ROOT, "  %s: %4.1f focos/dia em media, %2d dias com chuva >= %.0f mm, morto de"
                            + " 1 h a %.1f%% nos outros, vento de 10 m %.1f m/s | capim (1) %.0f m/h, folhico sob copa (8)"
                            + " %.1f m/h", s.month, (double) s.detections.size() / s.days(), soaked, DeadMoisture.SOAKING_RAIN_MM,
                    100 * oneHour, wind, grass * 3600, litter * 3600));
        }
        Files.write(output.resolve("rothermel.txt"), report, StandardCharsets.UTF_8);

        // Rothermel: cada variante, cada mês, todas as horas de queima de uma vez
        Map<String, BurnedAreaComparison[][]> rothermel = new LinkedHashMap<>();
        Map<String, List<MonthScenario>> scenarioOf = new LinkedHashMap<>();
        Map<String, Terrain> terrainOf = new LinkedHashMap<>();
        for (Fuels f : Fuels.values()) {
            scenarioOf.put(f.label + ", sem aceiro", base);
            terrainOf.put(f.label + ", sem aceiro", terrain(base.getFirst().landscape, classes, f, null));
        }
        scenarioOf.put(Fuels.BASE.label + ", todas as ruas", withRoads);
        terrainOf.put(Fuels.BASE.label + ", todas as ruas", terrain(roads.landscape(), classes, Fuels.BASE, null));
        int september = MONTHS.indexOf(YearMonth.of(2026, 9));
        boolean[][] baseSeptember = null;
        for (Map.Entry<String, Terrain> e : terrainOf.entrySet()) {
            BurnedAreaComparison[][] c = new BurnedAreaComparison[MONTHS.size()][];
            List<MonthScenario> scenarios = scenarioOf.get(e.getKey());
            for (int m = 0; m < MONTHS.size(); m++) {
                MonthScenario s = scenarios.get(m);
                boolean[][] burned = simulate(e.getValue(), moisture(s), s.dailyWind, s::detectionCells, BURN_HOURS);
                c[m] = new BurnedAreaComparison[BURN_HOURS.length];
                for (int k = 0; k < BURN_HOURS.length; k++) {
                    c[m][k] = BurnedAreaComparison.compare(grid, state(burned[k]), s.burned,
                            CalibrationRun.PIXEL_THRESHOLD);
                }
                if (m == september && baseSeptember == null) {
                    baseSeptember = burned;
                }
            }
            rothermel.put(e.getKey(), c);
            System.out.printf(Locale.ROOT, "Rothermel %s pronto (%.0f s)%n", e.getKey(), (System.nanoTime() - t0) / 1e9);
        }

        report.add("");
        report.add("CALIBRACAO: IoU somado de ago-nov/2023 para cada B (horas de queima por dia)");
        Map<String, Integer> chosen = new LinkedHashMap<>();
        for (Map.Entry<String, BurnedAreaComparison[][]> e : rothermel.entrySet()) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-32s", e.getKey()));
            int best = 0;
            double bestIou = -1;
            for (int k = 0; k < BURN_HOURS.length; k++) {
                double iou = pooledIou(e.getValue(), SPANS[0], k);
                line.append(String.format(Locale.ROOT, " %2.0f h %.3f |", BURN_HOURS[k], iou));
                if (iou > bestIou) {
                    bestIou = iou;
                    best = k;
                }
            }
            chosen.put(e.getKey(), best);
            line.append(String.format(Locale.ROOT, " escolhido %.0f h", BURN_HOURS[best]));
            report.add(line.toString());
        }
        int baseB = chosen.get(Fuels.BASE.label + ", sem aceiro");

        report.add("");
        report.add("ROTHERMEL: IoU somado | area simulada / observada (ha), 2023 (treino) | 2024-2025 (calmos) |"
                + " 2026 (teste)");
        for (Map.Entry<String, BurnedAreaComparison[][]> e : rothermel.entrySet()) {
            int own = chosen.get(e.getKey());
            for (int k : own == baseB ? new int[] {own} : new int[] {own, baseB}) {
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-32s B %2.0f h %-11s",
                        e.getKey(), BURN_HOURS[k], k == own ? "(escolhido)" : "(da base)"));
                for (int[] span : SPANS) {
                    line.append(String.format(Locale.ROOT, " | %.3f %6.0f / %6.0f", pooledIou(e.getValue(), span, k),
                            hectares(e.getValue(), span, k, true), hectares(e.getValue(), span, k, false)));
                }
                report.add(line.toString());
            }
        }
        Files.write(output.resolve("rothermel.txt"), report, StandardCharsets.UTF_8);

        // o autômato, nos três modos, sem aceiro e com todas as ruas, com 5 sementes
        report.add("");
        report.add("AUTOMATO (fases 5 a 21, p0 da fase), " + SEEDS + " sementes: IoU somado medio (menor a maior) |"
                + " area simulada media (ha)");
        Map<SpreadMode, double[][]> automatonMonthly = new EnumMap<>(SpreadMode.class);
        byte[] automatonSeptember = null;
        for (SpreadMode mode : SpreadMode.values()) {
            for (boolean withRoad : new boolean[] {false, true}) {
                List<MonthScenario> scenarios = withRoad ? withRoads : base;
                BurnedAreaComparison[][] c = new BurnedAreaComparison[MONTHS.size()][SEEDS];
                for (int m = 0; m < MONTHS.size(); m++) {
                    MonthScenario s = scenarios.get(m);
                    for (int k = 0; k < SEEDS; k++) {
                        byte[] state = s.replay(mode.params(), mode.factors(s), SpreadMode.STEPS_PER_DAY,
                                FireDemo.SEED + k);
                        c[m][k] = BurnedAreaComparison.compare(grid, state, s.burned, CalibrationRun.PIXEL_THRESHOLD);
                        if (mode == SpreadMode.CONSTANT && !withRoad && m == september && k == 0) {
                            automatonSeptember = state;
                        }
                    }
                }
                if (!withRoad) {
                    double[][] monthly = new double[MONTHS.size()][2];
                    for (int m = 0; m < MONTHS.size(); m++) {
                        for (int k = 0; k < SEEDS; k++) {
                            monthly[m][0] += c[m][k].iou() / SEEDS;
                            monthly[m][1] += c[m][k].simulatedHectares() / SEEDS;
                        }
                    }
                    automatonMonthly.put(mode, monthly);
                }
                StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-18s %-14s", mode.name()
                        .toLowerCase(Locale.ROOT), withRoad ? "todas as ruas" : "sem aceiro"));
                for (int[] span : SPANS) {
                    double[] iou = new double[SEEDS];
                    double area = 0;
                    for (int k = 0; k < SEEDS; k++) {
                        iou[k] = pooledIou(c, span, k);
                        area += hectares(c, span, k, true) / SEEDS;
                    }
                    line.append(String.format(Locale.ROOT, " | %.3f (%.3f a %.3f) %6.0f", mean(iou), min(iou),
                            max(iou), area));
                }
                report.add(line.toString());
            }
            System.out.printf(Locale.ROOT, "automato %s pronto (%.0f s)%n", mode, (System.nanoTime() - t0) / 1e9);
            Files.write(output.resolve("rothermel.txt"), report, StandardCharsets.UTF_8);
        }

        report.add("");
        report.add(String.format(Locale.ROOT, "MES A MES, sem aceiro: Rothermel de base (B %.0f h) | automato, media das"
                + " %d sementes (IoU e area simulada, ha)", BURN_HOURS[baseB], SEEDS));
        BurnedAreaComparison[][] r = rothermel.get(Fuels.BASE.label + ", sem aceiro");
        for (int m = 0; m < MONTHS.size(); m++) {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %s %5.0f ha observados | Rothermel IoU"
                    + " %.3f %6.0f ha", MONTHS.get(m), r[m][baseB].observedHectares(), r[m][baseB].iou(),
                    r[m][baseB].simulatedHectares()));
            for (SpreadMode mode : SpreadMode.values()) {
                double[] a = automatonMonthly.get(mode)[m];
                line.append(String.format(Locale.ROOT, " | %s IoU %.3f %6.0f ha", mode.name().toLowerCase(Locale.ROOT),
                        a[0], a[1]));
            }
            report.add(line.toString());
        }

        Path rothermelImage = output.resolve("rothermel-2026-09.png");
        Path automatonImage = output.resolve("automato-2026-09.png");
        MonthScenario sep = base.get(september);
        writeComparison(rothermelImage, sep, state(baseSeptember[baseB]));
        writeComparison(automatonImage, sep, automatonSeptember);
        report.add("");
        report.add("set/2026 contra o AQ1km (vermelho: os dois; laranja: so simulado; azul: so observado): "
                + rothermelImage + " (Rothermel de base) e " + automatonImage + " (automato, umidade constante,"
                + " semente " + FireDemo.SEED + ")");
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("rothermel.txt"), report, StandardCharsets.UTF_8);
    }

    /** IoU dos pixels somados nos meses do intervalo, na coluna {@code k} (horas de queima ou semente). */
    static double pooledIou(BurnedAreaComparison[][] c, int[] span, int k) {
        List<BurnedAreaComparison> months = new ArrayList<>();
        for (int m = span[0]; m < span[1]; m++) {
            months.add(c[m][k]);
        }
        return FirebreakRun.pooledIou(months);
    }

    static double hectares(BurnedAreaComparison[][] c, int[] span, int k, boolean simulated) {
        double sum = 0;
        for (int m = span[0]; m < span[1]; m++) {
            sum += simulated ? c[m][k].simulatedHectares() : c[m][k].observedHectares();
        }
        return sum;
    }

    /** PNG em dobro: o terreno, e por cima o queimado nos dois, só na simulação e só no AQ1km. */
    private static void writeComparison(Path file, MonthScenario s, byte[] state) throws IOException {
        writeDoubled(file, comparisonImage(s, state));
    }

    /** O terreno, e por cima o queimado nos dois, só na simulação e só no AQ1km, um pixel por célula, norte em cima. */
    static BufferedImage comparisonImage(MonthScenario s, byte[] state) {
        BufferedImage image = StatePng.render(s.landscape, new byte[state.length]);
        GeoGrid grid = s.grid;
        int width = grid.width();
        int height = grid.height();
        for (int y = 0; y < height; y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < width; x++) {
                byte b = state[y * width + x];
                boolean simulated = b == CellState.BURNED || b == CellState.BURNING;
                boolean observed = s.burned.classAt(latitude, grid.longitudeOf(x)) == 1;
                int color = simulated && observed ? 0xD32F2F : simulated ? 0xFF9800 : observed ? 0x42A5F5 : -1;
                if (color >= 0) {
                    image.setRGB(x, height - 1 - y, color);
                }
            }
        }
        return image;
    }

    /** Grava a imagem em PNG, em dobro (2 pixels por célula). */
    static void writeDoubled(Path file, BufferedImage image) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage doubled = new BufferedImage(width * 2, height * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = doubled.createGraphics();
        g.drawImage(image, 0, 0, width * 2, height * 2, null);
        g.dispose();
        if (!ImageIO.write(doubled, "png", file.toFile())) {
            throw new IOException("nenhum escritor de PNG disponível");
        }
    }

    static double mean(double[] values) {
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.length;
    }

    static double min(double[] values) {
        double m = Double.MAX_VALUE;
        for (double v : values) {
            m = Math.min(m, v);
        }
        return m;
    }

    static double max(double[] values) {
        double m = -Double.MAX_VALUE;
        for (double v : values) {
            m = Math.max(m, v);
        }
        return m;
    }
}
