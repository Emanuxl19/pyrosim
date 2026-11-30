package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.geo.Downloads;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CancellationException;

/**
 * A fumaça de um mês na janela: o modelo da fase 23 ({@link SmokeRun}, puffs da base) com o campo de cada dia na
 * grade de 16 km do quadrado de 2.000 km ({@link SmokeRun#mapGrid}) e o valor de Manaus de cada dia.
 * <p>
 * O campo do dia é a média das grades das 0, 6, 12 e 18 h UTC; o valor de Manaus é o da fase 23, a média das 24 horas
 * no ponto da cidade. Os dois ficam na unidade do modelo (µg/m³ de uma hora de queima por detecção): o
 * {@link SmokeVeil} passa para µg/m³ de fumaça.
 */
final class SmokeMonth {

    /** As horas UTC das grades de cada dia. */
    static final int[] SNAPSHOT_HOURS = {0, 6, 12, 18};
    /** O "dia" da média do mês, no {@link #field} e no {@link #manaus}. */
    static final int MONTH_MEAN = -1;
    // 2 desde a fase 30 (a queima pelo ciclo do dia): os campos de antes ficam velhos e são refeitos. Entra também na
    // chave do ponto de partida (SmokeCheckpoint): subir aqui invalida o ponto.
    static final int MAGIC = 0x46554D32;

    final YearMonth month;
    /** O último dia com fumaça: o fim do mês, ou o último dia com focos publicados no mês em curso. */
    final LocalDate lastDay;
    final GeoGrid grid;
    private final float[][] fields;
    private final double[] manaus;
    /** A média do mês, feita na primeira vez: o HUD pede a cada quadro. */
    private float[] meanField;

    SmokeMonth(YearMonth month, LocalDate lastDay, GeoGrid grid, float[][] fields, double[] manaus) {
        if (fields.length != manaus.length) {
            throw new IllegalArgumentException("um campo e um valor de Manaus por dia: " + fields.length + " e "
                    + manaus.length);
        }
        this.month = month;
        this.lastDay = lastDay;
        this.grid = grid;
        this.fields = fields;
        this.manaus = manaus;
    }

    /** Quantos dias têm fumaça. */
    int days() {
        return fields.length;
    }

    /** O campo do dia (0 = o primeiro), ou a média do mês com {@link #MONTH_MEAN}; {@code y * largura + x}. */
    float[] field(int day) {
        if (day != MONTH_MEAN) {
            return fields[day];
        }
        if (meanField == null) {
            float[] mean = new float[fields[0].length];
            for (float[] f : fields) {
                for (int i = 0; i < mean.length; i++) {
                    mean[i] += f[i] / fields.length;
                }
            }
            meanField = mean;
        }
        return meanField;
    }

    /** A fumaça do modelo num ponto no dia, bilinear entre os centros das células; fora da grade, zero. */
    double valueAt(int day, double latitude, double longitude) {
        double x = (longitude - grid.longitudeOf(0)) / (grid.longitudeOf(1) - grid.longitudeOf(0));
        double y = (latitude - grid.latitudeOf(0)) / (grid.latitudeOf(1) - grid.latitudeOf(0));
        int width = grid.width();
        int height = grid.height();
        if (x < -0.5 || y < -0.5 || x > width - 0.5 || y > height - 0.5) {
            return 0;
        }
        x = Math.clamp(x, 0, width - 1);
        y = Math.clamp(y, 0, height - 1);
        int x0 = (int) x;
        int y0 = (int) y;
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        double fx = x - x0;
        double fy = y - y0;
        float[] f = field(day);
        double south = f[y0 * width + x0] * (1 - fx) + f[y0 * width + x1] * fx;
        double north = f[y1 * width + x0] * (1 - fx) + f[y1 * width + x1] * fx;
        return south * (1 - fy) + north * fy;
    }

    /** A fumaça do modelo em Manaus no dia, ou a média do mês com {@link #MONTH_MEAN}. */
    double manaus(int day) {
        if (day != MONTH_MEAN) {
            return manaus[day];
        }
        double sum = 0;
        for (double m : manaus) {
            sum += m;
        }
        return sum / manaus.length;
    }

    /**
     * O dia que o véu mostra: o da simulação ("até o dia da simulação"; no fim do mês, o último), o escolhido ("só o
     * dia escolhido") ou a média do mês ("o mês inteiro"). Dia além do último calculado fica no último.
     */
    static int dayToShow(ViewFilter filter, int simulationDay, boolean finished, int days) {
        return switch (filter.mode()) {
            case UNTIL_TODAY -> finished ? days - 1 : Math.min(simulationDay, days - 1);
            case ONE_DAY -> Math.min(filter.day(), days - 1);
            case WHOLE_MONTH -> MONTH_MEAN;
        };
    }

    /** A latitude do centro de cada linha da grade. */
    static double[] latitudes(GeoGrid grid) {
        double[] latitudes = new double[grid.height()];
        for (int y = 0; y < latitudes.length; y++) {
            latitudes[y] = grid.latitudeOf(y);
        }
        return latitudes;
    }

    /** A longitude do centro de cada coluna da grade. */
    static double[] longitudes(GeoGrid grid) {
        double[] longitudes = new double[grid.width()];
        for (int x = 0; x < longitudes.length; x++) {
            longitudes[x] = grid.longitudeOf(x);
        }
        return longitudes;
    }

    /** O mês calculado: os puffs de {@code data} com {@code parameters}, até {@code lastDay}, desde o aquecimento. */
    static SmokeMonth compute(SmokeRun.MonthData data, PuffModel.Parameters parameters, LocalDate lastDay) {
        return compute(data, parameters, lastDay, null, false).month();
    }

    /** O mesmo com a grade puff a puff, como antes da fase 33 ({@code --smoke=exact}, para comparar). */
    static SmokeMonth computeExact(SmokeRun.MonthData data, PuffModel.Parameters parameters, LocalDate lastDay) {
        return compute(data, parameters, lastDay, null, true).month();
    }

    /**
     * O mês calculado e o ponto de partida do dia seguinte (no começo do último dia); {@code resumed} diz se o cálculo
     * partiu do ponto dado.
     */
    record Computed(SmokeMonth month, SmokeCheckpoint checkpoint, boolean resumed) {
    }

    /**
     * O mês calculado a partir de {@code start}, se ele servir: um ponto de antes do último dia, na grade do mapa, com a
     * impressão digital das entradas de {@code data} até a hora dele. Sem ponto que sirva, desde o aquecimento. Os dias
     * antes do ponto vêm dele; o resto sai igual, bit a bit, ao cálculo desde o aquecimento.
     */
    static Computed computeResumable(SmokeRun.MonthData data, PuffModel.Parameters parameters, LocalDate lastDay,
                                     SmokeCheckpoint start) {
        return compute(data, parameters, lastDay, start, false);
    }

    private static Computed compute(SmokeRun.MonthData data, PuffModel.Parameters parameters, LocalDate lastDay,
                                    SmokeCheckpoint start, boolean perPuffGrid) {
        GeoGrid grid = SmokeRun.mapGrid();
        int cells = grid.width() * grid.height();
        int days = data.days();
        int saveHour = (days - 1) * 24;
        boolean resume = start != null && start.hour <= saveHour
                && (start.fields.length == 0 || start.fields[0].length == cells)
                && start.fingerprint.equals(SmokeCheckpoint.fingerprint(data, parameters, start.hour));
        int firstDay = resume ? start.hour / 24 : 0;
        double[] latitudes = latitudes(grid);
        double[] longitudes = longitudes(grid);
        float[][] fields = new float[days][];
        for (int d = 0; d < days; d++) {
            fields[d] = d < firstDay ? start.fields[d].clone() : new float[cells];
        }
        double[] c = new double[cells];
        SmokeRun.Resume[] saved = new SmokeRun.Resume[1];
        SmokeRun.Simulated s = SmokeRun.simulateEachHour(data, parameters, false, (h, model) -> {
            if (Thread.currentThread().isInterrupted()) {
                // a janela trocou de mês: o cálculo deste para aqui
                throw new CancellationException("cálculo da fumaça de " + data.month() + " interrompido");
            }
            int hour = h % 24;
            for (int snapshot : SNAPSHOT_HOURS) {
                if (hour == snapshot) {
                    Arrays.fill(c, 0);
                    if (perPuffGrid) {
                        model.addConcentrationGridPerPuff(latitudes, longitudes, c);
                    } else {
                        model.addConcentrationGrid(latitudes, longitudes, c);
                    }
                    float[] f = fields[h / 24];
                    for (int i = 0; i < f.length; i++) {
                        f[i] += (float) (c[i] * 1e6 / SNAPSHOT_HOURS.length);
                    }
                }
            }
        }, resume ? new SmokeRun.Resume(start.hour, start.state) : null, saveHour, r -> saved[0] = r);
        double[] manaus = s.daily().clone();
        for (int d = 0; d < firstDay; d++) {
            manaus[d] = start.manaus[d];
        }
        int saveDay = saveHour / 24;
        SmokeCheckpoint next = new SmokeCheckpoint(saveHour, saved[0].state(),
                SmokeCheckpoint.fingerprint(data, parameters, saveHour), Arrays.copyOf(fields, saveDay),
                Arrays.copyOf(manaus, saveDay));
        return new Computed(new SmokeMonth(data.month(), lastDay, grid, fields, manaus), next, resume);
    }

    /** De onde vêm os focos e o resto do mês: o INPE, o GFS e o CAMS (ou fontes de mentira, nos testes). */
    interface Sources {
        /** Os focos e o último dia; {@code null} se ainda não há dia com focos publicados no mês. */
        SmokeRun.Detections detections(YearMonth month, LocalDate today) throws IOException;

        /** O vento, o CAMS e os puffs do mês, a partir dos focos. */
        SmokeRun.MonthData data(YearMonth month, SmokeRun.Detections detections) throws IOException;
    }

    private static final Sources ONLINE = new Sources() {
        @Override
        public SmokeRun.Detections detections(YearMonth month, LocalDate today) throws IOException {
            return SmokeRun.loadDetections(month, today);
        }

        @Override
        public SmokeRun.MonthData data(YearMonth month, SmokeRun.Detections detections) throws IOException {
            return SmokeRun.load(month, detections);
        }
    };

    /**
     * O mês da janela, do cache ou calculado (e gravado no cache); {@code null} se ainda não há dia com focos
     * publicados no mês.
     */
    static SmokeMonth load(YearMonth month, LocalDate today) throws IOException {
        return load(month, today, false);
    }

    /** O mesmo; com {@code exact}, calculado como antes da fase 33 (o mês inteiro, a grade puff a puff), para comparar. */
    static SmokeMonth load(YearMonth month, LocalDate today, boolean exact) throws IOException {
        return load(Downloads.cacheRoot().resolve("fumaca"), month, today, exact, ONLINE);
    }

    /**
     * O mês do cache em {@code dir}, ou calculado e gravado nele. Primeiro só os focos, para saber o último dia: com o
     * cache desse dia no disco, o vento e o CAMS nem são lidos. Sem ele, o cálculo parte do ponto guardado
     * ({@link SmokeCheckpoint}), se servir, grava o ponto novo e apaga os caches do mês com outro último dia. Com
     * {@code exact}, o mês inteiro e a grade puff a puff, sem ler nem gravar o ponto.
     */
    static SmokeMonth load(Path dir, YearMonth month, LocalDate today, boolean exact, Sources sources)
            throws IOException {
        // no mês fechado, o cache se acha sem ler os focos (centenas de milhares de linhas do INPE)
        LocalDate known = knownLastDay(month, today);
        SmokeMonth cached = known == null ? null : readIfPresent(cacheFile(dir, month, known), month);
        if (cached != null) {
            return cached;
        }
        SmokeRun.Detections focos = sources.detections(month, today);
        if (focos == null) {
            return null;
        }
        LocalDate last = focos.last();
        Path file = cacheFile(dir, month, last);
        cached = readIfPresent(file, month);
        if (cached != null) {
            return cached;
        }
        SmokeRun.MonthData data = sources.data(month, focos);
        SmokeMonth computed;
        if (exact) {
            computed = computeExact(data, PuffModel.Parameters.DEFAULT, last);
            computed.write(file);
        } else {
            Path point = SmokeCheckpoint.file(dir, month);
            SmokeCheckpoint start = SmokeCheckpoint.read(point, month, SmokeRun.mapGrid());
            Computed c = computeResumable(data, PuffModel.Parameters.DEFAULT, last, start);
            // sem acentos: o console do Windows não usa UTF-8
            System.out.println("fumaca de " + month + ": " + (c.resumed()
                    ? String.format(Locale.ROOT, "partiu do ponto do dia %d (calculou %d de %d dias)",
                    start.hour / 24 + 1, data.days() - start.hour / 24, data.days())
                    : "calculada desde o aquecimento" + (start == null ? " (sem ponto guardado)"
                    : " (o ponto guardado nao serve: as entradas de antes dele mudaram)")));
            computed = c.month();
            computed.write(file);
            try {
                c.checkpoint().write(point, month);
            } catch (IOException e) {
                // o ponto é só um atalho para o dia seguinte: sem ele, o próximo cálculo parte do aquecimento
                System.out.println("sem o ponto da fumaca de " + month + ": " + e.getMessage());
            }
        }
        removeOtherDays(dir, month, file);
        return computed;
    }

    /** Apaga os caches do mês com outro último dia: o mês em curso ganha um por dia. */
    static void removeOtherDays(Path dir, YearMonth month, Path keep) throws IOException {
        String prefix = "fumaca_" + month + "_ate_";
        try (var files = Files.list(dir)) {
            for (Path f : files.toList()) {
                String name = String.valueOf(f.getFileName());
                if (name.startsWith(prefix) && name.endsWith(".bin") && !f.equals(keep)) {
                    Files.deleteIfExists(f);
                }
            }
        }
    }

    /** O último dia com fumaça sem ler os focos: o fim do mês fechado; {@code null} no mês em curso. */
    static LocalDate knownLastDay(YearMonth month, LocalDate today) {
        return month.atEndOfMonth().isBefore(today) ? month.atEndOfMonth() : null;
    }

    /** O cache, se existir e for desta versão da conta; {@code null} se não (cache estragado é refeito). */
    private static SmokeMonth readIfPresent(Path file, YearMonth month) {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return read(file, SmokeRun.mapGrid());
        } catch (IOException e) {
            System.out.println("refazendo a fumaca de " + month + ": " + e.getMessage());
            return null;
        }
    }

    /** O arquivo do cache: o mês e o último dia no nome, para o mês em curso refazer quando sai dia novo. */
    static Path cacheFile(Path dir, YearMonth month, LocalDate lastDay) {
        return dir.resolve(String.format(Locale.ROOT, "fumaca_%s_ate_%02d.bin", month, lastDay.getDayOfMonth()));
    }

    /** Grava no cache (num arquivo temporário, trocado no fim, para uma gravação interrompida não deixar lixo). */
    void write(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporary = Path.of(file + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
            out.writeInt(MAGIC);
            out.writeInt(month.getYear());
            out.writeInt(month.getMonthValue());
            out.writeInt(lastDay.getDayOfMonth());
            out.writeInt(grid.width());
            out.writeInt(grid.height());
            out.writeInt(SNAPSHOT_HOURS.length);
            out.writeInt(days());
            for (double m : manaus) {
                out.writeDouble(m);
            }
            for (float[] f : fields) {
                for (float v : f) {
                    out.writeFloat(v);
                }
            }
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Lê do cache; arquivo de outra grade, de outro número de horas por dia ou estragado é erro. */
    static SmokeMonth read(Path file, GeoGrid grid) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != MAGIC) {
                throw new IOException("não é um cache de fumaça: " + file);
            }
            YearMonth month = YearMonth.of(in.readInt(), in.readInt());
            LocalDate last = month.atDay(in.readInt());
            int width = in.readInt();
            int height = in.readInt();
            if (width != grid.width() || height != grid.height()) {
                throw new IOException("cache de fumaça de outra grade (" + width + " x " + height + "): " + file);
            }
            int snapshots = in.readInt();
            if (snapshots != SNAPSHOT_HOURS.length) {
                throw new IOException("cache de fumaça feito com " + snapshots + " horas por dia, não "
                        + SNAPSHOT_HOURS.length + ": " + file);
            }
            int days = in.readInt();
            double[] manaus = new double[days];
            for (int d = 0; d < days; d++) {
                manaus[d] = in.readDouble();
            }
            float[][] fields = new float[days][width * height];
            for (float[] f : fields) {
                for (int i = 0; i < f.length; i++) {
                    f[i] = in.readFloat();
                }
            }
            return new SmokeMonth(month, last, grid, fields, manaus);
        } catch (java.io.EOFException | java.time.DateTimeException e) {
            throw new IOException("cache de fumaça estragado: " + file, e);
        }
    }
}
