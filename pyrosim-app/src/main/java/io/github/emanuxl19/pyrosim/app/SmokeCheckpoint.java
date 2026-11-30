package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.geo.BinaryCache;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.YearMonth;
import java.util.HexFormat;
import java.util.Locale;

/**
 * O ponto de partida da fumaça do mês (fase 33): os puffs vivos no começo do último dia calculado, a impressão digital
 * das entradas até ali e os campos e Manaus dos dias de antes. No dia seguinte, o cálculo parte daqui e anda só o último
 * dia e o dia novo, em vez de refazer o mês desde o aquecimento; se a impressão digital das entradas novas não bater, o
 * mês é refeito do zero.
 */
final class SmokeCheckpoint {

    private static final String KIND = "fumaca-ponto";
    private static final int VERSION = 1;

    /** A hora do mês (0 = a meia-noite UTC do dia 1) em que os puffs foram guardados: sempre o começo de um dia. */
    final int hour;
    final PuffModel.State state;
    /** O SHA-256 das entradas até a hora ({@link #fingerprint}). */
    final String fingerprint;
    /** Os campos dos dias antes de {@code hour / 24}, na grade de {@link SmokeRun#mapGrid}. */
    final float[][] fields;
    /** Manaus nos dias antes de {@code hour / 24}. */
    final double[] manaus;

    SmokeCheckpoint(int hour, PuffModel.State state, String fingerprint, float[][] fields, double[] manaus) {
        if (hour < 0 || hour % 24 != 0 || fields.length != hour / 24 || manaus.length != hour / 24) {
            throw new IllegalArgumentException("ponto na hora " + hour + " com " + fields.length + " campos e "
                    + manaus.length + " valores de Manaus");
        }
        this.hour = hour;
        this.state = state;
        this.fingerprint = fingerprint;
        this.fields = fields;
        this.manaus = manaus;
    }

    /** O arquivo do ponto de um mês: um só, trocado a cada cálculo. */
    static Path file(Path dir, YearMonth month) {
        return dir.resolve("fumaca_" + month + "_ponto.bin");
    }

    /**
     * O SHA-256 do que decide os puffs na hora {@code hour}: os parâmetros, o passo, cada puff solto antes dela (instante,
     * posição, massa e etiqueta; a massa já traz a mediana do FRP dos focos sem FRP) e o vento em cada ponto da grade de
     * {@link SmokeRun#LATTICE}, de hora em hora, até ela.
     */
    static String fingerprint(SmokeRun.MonthData data, PuffModel.Parameters parameters, int hour) {
        double instant = SmokeRun.SPIN_UP_DAYS * 86_400.0 + hour * 3600.0;
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("a JVM não tem SHA-256", e);
        }
        try (DataOutputStream out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),
                digest))) {
            out.writeInt(VERSION);
            out.writeUTF(data.month().toString());
            out.writeInt(hour);
            out.writeDouble(parameters.sigma0Meters());
            out.writeDouble(parameters.diffusivity());
            out.writeDouble(parameters.lifetimeSeconds());
            out.writeDouble(parameters.mixingHeightMeters());
            out.writeDouble(parameters.maxAgeSeconds());
            out.writeDouble(SmokeRun.STEP_SECONDS);
            out.writeInt(SmokeRun.SPIN_UP_DAYS);
            for (SmokeSources.Release r : data.releases()) {
                if (r.seconds() < instant) {
                    out.writeDouble(r.seconds());
                    out.writeDouble(r.latitude());
                    out.writeDouble(r.longitude());
                    out.writeDouble(r.grams());
                    out.writeInt(r.tag());
                }
            }
            double[] wind = new double[2];
            int lastHour = (int) Math.ceil(instant / 3600);
            for (int k = 0; k <= lastHour; k++) {
                for (int row = 0; row < SmokeRun.LATTICE.rows(); row++) {
                    for (int column = 0; column < SmokeRun.LATTICE.columns(); column++) {
                        data.wind().at(SmokeRun.LATTICE.latitude(row), SmokeRun.LATTICE.longitude(column), k * 3600.0,
                                wind);
                        out.writeDouble(wind[0]);
                        out.writeDouble(wind[1]);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    // a versão da conta do mês entra na chave: quem muda a conta e sobe o MAGIC do SmokeMonth invalida também o ponto
    private static String key(YearMonth month, GeoGrid grid, int monthVersion) {
        return String.format(Locale.ROOT, "v%d|mes %08x|%s|%dx%d|%.4f|%.4f|%.0f", VERSION, monthVersion, month,
                grid.width(), grid.height(), grid.centerLatitude(), grid.centerLongitude(), grid.cellSizeMeters());
    }

    /** Grava o ponto (num temporário, trocado no fim). */
    void write(Path file, YearMonth month) throws IOException {
        write(file, month, SmokeMonth.MAGIC);
    }

    /** Grava o ponto com a versão da conta do mês {@code monthVersion}; outra que não a de hoje, só nos testes. */
    void write(Path file, YearMonth month, int monthVersion) throws IOException {
        GeoGrid grid = SmokeRun.mapGrid();
        int cells = grid.width() * grid.height();
        float[] flat = new float[fields.length * cells];
        for (int d = 0; d < fields.length; d++) {
            System.arraycopy(fields[d], 0, flat, d * cells, cells);
        }
        BinaryCache.write(file, KIND, key(month, grid, monthVersion), new BinaryCache.Sections()
                .put("hora", new int[] {hour})
                .put("impressao", new String[] {fingerprint})
                .put("tempo", new double[] {state.time()})
                .put("latitude", state.latitudes())
                .put("longitude", state.longitudes())
                .put("massa", state.initialMasses())
                .put("idade", state.ages())
                .put("etiqueta", state.tags())
                .put("campos", flat)
                .put("manaus", manaus));
    }

    /** O ponto do mês na grade, se o arquivo existe e está inteiro; {@code null} se não (o mês é refeito do zero). */
    static SmokeCheckpoint read(Path file, YearMonth month, GeoGrid grid) {
        BinaryCache.Sections s = BinaryCache.read(file, KIND, key(month, grid, SmokeMonth.MAGIC));
        if (s == null) {
            return null;
        }
        try {
            int hour = s.ints("hora")[0];
            int cells = grid.width() * grid.height();
            float[] flat = s.floats("campos");
            double[] manaus = s.doubles("manaus");
            double time = s.doubles("tempo")[0];
            // os puffs guardados no começo da hora: o instante do modelo conta desde o começo do aquecimento
            double expected = SmokeRun.SPIN_UP_DAYS * 86_400.0 + hour * 3600.0;
            if (hour < 0 || hour % 24 != 0 || flat.length != hour / 24 * cells || manaus.length != hour / 24
                    || Math.abs(time - expected) > 1e-6) {
                return null;
            }
            float[][] fields = new float[hour / 24][];
            for (int d = 0; d < fields.length; d++) {
                fields[d] = java.util.Arrays.copyOfRange(flat, d * cells, (d + 1) * cells);
            }
            PuffModel.State state = new PuffModel.State(time, s.doubles("latitude"),
                    s.doubles("longitude"), s.doubles("massa"), s.doubles("idade"), s.ints("etiqueta"));
            return new SmokeCheckpoint(hour, state, s.strings("impressao")[0], fields, manaus);
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            return null;
        }
    }
}
