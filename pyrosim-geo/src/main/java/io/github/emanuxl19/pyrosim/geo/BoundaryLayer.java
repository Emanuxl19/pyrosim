package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * A altura da camada limite num ponto, hora a hora em UTC, da reanálise ERA5 pelo Open-Meteo (aberto e sem chave): a
 * espessura da camada de ar em que a fumaça perto do chão se mistura.
 */
public final class BoundaryLayer {

    /** Uma hora: a altura da camada limite em metros. */
    public record Hour(LocalDateTime time, double meters) {
    }

    private static final String URL = "https://archive-api.open-meteo.com/v1/archive?latitude=%.4f&longitude=%.4f"
            + "&start_date=%s&end_date=%s&hourly=boundary_layer_height&timezone=GMT";

    private BoundaryLayer() {
    }

    static String url(double latitude, double longitude, LocalDate start, LocalDate end) {
        return String.format(Locale.ROOT, URL, latitude, longitude, start, end);
    }

    static Path cacheFile(double latitude, double longitude, LocalDate start, LocalDate end) {
        return Downloads.cacheRoot().resolve("openmeteo").resolve(String.format(Locale.ROOT,
                "camada-limite_%.4f_%.4f_%s_%s.json", latitude, longitude, start, end));
    }

    /** Baixa (uma vez) as horas do período e devolve as que têm valor. */
    public static List<Hour> hourly(double latitude, double longitude, LocalDate start, LocalDate end)
            throws IOException {
        Path file = cacheFile(latitude, longitude, start, end);
        Downloads.fetchIfMissing(URI.create(url(latitude, longitude, start, end)), file);
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    static List<Hour> parse(String json) {
        List<String> times = OpenMeteoJson.array(json, "hourly", "time");
        List<String> heights = OpenMeteoJson.array(json, "hourly", "boundary_layer_height");
        List<Hour> hours = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) {
            if (!heights.get(i).equals("null")) {
                hours.add(new Hour(LocalDateTime.parse(times.get(i)), Double.parseDouble(heights.get(i))));
            }
        }
        return hours;
    }

    /** O máximo de cada um dos {@code days} dias UTC a partir de {@code first}; NaN no dia sem hora com valor. */
    public static double[] dailyMax(List<Hour> hours, LocalDate first, int days) {
        double[] max = new double[days];
        Arrays.fill(max, Double.NaN);
        for (Hour h : hours) {
            long d = h.time().toLocalDate().toEpochDay() - first.toEpochDay();
            if (d >= 0 && d < days) {
                int i = (int) d;
                max[i] = Double.isNaN(max[i]) ? h.meters() : Math.max(max[i], h.meters());
            }
        }
        return max;
    }
}
