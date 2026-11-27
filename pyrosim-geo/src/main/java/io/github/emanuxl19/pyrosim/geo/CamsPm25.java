package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * PM2.5 do CAMS (Copernicus Atmosphere Monitoring Service) num ponto, hora a hora, pela API de qualidade do ar da
 * Open-Meteo. É modelo, não medição: assimila a espessura óptica dos aerossóis vista por satélite e usa as emissões
 * do fogo calculadas pelo FRP, mas em Manaus deu 55 e 54 µg/m³ de média do dia em 24 e 25/11/2026, e 39 em 26/11,
 * quando os sensores da rede SELVA marcaram mais de 250.
 */
public final class CamsPm25 {

    private static final String URL = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f"
            + "&longitude=%.4f&hourly=pm2_5&start_date=%s&end_date=%s&timezone=GMT";

    /** A série horária, em UTC; NaN onde o CAMS não tem valor. */
    public record Series(List<LocalDateTime> hours, double[] hourly) {

        public Series {
            hours = List.copyOf(hours);
            hourly = hourly.clone();
        }

        @Override
        public double[] hourly() {
            return hourly.clone();
        }

        /** Média das horas com valor no dia UTC; NaN sem nenhuma. */
        public double dailyMean(LocalDate day) {
            double sum = 0;
            int n = 0;
            for (int i = 0; i < hours.size(); i++) {
                if (hours.get(i).toLocalDate().equals(day) && !Double.isNaN(hourly[i])) {
                    sum += hourly[i];
                    n++;
                }
            }
            return n == 0 ? Double.NaN : sum / n;
        }
    }

    private CamsPm25() {
    }

    static String url(double latitude, double longitude, LocalDate start, LocalDate end) {
        return String.format(Locale.ROOT, URL, latitude, longitude, start, end);
    }

    /** Baixa (uma vez) a série do período no ponto. */
    public static Series load(double latitude, double longitude, LocalDate start, LocalDate end) throws IOException {
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(String.format(Locale.ROOT,
                "cams-pm25_%.4f_%.4f_%s_%s.json", latitude, longitude, start, end));
        Downloads.fetchIfMissing(URI.create(url(latitude, longitude, start, end)), file);
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    static Series parse(String json) {
        List<String> times = OpenMeteoJson.array(json, "hourly", "time");
        List<String> values = OpenMeteoJson.array(json, "hourly", "pm2_5");
        double[] hourly = new double[times.size()];
        for (int i = 0; i < hourly.length; i++) {
            hourly[i] = values.get(i).equals("null") ? Double.NaN : Double.parseDouble(values.get(i));
        }
        return new Series(times.stream().map(LocalDateTime::parse).toList(), hourly);
    }
}
