package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;

/**
 * O vento previsto na grade da fumaça ({@link UpperWind.Lattice}), da Open-Meteo, aberto e sem chave.
 * <ul>
 *   <li><b>Previsões antigas</b> (Previous Runs API, desde janeiro de 2024): o GFS a 100 m, o da previsão do próprio
 *   dia e os previstos 1, 2 e 3 dias antes de cada hora ({@code previous_day1} a {@code previous_day3}). Os níveis de
 *   925 e 850 hPa não têm previsão antiga.</li>
 *   <li><b>Previsão ao vivo</b> (API do GFS): 925 e 850 hPa, como o {@link UpperWind}, nos 4 dias a partir da
 *   meia-noite UTC de dois dias antes de hoje.</li>
 * </ul>
 */
public final class ForecastWind {

    /** Até quantos dias antes da hora prevista. */
    public static final int LEADS = 3;
    private static final String PREVIOUS_URL = "https://previous-runs-api.open-meteo.com/v1/forecast?latitude=%s"
            + "&longitude=%s&start_date=%s&end_date=%s&hourly=%s&models=gfs_seamless&wind_speed_unit=ms&timezone=GMT";
    private static final String LIVE_URL = "https://api.open-meteo.com/v1/gfs?latitude=%s&longitude=%s&hourly="
            + "wind_speed_850hPa,wind_direction_850hPa,wind_speed_925hPa,wind_direction_925hPa&forecast_days=4"
            + "&past_days=" + "%d&wind_speed_unit=ms&timezone=GMT";
    /** A previsão ao vivo começa uns dias antes de hoje: os focos do INPE podem chegar um dia atrasados. */
    private static final int LIVE_PAST_DAYS = 2;
    private static final String[] LIVE_LEVELS = {"850hPa", "925hPa"};

    private ForecastWind() {
    }

    /** O nível a 100 m da previsão emitida {@code daysBefore} dias antes; 0 é a do próprio dia. */
    private static String level(int daysBefore) {
        return daysBefore == 0 ? "100m" : "100m_previous_day" + daysBefore;
    }

    /** O pedido das previsões antigas a 100 m de todos os pontos da grade no período. */
    static String previousRunsUrl(UpperWind.Lattice lattice, LocalDate start, LocalDate end) {
        StringBuilder variables = new StringBuilder();
        for (int k = 0; k <= LEADS; k++) {
            if (k > 0) {
                variables.append(',');
            }
            variables.append("wind_speed_").append(level(k)).append(",wind_direction_").append(level(k));
        }
        String[] coordinates = UpperWind.coordinates(lattice);
        return String.format(Locale.ROOT, PREVIOUS_URL, coordinates[0], coordinates[1], start, end, variables);
    }

    /** O pedido da previsão ao vivo em 925 e 850 hPa de todos os pontos da grade. */
    static String liveUrl(UpperWind.Lattice lattice) {
        String[] coordinates = UpperWind.coordinates(lattice);
        return String.format(Locale.ROOT, LIVE_URL, coordinates[0], coordinates[1], LIVE_PAST_DAYS);
    }

    /** O dia em cuja meia-noite UTC a previsão ao vivo começa (o instante 0 do campo). */
    public static LocalDate liveStart(LocalDate today) {
        return today.minusDays(LIVE_PAST_DAYS);
    }

    /** Os 4 campos da resposta: [0] o da previsão do próprio dia, [k] o previsto k dias antes de cada hora. */
    static LatticeWind[] parsePreviousRuns(String json, UpperWind.Lattice lattice) {
        LatticeWind[] winds = new LatticeWind[LEADS + 1];
        for (int k = 0; k <= LEADS; k++) {
            winds[k] = UpperWind.parse(json, lattice, new String[] {level(k)});
        }
        return winds;
    }

    /**
     * Baixa (uma vez) as previsões antigas do período e monta os 4 campos; o instante 0 é a meia-noite UTC de
     * {@code start}.
     */
    public static LatticeWind[] previousRuns(UpperWind.Lattice lattice, LocalDate start, LocalDate end)
            throws IOException {
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(String.format(Locale.ROOT,
                "vento-previsto-100m_%.2f_%.2f_%.2f_%dx%d_%s_%s.json", lattice.south(), lattice.west(),
                lattice.stepDegrees(), lattice.rows(), lattice.columns(), start, end));
        Downloads.fetchIfMissing(URI.create(previousRunsUrl(lattice, start, end)), file);
        return parsePreviousRuns(Files.readString(file, StandardCharsets.UTF_8), lattice);
    }

    /**
     * A previsão ao vivo em 925 e 850 hPa; o instante 0 é a meia-noite UTC de {@link #liveStart}. Guardada por dia,
     * para não baixar de novo no mesmo dia.
     */
    public static LatticeWind live(UpperWind.Lattice lattice, LocalDate today) throws IOException {
        Path file = Downloads.cacheRoot().resolve("openmeteo").resolve(String.format(Locale.ROOT,
                "vento-previsto-gfs_%.2f_%.2f_%.2f_%dx%d_%s.json", lattice.south(), lattice.west(),
                lattice.stepDegrees(), lattice.rows(), lattice.columns(), today));
        Downloads.fetchIfMissing(URI.create(liveUrl(lattice)), file);
        return UpperWind.parse(Files.readString(file, StandardCharsets.UTF_8), lattice, LIVE_LEVELS);
    }
}
