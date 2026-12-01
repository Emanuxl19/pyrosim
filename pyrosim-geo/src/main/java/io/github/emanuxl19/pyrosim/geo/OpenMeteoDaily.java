package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tempo diário do Open-Meteo (reanálise ERA5), em UTC: o que define a umidade do combustível na hora mais quente.
 */
public final class OpenMeteoDaily {

    /**
     * @param maxTemperature        temperatura máxima a 2 m, em °C
     * @param minHumidity           umidade relativa mínima a 2 m, em %
     * @param precipitationMillimeters chuva acumulada no dia, em mm
     */
    public record Day(LocalDate date, double maxTemperature, double minHumidity, double precipitationMillimeters) {
    }

    private static final String URL = "https://archive-api.open-meteo.com/v1/archive?latitude=%.4f&longitude=%.4f"
            + "&start_date=%s&end_date=%s&daily=temperature_2m_max,relative_humidity_2m_min,precipitation_sum"
            + "&timezone=GMT";

    private OpenMeteoDaily() {
    }

    /** Quantos dias o ERA5 pode levar para ficar completo; um período mais recente é baixado de novo a cada dia. */
    public static final int RECENT_DAYS = 10;

    /** Baixa (uma vez; um período recente, uma vez por dia) os dias do período e devolve os que têm todos os valores. */
    public static List<Day> daily(double latitude, double longitude, LocalDate start, LocalDate end) throws IOException {
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(OpenMeteoJson.cacheName("diario", latitude,
                longitude, start, end, LocalDate.now(ZoneOffset.UTC)));
        Downloads.fetchIfMissing(URI.create(String.format(Locale.ROOT, URL, latitude, longitude, start, end)), file);
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    static List<Day> parse(String json) {
        List<String> dates = OpenMeteoJson.array(json, "daily", "time");
        List<String> temperatures = OpenMeteoJson.array(json, "daily", "temperature_2m_max");
        List<String> humidities = OpenMeteoJson.array(json, "daily", "relative_humidity_2m_min");
        List<String> rains = OpenMeteoJson.array(json, "daily", "precipitation_sum");
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            if (!temperatures.get(i).equals("null") && !humidities.get(i).equals("null") && !rains.get(i).equals("null")) {
                days.add(new Day(LocalDate.parse(dates.get(i)), Double.parseDouble(temperatures.get(i)),
                        Double.parseDouble(humidities.get(i)), Double.parseDouble(rains.get(i))));
            }
        }
        return days;
    }
}
