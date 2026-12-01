package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.Weather;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Vento histórico a 10 m do Open-Meteo (reanálise ERA5, aberto e sem chave), hora a hora, em UTC.
 * <p>
 * A direção vem na convenção meteorológica, de onde o vento vem; o simulador usa para onde ele sopra
 * ({@link Weather}). {@link #toward} faz a conversão.
 */
public final class OpenMeteoWind {

    /** Uma hora de vento: velocidade em m/s e direção de onde vem, em graus a partir do norte, no sentido horário. */
    public record Hour(LocalDateTime time, double speed, double fromDegrees) {
    }

    private static final String URL = "https://archive-api.open-meteo.com/v1/archive?latitude=%.4f&longitude=%.4f"
            + "&start_date=%s&end_date=%s&hourly=wind_speed_10m,wind_direction_10m&wind_speed_unit=ms&timezone=GMT";

    private OpenMeteoWind() {
    }

    /** Baixa (uma vez) o vento horário do período e devolve as horas com dado. */
    public static List<Hour> hourly(double latitude, double longitude, LocalDate start, LocalDate end)
            throws IOException {
        String url = String.format(Locale.ROOT, URL, latitude, longitude, start, end);
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(OpenMeteoJson.cacheName("vento", latitude,
                longitude, start, end, LocalDate.now(java.time.ZoneOffset.UTC)));
        Downloads.fetchIfMissing(URI.create(url), file);
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** Lê o JSON do Open-Meteo sem biblioteca: só os três vetores horários interessam. */
    static List<Hour> parse(String json) {
        List<String> times = OpenMeteoJson.array(json, "hourly", "time");
        List<String> speeds = OpenMeteoJson.array(json, "hourly", "wind_speed_10m");
        List<String> directions = OpenMeteoJson.array(json, "hourly", "wind_direction_10m");
        List<Hour> hours = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) {
            String speed = speeds.get(i);
            String direction = directions.get(i);
            if (!speed.equals("null") && !direction.equals("null")) {
                hours.add(new Hour(LocalDateTime.parse(times.get(i)),
                        Double.parseDouble(speed), Double.parseDouble(direction)));
            }
        }
        return hours;
    }

    /** Converte velocidade e direção meteorológica (de onde vem) no vetor do simulador (para onde sopra). */
    public static Weather toward(double speed, double fromDegrees) {
        double rad = Math.toRadians(fromDegrees);
        return new Weather((float) (-speed * Math.sin(rad)), (float) (-speed * Math.cos(rad)));
    }

    /** Média vetorial das horas em [início, fim): ventos opostos se anulam, como no efeito sobre o fogo. */
    public static Weather meanToward(List<Hour> hours, LocalDateTime start, LocalDateTime end) {
        double x = 0;
        double y = 0;
        int n = 0;
        for (Hour h : hours) {
            if (!h.time().isBefore(start) && h.time().isBefore(end)) {
                Weather w = toward(h.speed(), h.fromDegrees());
                x += w.windX();
                y += w.windY();
                n++;
            }
        }
        if (n == 0) {
            throw new IllegalArgumentException("nenhuma hora de vento entre " + start + " e " + end);
        }
        return new Weather((float) (x / n), (float) (y / n));
    }

    /**
     * A média vetorial ({@link #meanToward}) de cada um dos {@code days} dias a partir de {@code first}, só com as horas
     * UTC em [{@code fromHour}, {@code toHour}); {@code 0, 24} é o dia inteiro.
     */
    public static Weather[] dailyMeans(List<Hour> hours, LocalDate first, int days, int fromHour, int toHour) {
        Weather[] means = new Weather[days];
        for (int d = 0; d < days; d++) {
            LocalDateTime day = first.plusDays(d).atStartOfDay();
            means[d] = meanToward(hours, day.plusHours(fromHour), day.plusHours(toHour));
        }
        return means;
    }

    /**
     * A média das velocidades (m/s) de cada dia nas horas UTC em [{@code fromHour}, {@code toHour}), sem a direção:
     * ventos opostos não se anulam.
     */
    public static double[] dailyMeanSpeeds(List<Hour> hours, LocalDate first, int days, int fromHour, int toHour) {
        double[] means = new double[days];
        for (int d = 0; d < days; d++) {
            LocalDateTime start = first.plusDays(d).atStartOfDay().plusHours(fromHour);
            LocalDateTime end = first.plusDays(d).atStartOfDay().plusHours(toHour);
            double sum = 0;
            int n = 0;
            for (Hour h : hours) {
                if (!h.time().isBefore(start) && h.time().isBefore(end)) {
                    sum += h.speed();
                    n++;
                }
            }
            if (n == 0) {
                throw new IllegalArgumentException("nenhuma hora de vento entre " + start + " e " + end);
            }
            means[d] = sum / n;
        }
        return means;
    }
}
