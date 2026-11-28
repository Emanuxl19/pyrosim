package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * O vento em que a fumaça viaja: a média das camadas de 925 e 850 hPa (uns 0,8 e 1,5 km de altura) do GFS 0,25°, hora
 * a hora, numa grade regular de pontos, pelo histórico de previsões da Open-Meteo. O ERA5 da Open-Meteo não tem níveis
 * de pressão, e o ECMWF IFS desse histórico só começa em 2024; o GFS cobre de 2023 até hoje.
 */
public final class UpperWind {

    private static final String URL = "https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=%s"
            + "&longitude=%s&start_date=%s&end_date=%s&hourly=wind_speed_850hPa,wind_direction_850hPa,"
            + "wind_speed_925hPa,wind_direction_925hPa&wind_speed_unit=ms&timezone=GMT&models=gfs025";
    private static final String[] LEVELS = {"850hPa", "925hPa"};

    /** Grade de pontos: a linha 0 no sul, a coluna 0 no oeste, o mesmo passo nas duas direções. */
    public record Lattice(double south, double west, double stepDegrees, int rows, int columns) {

        public double latitude(int row) {
            return south + row * stepDegrees;
        }

        public double longitude(int column) {
            return west + column * stepDegrees;
        }

        int points() {
            return rows * columns;
        }
    }

    private UpperWind() {
    }

    /** O pedido de todos os pontos da grade, do sul para o norte e do oeste para o leste, num período. */
    static String url(Lattice lattice, LocalDate start, LocalDate end) {
        String[] coordinates = coordinates(lattice);
        return String.format(Locale.ROOT, URL, coordinates[0], coordinates[1], start, end);
    }

    /** As latitudes e as longitudes dos pontos, separadas por vírgula, na ordem da resposta. */
    static String[] coordinates(Lattice lattice) {
        StringJoiner lats = new StringJoiner(",");
        StringJoiner lons = new StringJoiner(",");
        for (int r = 0; r < lattice.rows(); r++) {
            for (int c = 0; c < lattice.columns(); c++) {
                lats.add(String.format(Locale.ROOT, "%.2f", lattice.latitude(r)));
                lons.add(String.format(Locale.ROOT, "%.2f", lattice.longitude(c)));
            }
        }
        return new String[] {lats.toString(), lons.toString()};
    }

    /**
     * Baixa (uma vez) o vento do período e monta o campo; o instante 0 é a meia-noite UTC de {@code start}. Um pedido
     * de 100 pontos e 31 dias tem uns 3 MB e leva uns 15 s.
     */
    public static LatticeWind load(Lattice lattice, LocalDate start, LocalDate end) throws IOException {
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(String.format(Locale.ROOT,
                "vento-gfs_%.2f_%.2f_%.2f_%dx%d_%s_%s.json", lattice.south(), lattice.west(), lattice.stepDegrees(),
                lattice.rows(), lattice.columns(), start, end));
        Downloads.fetchIfMissing(URI.create(url(lattice, start, end)), file);
        return parse(Files.readString(file, StandardCharsets.UTF_8), lattice);
    }

    /** Monta o campo a partir da resposta: um objeto por ponto, na ordem do {@link #url}. */
    static LatticeWind parse(String json, Lattice lattice) {
        return parse(json, lattice, LEVELS);
    }

    /**
     * O mesmo com outras variáveis: o campo é a média de {@code wind_speed_<nível>} e {@code wind_direction_<nível>}
     * dos níveis com dado em cada hora ("850hPa", "100m_previous_day2"...).
     */
    static LatticeWind parse(String json, Lattice lattice, String[] levelNames) {
        List<String> points = OpenMeteoJson.locations(json);
        if (points.size() != lattice.points()) {
            throw new IllegalArgumentException("a resposta tem " + points.size() + " pontos, e a grade pede "
                    + lattice.points());
        }
        int hours = OpenMeteoJson.array(points.get(0), "hourly", "time").size();
        float[][] east = new float[hours][lattice.points()];
        float[][] north = new float[hours][lattice.points()];
        for (int p = 0; p < points.size(); p++) {
            double[] e = new double[hours];
            double[] n = new double[hours];
            int[] levels = new int[hours];
            for (String level : levelNames) {
                List<String> speed = OpenMeteoJson.array(points.get(p), "hourly", "wind_speed_" + level);
                List<String> from = OpenMeteoJson.array(points.get(p), "hourly", "wind_direction_" + level);
                for (int h = 0; h < hours; h++) {
                    if (speed.get(h).equals("null") || from.get(h).equals("null")) {
                        continue;
                    }
                    double s = Double.parseDouble(speed.get(h));
                    double rad = Math.toRadians(Double.parseDouble(from.get(h)));
                    // de onde vem → para onde sopra
                    e[h] += -s * Math.sin(rad);
                    n[h] += -s * Math.cos(rad);
                    levels[h]++;
                }
            }
            boolean[] valid = new boolean[hours];
            for (int h = 0; h < hours; h++) {
                // a média das camadas com dado naquela hora
                if (levels[h] > 0) {
                    e[h] /= levels[h];
                    n[h] /= levels[h];
                    valid[h] = true;
                }
            }
            fill(e, n, valid, lattice, p);
            for (int h = 0; h < hours; h++) {
                east[h][p] = (float) e[h];
                north[h][p] = (float) n[h];
            }
        }
        return new LatticeWind(lattice.south(), lattice.west(), lattice.stepDegrees(), lattice.rows(),
                lattice.columns(), 3600, east, north);
    }

    /** Hora sem dado repete a hora válida mais perto (a anterior, no empate). */
    private static void fill(double[] e, double[] n, boolean[] valid, Lattice lattice, int point) {
        int hours = valid.length;
        int[] nearest = new int[hours];
        int last = -1;
        for (int h = 0; h < hours; h++) {
            if (valid[h]) {
                last = h;
            }
            nearest[h] = last;
        }
        if (last < 0) {
            throw new IllegalArgumentException(String.format(Locale.ROOT, "o ponto %.2f, %.2f não tem nenhuma hora "
                    + "de vento", lattice.latitude(point / lattice.columns()), lattice.longitude(point % lattice.columns())));
        }
        int next = -1;
        for (int h = hours - 1; h >= 0; h--) {
            if (valid[h]) {
                next = h;
            }
            int before = nearest[h];
            int source = before < 0 ? next : next < 0 || h - before <= next - h ? before : next;
            if (source != h) {
                e[h] = e[source];
                n[h] = n[source];
            }
        }
    }
}
