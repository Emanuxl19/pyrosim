package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.CamsPm25;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.PurpleAir;
import io.github.emanuxl19.pyrosim.geo.UpperWind;
import io.github.emanuxl19.pyrosim.geo.WorldCoverPalette;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * A fumaça dos focos do quadrado de 2.000 km até Manaus (fase 23): puffs soltos pelos focos VIIRS, levados pelo vento
 * de 925 e 850 hPa do GFS, e a concentração em Manaus hora a hora. Compara a média do dia com o PM2.5 do CAMS e, com a
 * chave do usuário, dos sensores PurpleAir de Manaus; ajusta o fundo e a escala em 2023 a 2025 e testa em 2026, contra
 * as bases ingênuas dos focos a até 500 km. Mostra de onde veio a fumaça de 23 a 26/11/2026 e grava os mapas.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:smoke}. O relatório sai em {@code results/fumaca/fumaca.txt}.
 */
public final class SmokeRun {

    static final List<YearMonth> MONTHS = months();
    static final int SPIN_UP_DAYS = 10;
    static final double STEP_SECONDS = 1800;
    /** Grade do vento: 11 × 11 pontos de 2°, de 13° S a 7° N e de 70° W a 50° W, cobrindo o quadrado de 2.000 km. */
    static final UpperWind.Lattice LATTICE = new UpperWind.Lattice(-13, -70, 2, 11, 11);
    /** Os focos a até 500 km de Manaus: a base ingênua. */
    static final double NEAR_KM = 500;
    /** Caixa dos sensores PurpleAir de Manaus: uns 28 km para cada lado do centro. */
    static final double SENSOR_BOX_DEGREES = 0.25;

    /**
     * Uma configuração dos puffs. Com {@code windless}, o vento é zero: as mesmas fontes, a mesma difusão e o mesmo
     * decaimento, para isolar o que o vento acrescenta (a ablação pedida na revisão da fase 23).
     */
    record Variant(String label, PuffModel.Parameters parameters, boolean windless) {
        Variant(String label, PuffModel.Parameters parameters) {
            this(label, parameters, false);
        }
    }

    static final List<Variant> VARIANTS = List.of(
            new Variant("base (K 5e4, tau 4 d)", PuffModel.Parameters.DEFAULT),
            new Variant("K 2e4", new PuffModel.Parameters(2000, 2e4, 4 * 86_400, 1500, 10 * 86_400)),
            new Variant("K 1e5", new PuffModel.Parameters(2000, 1e5, 4 * 86_400, 1500, 10 * 86_400)),
            new Variant("tau 2 d", new PuffModel.Parameters(2000, 5e4, 2 * 86_400, 1500, 10 * 86_400)),
            new Variant("tau 8 d", new PuffModel.Parameters(2000, 5e4, 8 * 86_400, 1500, 10 * 86_400)),
            new Variant("base sem vento (ablacao)", PuffModel.Parameters.DEFAULT, true));

    /** Os dias do mapa em novembro de 2026, ao meio-dia UTC (8 h em Manaus). */
    static final int[] MAP_DAYS = {23, 24, 25, 26};

    private SmokeRun() {
    }

    private static List<YearMonth> months() {
        List<YearMonth> months = new ArrayList<>();
        for (int year = 2023; year <= 2026; year++) {
            for (int m = 8; m <= 11; m++) {
                months.add(YearMonth.of(year, m));
            }
        }
        return List.copyOf(months);
    }

    /** O que a simulação de um mês devolve: a média do dia em Manaus e a parte de cada etiqueta, em µg/m³. */
    record Simulated(double[] hourly, double[] daily, double[][] byTag) {
    }

    /** Os dados de um mês, lidos uma vez para todas as configurações. */
    record MonthData(YearMonth month, int days, List<SmokeSources.Release> releases, WindField wind,
                     double[] cams, int[] near, List<FireDetection> detections) {
    }

    public static void main(String[] args) throws IOException {
        Path out = Path.of("results", "fumaca");
        Files.createDirectories(out);
        try (PrintStream report = new PrintStream(Files.newOutputStream(out.resolve("fumaca.txt")), true,
                StandardCharsets.UTF_8)) {
            run(new Tee(report), out);
        }
    }

    /** Escreve no console e no relatório ao mesmo tempo. */
    private record Tee(PrintStream file) {
        void println(String line) {
            System.out.println(line);
            file.println(line);
        }
    }

    private static void run(Tee out, Path dir) throws IOException {
        long start = System.nanoTime();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String key = null;
        try {
            key = PurpleAir.key(System.getenv(), PurpleAir.defaultKeyFile());
        } catch (IOException e) {
            out.println("PurpleAir: " + e.getMessage() + " (comparacao com os sensores pendente)");
        }
        List<PurpleAir.Sensor> sensors = List.of();
        if (key != null) {
            double lat = MapPlaces.MANAUS.latitude();
            double lon = MapPlaces.MANAUS.longitude();
            try {
                sensors = PurpleAir.sensors(key, lat - SENSOR_BOX_DEGREES, lat + SENSOR_BOX_DEGREES,
                        lon - SENSOR_BOX_DEGREES, lon + SENSOR_BOX_DEGREES);
                out.println("PurpleAir: " + sensors.size() + " sensores ao ar livre em Manaus");
            } catch (IOException e) {
                out.println("PurpleAir: a lista de sensores falhou (" + e.getMessage() + "); sigo so com o CAMS");
                key = null;
            }
        }

        List<LocalDate> dates = new ArrayList<>();
        List<Double> cams = new ArrayList<>();
        List<Double> purple = new ArrayList<>();
        List<Integer> near = new ArrayList<>();
        List<Integer> nearPrevious = new ArrayList<>();
        double[][] episode = null;
        List<double[]> maps = new ArrayList<>();
        List<FireDetection> episodeDetections = List.of();
        double[][] simDaily = new double[VARIANTS.size()][];
        List<double[]> simLists = new ArrayList<>();
        for (int v = 0; v < VARIANTS.size(); v++) {
            simLists.add(new double[0]);
        }

        for (YearMonth month : MONTHS) {
            if (month.atDay(1).isAfter(today.minusDays(1))) {
                continue;
            }
            MonthData data = loadBase(month, today);
            if (data == null) {
                out.println(month + ": nenhum dia com focos publicados ainda, fica de fora");
                continue;
            }
            Map<LocalDate, Double> sensorDays = Map.of();
            if (key != null) {
                try {
                    sensorDays = sensorMedian(key, sensors, month, data.days());
                } catch (IOException e) {
                    out.println("PurpleAir: o historico de " + month + " falhou (" + e.getMessage() + ")");
                }
            }
            for (int v = 0; v < VARIANTS.size(); v++) {
                boolean base = v == 0;
                boolean mapped = base && month.equals(YearMonth.of(2026, 11));
                Variant variant = VARIANTS.get(v);
                Simulated s = simulate(data, variant.parameters(), variant.windless(), mapped ? maps : null);
                simLists.set(v, concat(simLists.get(v), s.daily()));
                if (mapped) {
                    episode = s.byTag();
                    episodeDetections = data.detections();
                }
            }
            for (int d = 0; d < data.days(); d++) {
                LocalDate day = month.atDay(d + 1);
                dates.add(day);
                cams.add(data.cams()[d]);
                purple.add(sensorDays.getOrDefault(day, Double.NaN));
                near.add(data.near()[d]);
                nearPrevious.add(d == 0 ? -1 : data.near()[d - 1]);
            }
            out.println(String.format(Locale.ROOT, "%s: %d focos, %d dias, %d pontos de vento (%.0f s)", month,
                    data.releases().size(), data.days(), LATTICE.rows() * LATTICE.columns(),
                    (System.nanoTime() - start) / 1e9));
        }
        for (int v = 0; v < VARIANTS.size(); v++) {
            simDaily[v] = simLists.get(v);
        }

        double[] camsArr = cams.stream().mapToDouble(Double::doubleValue).toArray();
        double[] purpleArr = purple.stream().mapToDouble(Double::doubleValue).toArray();
        double[] nearArr = near.stream().mapToDouble(Integer::doubleValue).toArray();
        double[] nearPrevArr = nearPrevious.stream().mapToDouble(n -> n < 0 ? Double.NaN : n).toArray();
        double[] nearBoth = new double[nearArr.length];
        for (int i = 0; i < nearBoth.length; i++) {
            nearBoth[i] = nearArr[i] + nearPrevArr[i];
        }
        boolean[] train = new boolean[dates.size()];
        for (int i = 0; i < train.length; i++) {
            train[i] = dates.get(i).getYear() <= 2025;
        }

        for (String target : List.of("CAMS", "PurpleAir")) {
            double[] measured = target.equals("CAMS") ? camsArr : purpleArr;
            // a mesma amostra em todas as linhas: sem o 1o dia de cada mês, que não tem o dia anterior
            double[] obs = measured.clone();
            for (int i = 0; i < obs.length; i++) {
                if (Double.isNaN(nearPrevArr[i])) {
                    obs[i] = Double.NaN;
                }
            }
            long trainDays = IntStream.range(0, obs.length).filter(i -> train[i] && !Double.isNaN(obs[i])).count();
            long testDays = IntStream.range(0, obs.length).filter(i -> !train[i] && !Double.isNaN(obs[i])).count();
            out.println("");
            out.println("== Contra o PM2.5 do " + target + " (media do dia; " + trainDays + " dias de treino em"
                    + " 2023-2025, " + testDays + " de teste em 2026, os mesmos em todas as linhas)");
            if (trainDays == 0 || testDays == 0) {
                out.println("sem dados");
                continue;
            }
            out.println("| Preditor | r treino | r teste | erro teste (ug/m3) | fundo | escala |");
            out.println("|---|---:|---:|---:|---:|---:|");
            double[] trainObs = select(obs, train);
            double mean = Arrays.stream(trainObs).filter(x -> !Double.isNaN(x)).average().orElse(Double.NaN);
            out.println(String.format(Locale.ROOT, "| so o fundo (media do treino) | - | - | %.1f | %.1f | - |",
                    rmse(select(obs, not(train)), select(obs, not(train)), new double[] {mean, 0}), mean));
            for (int v = 0; v < VARIANTS.size(); v++) {
                row(out, "puffs, " + VARIANTS.get(v).label(), simDaily[v], obs, train);
            }
            row(out, "focos a ate 500 km no dia", nearArr, obs, train);
            row(out, "focos a ate 500 km no dia anterior", nearPrevArr, obs, train);
            row(out, "focos a ate 500 km, dia e anterior", nearBoth, obs, train);
            if (target.equals("PurpleAir")) {
                row(out, "CAMS", camsArr, obs, train);
            }
            double[] fit = fit(select(simDaily[0], train), trainObs);
            out.println(String.format(Locale.ROOT, "escala da base = %.2f (fator de ajuste efetivo, em horas de"
                    + " queima por deteccao)", fit[1]));
        }

        if (episode != null) {
            origin(out, episode);
            episodeTable(out, dates, simDaily[0], camsArr, purpleArr, nearArr, camsArr, train);
            writeMaps(dir, maps, episodeDetections);
        }
        out.println(String.format(Locale.ROOT, "%ntempo total: %.0f s", (System.nanoTime() - start) / 1e9));
    }

    private static double[] concat(double[] a, double[] b) {
        double[] c = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, c, a.length, b.length);
        return c;
    }

    private static double[] select(double[] values, boolean[] mask) {
        return IntStream.range(0, values.length).filter(i -> mask[i]).mapToDouble(i -> values[i]).toArray();
    }

    private static boolean[] not(boolean[] mask) {
        boolean[] n = new boolean[mask.length];
        for (int i = 0; i < mask.length; i++) {
            n[i] = !mask[i];
        }
        return n;
    }

    private static void row(Tee out, String label, double[] x, double[] obs, boolean[] train) {
        double[] fit = fit(select(x, train), select(obs, train));
        boolean[] test = not(train);
        out.println(String.format(Locale.ROOT, "| %s | %.2f | %.2f | %.1f | %.1f | %.4g |", label,
                pearson(select(x, train), select(obs, train)), pearson(select(x, test), select(obs, test)),
                rmse(select(x, test), select(obs, test), fit), fit[0], fit[1]));
    }

    /**
     * O mês do modelo em uso: o da fase 23 com a queima pelo ciclo do dia (fase 30), o que a previsão, o boletim e a
     * janela usam; {@code null} se ainda não houver dia com focos publicados.
     */
    static MonthData load(YearMonth month, LocalDate today) throws IOException {
        MonthData base = loadBase(month, today);
        return base == null ? null : spread(base);
    }

    /** O mesmo mês com cada puff espalhado pelo ciclo do dia ({@link SmokeSources#diurnal}). */
    static MonthData spread(MonthData base) {
        return new MonthData(base.month(), base.days(), SmokeSources.diurnal(base.releases()), base.wind(),
                base.cams(), base.near(), base.detections());
    }

    /** O mês do modelo em uso a partir dos focos já lidos ({@link #loadDetections}): o vento, o CAMS e os puffs. */
    static MonthData load(YearMonth month, Detections focos) throws IOException {
        return spread(loadBase(month, focos));
    }

    /** Os focos VIIRS do quadrado de 2.000 km no mês e no anterior (o aquecimento), e o último dia com fumaça. */
    record Detections(List<FireDetection> all, LocalDate last) {
    }

    /**
     * Só os focos do mês e do anterior e o último dia ({@link #lastDay}), sem o vento nem o CAMS: com o cache do dia no
     * disco, a janela não precisa do resto (fase 33); {@code null} se ainda não houver dia com focos publicados.
     */
    static Detections loadDetections(YearMonth month, LocalDate today) throws IOException {
        GeoGrid box = RegionalMap.Ring.FAR.grid;
        List<FireDetection> detections = new ArrayList<>();
        for (YearMonth m : List.of(month.minusMonths(1), month)) {
            detections.addAll(InpeFocos.read(InpeFocos.monthlySouthAmerica(m, box), box, InpeFocos.viirs()));
        }
        LocalDate last = lastDay(month, today, detections);
        // mês aberto sem nenhum dia com focos publicados (o dia 2, com o dia 1 ainda a sair): nada a simular
        return last.isBefore(month.atDay(1)) ? null : new Detections(List.copyOf(detections), last);
    }

    /**
     * Lê os focos (com os 10 dias de aquecimento), o vento e o CAMS do mês, com os puffs da fase 23 (1 hora de queima
     * por foco); {@code null} se ainda não houver dia com focos publicados.
     */
    static MonthData loadBase(YearMonth month, LocalDate today) throws IOException {
        Detections focos = loadDetections(month, today);
        return focos == null ? null : loadBase(month, focos);
    }

    /** O mesmo a partir dos focos já lidos. */
    static MonthData loadBase(YearMonth month, Detections focos) throws IOException {
        LocalDate spin = month.atDay(1).minusDays(SPIN_UP_DAYS);
        LocalDate last = focos.last();
        List<FireDetection> detections = new ArrayList<>(focos.all());
        LocalDateTime from = spin.atStartOfDay();
        LocalDateTime to = last.plusDays(1).atStartOfDay();
        detections.removeIf(f -> f.timeUtc().isBefore(from) || !f.timeUtc().isBefore(to));
        LatticeWind wind = UpperWind.load(LATTICE, spin, last);
        CamsPm25.Series series = CamsPm25.load(MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude(),
                month.atDay(1), last);
        int days = last.getDayOfMonth();
        double[] cams = new double[days];
        for (int d = 0; d < days; d++) {
            cams[d] = series.dailyMean(month.atDay(d + 1));
        }
        int[] near = Arrays.copyOf(countsWithin(detections, NEAR_KM, month), days);
        List<FireDetection> inMonth = detections.stream()
                .filter(f -> YearMonth.from(f.timeUtc()).equals(month)).toList();
        return new MonthData(month, days, SmokeSources.of(detections, from), wind, cams, near, inMonth);
    }

    /**
     * O último dia do mês na série: o fim do mês fechado; no mês aberto, ontem, ou antes, o último dia que já tem focos
     * no arquivo do INPE. Um dia sem os focos ainda publicados entraria como dia sem fogo (revisão da fase 23).
     */
    static LocalDate lastDay(YearMonth month, LocalDate today, List<FireDetection> detections) {
        if (month.atEndOfMonth().isBefore(today)) {
            return month.atEndOfMonth();
        }
        LocalDate last = today.minusDays(1);
        LocalDate latest = detections.stream().map(f -> f.timeUtc().toLocalDate())
                .filter(d -> YearMonth.from(d).equals(month)).max(LocalDate::compareTo)
                .orElse(month.atDay(1).minusDays(1));
        return latest.isBefore(last) ? latest : last;
    }

    /**
     * Os puffs do mês: soltos no começo do passo em que caem, andando de meia em meia hora, e a concentração em Manaus
     * no começo de cada hora do mês. Com {@code windless}, o vento é zero. Com {@code maps}, guarda a fumaça na grade
     * do mapa ao meio-dia de cada dia de {@link #MAP_DAYS}.
     */
    static Simulated simulate(MonthData data, PuffModel.Parameters parameters, boolean windless,
                              List<double[]> maps) {
        GeoGrid mapGrid = mapGrid();
        return simulateEachHour(data, parameters, windless, maps == null ? null : (h, model) -> {
            if (h % 24 == 12 && Arrays.stream(MAP_DAYS).anyMatch(d -> d == h / 24 + 1)) {
                maps.add(smokeGrid(model, mapGrid));
            }
        });
    }

    /** O que fazer com os puffs em cada hora cheia do mês (0 = a meia-noite UTC do dia 1), antes dos puffs da hora. */
    interface HourHook {
        void at(int hour, PuffModel model);
    }

    /** O mesmo, chamando {@code hook} (se não for nulo) em cada hora cheia do mês, depois de medir Manaus. */
    static Simulated simulateEachHour(MonthData data, PuffModel.Parameters parameters, boolean windless,
                                      HourHook hook) {
        return simulateEachHour(data, parameters, windless, hook, null, -1, null);
    }

    /**
     * Os puffs no começo de uma hora cheia do mês (0 = a meia-noite UTC do dia 1), antes de medir Manaus e de soltar os
     * puffs daquela hora: o ponto de onde o cálculo pode seguir depois (fase 33).
     */
    record Resume(int hour, PuffModel.State state) {
    }

    /**
     * O mesmo, partindo de {@code from} (se não for nulo) em vez do começo do aquecimento, e entregando a {@code save} os
     * puffs no começo da hora {@code saveHour}. Partindo de um ponto, só os puffs soltos dali em diante entram, e as horas
     * antes dele ficam sem valor (NaN) em Manaus; com as mesmas solturas e o mesmo vento, o resto sai igual, bit a bit, ao
     * cálculo do começo.
     */
    static Simulated simulateEachHour(MonthData data, PuffModel.Parameters parameters, boolean windless,
                                      HourHook hook, Resume from, int saveHour, Consumer<Resume> save) {
        WindField wind = windless ? (lat, lon, t, out) -> {
            out[0] = 0;
            out[1] = 0;
        } : data.wind();
        List<SmokeSources.Release> releases = data.releases();
        PuffModel model;
        int next = 0;
        if (from == null) {
            model = new PuffModel(wind, parameters);
        } else {
            model = PuffModel.resume(wind, parameters, from.state());
            // as solturas antes do ponto já estão nos puffs guardados
            while (next < releases.size() && releases.get(next).seconds() < from.state().time()) {
                next++;
            }
        }
        double spin = SPIN_UP_DAYS * 86_400.0;
        int hours = data.days() * 24;
        double end = spin + hours * 3600.0;
        double[] hourly = new double[hours];
        double[][] tagHourly = new double[hours][SmokeSources.TAGS];
        if (from != null) {
            for (int h = 0; h < Math.min(from.hour(), hours); h++) {
                hourly[h] = Double.NaN;
                Arrays.fill(tagHourly[h], Double.NaN);
            }
        }
        double[] byTag = new double[SmokeSources.TAGS];
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        while (model.time() < end) {
            double t = model.time();
            if (t >= spin && Math.abs((t - spin) % 3600) < 1e-6) {
                int h = (int) Math.round((t - spin) / 3600);
                if (save != null && h == saveHour) {
                    save.accept(new Resume(h, model.state()));
                }
                hourly[h] = model.concentration(lat, lon, byTag) * 1e6;
                for (int k = 0; k < byTag.length; k++) {
                    tagHourly[h][k] = byTag[k] * 1e6;
                }
                if (hook != null) {
                    hook.at(h, model);
                }
            }
            while (next < releases.size() && releases.get(next).seconds() < t + STEP_SECONDS) {
                SmokeSources.Release r = releases.get(next++);
                model.release(r.latitude(), r.longitude(), r.grams(), r.tag());
            }
            model.step(STEP_SECONDS);
        }
        double[] daily = dailyMeans(hourly);
        double[][] tagDaily = new double[data.days()][SmokeSources.TAGS];
        for (int h = 0; h < hours; h++) {
            for (int k = 0; k < SmokeSources.TAGS; k++) {
                tagDaily[h / 24][k] += tagHourly[h][k] / 24;
            }
        }
        return new Simulated(hourly, daily, tagDaily);
    }

    /** A grade do mapa: 125 × 125 células de 16 km no quadrado de 2.000 km. */
    static GeoGrid mapGrid() {
        GeoGrid far = RegionalMap.Ring.FAR.grid;
        return new GeoGrid(far.centerLatitude(), far.centerLongitude(), 125, 125, 16_000f);
    }

    /** A concentração (g/m³) no centro de cada célula da grade, {@code y * largura + x}. */
    static double[] smokeGrid(PuffModel model, GeoGrid grid) {
        double[] c = new double[grid.width() * grid.height()];
        IntStream.range(0, grid.height()).parallel().forEach(y -> {
            for (int x = 0; x < grid.width(); x++) {
                c[y * grid.width() + x] = model.concentration(grid.latitudeOf(y), grid.longitudeOf(x));
            }
        });
        return c;
    }

    /** A média de cada bloco de 24 horas. */
    static double[] dailyMeans(double[] hourly) {
        double[] daily = new double[hourly.length / 24];
        for (int h = 0; h < daily.length * 24; h++) {
            daily[h / 24] += hourly[h];
        }
        for (int d = 0; d < daily.length; d++) {
            daily[d] /= 24;
        }
        return daily;
    }

    /** Quantos focos do mês ficam a até {@code km} de Manaus, por dia (0 = o primeiro). */
    static int[] countsWithin(List<FireDetection> detections, double km, YearMonth month) {
        int[] counts = new int[month.lengthOfMonth()];
        for (FireDetection f : detections) {
            if (YearMonth.from(f.timeUtc()).equals(month) && FarMapRun.distanceKm(f) <= km) {
                counts[f.timeUtc().getDayOfMonth() - 1]++;
            }
        }
        return counts;
    }

    /** A mediana, dia a dia, do PM2.5 corrigido dos sensores que têm dado naquele dia. */
    static Map<LocalDate, Double> sensorMedian(String key, List<PurpleAir.Sensor> sensors, YearMonth month,
                                                       int days) throws IOException {
        Map<LocalDate, List<Double>> values = new TreeMap<>();
        // um sensor que falha não derruba o mês; só falha o mês se todos falharem
        IOException failure = null;
        int ok = 0;
        for (PurpleAir.Sensor s : sensors) {
            try {
                Map<LocalDate, Double> daily = PurpleAir.daily(key, s.index(), month.atDay(1), month.atDay(days));
                daily.forEach((day, v) -> values.computeIfAbsent(day, k -> new ArrayList<>()).add(v));
                ok++;
            } catch (IOException e) {
                failure = e;
            }
        }
        if (ok == 0 && failure != null) {
            throw failure;
        }
        Map<LocalDate, Double> median = new TreeMap<>();
        values.forEach((day, list) -> {
            double[] sorted = list.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            int n = sorted.length;
            median.put(day, n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2);
        });
        return median;
    }

    /** Correlação de Pearson dos pares em que os dois têm valor; NaN com menos de 3 pares ou sem variação. */
    static double pearson(double[] x, double[] y) {
        double sx = 0;
        double sy = 0;
        int n = 0;
        for (int i = 0; i < x.length; i++) {
            if (!Double.isNaN(x[i]) && !Double.isNaN(y[i])) {
                sx += x[i];
                sy += y[i];
                n++;
            }
        }
        if (n < 3) {
            return Double.NaN;
        }
        double mx = sx / n;
        double my = sy / n;
        double cov = 0;
        double vx = 0;
        double vy = 0;
        for (int i = 0; i < x.length; i++) {
            if (!Double.isNaN(x[i]) && !Double.isNaN(y[i])) {
                cov += (x[i] - mx) * (y[i] - my);
                vx += (x[i] - mx) * (x[i] - mx);
                vy += (y[i] - my) * (y[i] - my);
            }
        }
        return vx == 0 || vy == 0 ? Double.NaN : cov / Math.sqrt(vx * vy);
    }

    /** Mínimos quadrados de y = fundo + escala × x nos pares com valor: {@code {fundo, escala}}. */
    static double[] fit(double[] x, double[] y) {
        double sx = 0;
        double sy = 0;
        double sxx = 0;
        double sxy = 0;
        int n = 0;
        for (int i = 0; i < x.length; i++) {
            if (!Double.isNaN(x[i]) && !Double.isNaN(y[i])) {
                sx += x[i];
                sy += y[i];
                sxx += x[i] * x[i];
                sxy += x[i] * y[i];
                n++;
            }
        }
        // sem dois pontos ou com x constante não há reta: numerador e denominador dão zero, e o 0/0 sai como NaN no
        // relatório em vez de um número inventado
        double slope = (n * sxy - sx * sy) / (n * sxx - sx * sx);
        return new double[] {(sy - slope * sx) / n, slope};
    }

    /** Raiz do erro quadrático médio de y contra o ajuste, nos pares com valor. */
    static double rmse(double[] x, double[] y, double[] fit) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < x.length; i++) {
            if (!Double.isNaN(x[i]) && !Double.isNaN(y[i])) {
                double e = y[i] - (fit[0] + fit[1] * x[i]);
                sum += e * e;
                n++;
            }
        }
        return n == 0 ? Double.NaN : Math.sqrt(sum / n);
    }

    /** De onde veio a fumaça simulada em Manaus de 23 a 26/11/2026: a fração por setor e por faixa de distância. */
    private static void origin(Tee out, double[][] byTagDaily) {
        double[] sectors = new double[FociCompass.SECTORS.length];
        double[] bands = new double[FarMapRun.BANDS.length];
        double total = 0;
        for (int day = 22; day <= 25 && day < byTagDaily.length; day++) {
            for (int k = 0; k < SmokeSources.TAGS; k++) {
                double v = byTagDaily[day][k];
                sectors[k / FarMapRun.BANDS.length] += v;
                bands[SmokeSources.band(k)] += v;
                total += v;
            }
        }
        out.println("");
        out.println("== De onde veio a fumaca simulada em Manaus, 23 a 26/11/2026 (base)");
        out.println("| Setor | % |");
        out.println("|---|---:|");
        for (int s = 0; s < sectors.length; s++) {
            out.println(String.format(Locale.ROOT, "| %s | %.1f |", FociCompass.SECTORS[s], 100 * sectors[s] / total));
        }
        out.println("| Distancia | % |");
        out.println("|---|---:|");
        for (int b = 0; b < bands.length; b++) {
            String label = b + 1 < FarMapRun.BANDS.length
                    ? String.format(Locale.ROOT, "%.0f a %.0f km", FarMapRun.BANDS[b], FarMapRun.BANDS[b + 1])
                    : String.format(Locale.ROOT, "mais de %.0f km", FarMapRun.BANDS[b]);
            out.println(String.format(Locale.ROOT, "| %s | %.1f |", label, 100 * bands[b] / total));
        }
    }

    /** Os dias de 15 a 26/11/2026: a fumaça simulada com a escala do treino, o CAMS, os sensores e os focos perto. */
    private static void episodeTable(Tee out, List<LocalDate> dates, double[] sim, double[] cams, double[] purple,
                                     double[] near, double[] obsForFit, boolean[] train) {
        double[] fit = fit(select(sim, train), select(obsForFit, train));
        out.println("");
        out.println("== Novembro de 2026, dia a dia (puffs com o fundo e a escala do treino contra o CAMS)");
        out.println("| Dia | Puffs (ug/m3) | CAMS | PurpleAir | Focos a ate 500 km |");
        out.println("|---|---:|---:|---:|---:|");
        for (int i = 0; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            if (d.getYear() == 2026 && d.getMonthValue() == 11 && d.getDayOfMonth() >= 15) {
                out.println(String.format(Locale.ROOT, "| %s | %.0f | %.0f | %s | %.0f |", d, fit[0] + fit[1] * sim[i],
                        cams[i], Double.isNaN(purple[i]) ? "-" : String.format(Locale.ROOT, "%.0f", purple[i]),
                        near[i]));
            }
        }
    }

    /** Os mapas da fumaça simulada (base) ao meio-dia UTC de cada dia de {@link #MAP_DAYS}, com os focos do dia. */
    private static void writeMaps(Path dir, List<double[]> maps, List<FireDetection> detections) throws IOException {
        RegionalMap far = RegionalMap.load(RegionalMap.Ring.FAR, List.of());
        GeoGrid g = far.grid;
        GeoGrid mg = mapGrid();
        BufferedImage cover = WorldCoverPalette.render(g, far.landCover);
        double max = maps.stream().flatMapToDouble(Arrays::stream).max().orElse(1e-12);
        for (int m = 0; m < maps.size(); m++) {
            int day = MAP_DAYS[m];
            BufferedImage image = new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB);
            Graphics2D gr = image.createGraphics();
            gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gr.drawImage(cover, 0, 0, 1000, 1000, null);
            gr.setColor(new Color(0, 0, 0, 70));
            gr.fillRect(0, 0, 1000, 1000);
            double[] c = maps.get(m);
            double cell = 1000.0 / mg.width();
            for (int y = 0; y < mg.height(); y++) {
                for (int x = 0; x < mg.width(); x++) {
                    double v = c[y * mg.width() + x];
                    if (v <= max * 1e-3) {
                        continue;
                    }
                    // escala logarítmica de 1/1000 do máximo ao máximo
                    double t = Math.log10(v / (max * 1e-3)) / 3;
                    int alpha = (int) (40 + 190 * Math.min(1, t));
                    gr.setColor(new Color(214, 206, 196, alpha));
                    gr.fillRect((int) (x * cell), (int) ((mg.height() - 1 - y) * cell), (int) Math.ceil(cell),
                            (int) Math.ceil(cell));
                }
            }
            gr.setColor(new Color(255, 87, 34, 220));
            for (FireDetection f : detections) {
                if (f.timeUtc().getDayOfMonth() == day) {
                    double px = (f.longitude() - g.west()) / (g.east() - g.west()) * 1000;
                    double py = (g.north() - f.latitude()) / (g.north() - g.south()) * 1000;
                    gr.fillRect((int) px, (int) py, 2, 2);
                }
            }
            int mx = (int) ((MapPlaces.MANAUS.longitude() - g.west()) / (g.east() - g.west()) * 1000);
            int my = (int) ((g.north() - MapPlaces.MANAUS.latitude()) / (g.north() - g.south()) * 1000);
            gr.setColor(Color.WHITE);
            gr.fillOval(mx - 4, my - 4, 8, 8);
            gr.drawString("Manaus", mx + 7, my - 6);
            gr.setColor(new Color(16, 20, 24, 210));
            gr.fillRect(6, 940, 560, 54);
            gr.setColor(Color.WHITE);
            gr.drawString(String.format(Locale.ROOT, "Fumaca simulada em %02d/11/2026, 12 h UTC (puffs, vento GFS"
                    + " 925-850 hPa)", day), 14, 958);
            gr.drawString("Cinza: PM2.5 da fumaca, escala logaritmica (1/1000 do maximo dos 4 mapas ao maximo).", 14,
                    974);
            gr.drawString("Laranja: focos VIIRS do dia. Lado do mapa: 2.000 km.", 14, 990);
            gr.dispose();
            if (!ImageIO.write(image, "png", dir.resolve(String.format(Locale.ROOT, "fumaca-2026-11-%02d.png", day))
                    .toFile())) {
                throw new IOException("nenhum escritor de PNG disponível");
            }
        }
    }
}
