package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForecastWindTest {

    // grade de 1 x 2 pontos, 2 horas; a 100 m: o analisado de leste (90°) e o previsto 1, 2 e 3 dias antes de norte,
    // de oeste e de sul, com velocidades 1, 2 e 3 m/s
    private static final String PONTO = """
            {"latitude":-3.0,"longitude":%s,"hourly_units":{"time":"iso8601"},"hourly":{"time":["2024-09-10T00:00","2024-09-10T01:00"],\
            "wind_speed_100m":[4.0,4.0],"wind_direction_100m":[90.0,90.0],\
            "wind_speed_100m_previous_day1":[1.0,1.0],"wind_direction_100m_previous_day1":[0.0,0.0],\
            "wind_speed_100m_previous_day2":[2.0,2.0],"wind_direction_100m_previous_day2":[270.0,270.0],\
            "wind_speed_100m_previous_day3":[3.0,%s],"wind_direction_100m_previous_day3":[180.0,%s]}}""";

    private static final String PREVISOES = "[" + PONTO.formatted("-60.0", "3.0", "180.0") + ","
            + PONTO.formatted("-58.0", "3.0", "180.0") + "]";

    private final UpperWind.Lattice grade = new UpperWind.Lattice(-3, -60, 2, 1, 2);

    @Test
    void oVentoPrevistoKDiasAntesSaiDaVariavelPreviousDayK() {
        LatticeWind[] ventos = ForecastWind.parsePreviousRuns(PREVISOES, grade);
        double[] out = new double[2];

        assertThat(ventos).hasSize(4);
        // o analisado: de leste, sopra para oeste
        ventos[0].at(-3, -60, 0, out);
        assertThat(out[0]).isCloseTo(-4, within(1e-5));
        // previsto 1 dia antes: de norte, sopra para sul a 1 m/s
        ventos[1].at(-3, -60, 0, out);
        assertThat(out[1]).isCloseTo(-1, within(1e-5));
        // 2 dias antes: de oeste, sopra para leste a 2 m/s
        ventos[2].at(-3, -58, 3600, out);
        assertThat(out[0]).isCloseTo(2, within(1e-5));
        // 3 dias antes: de sul, sopra para norte a 3 m/s
        ventos[3].at(-3, -60, 0, out);
        assertThat(out[1]).isCloseTo(3, within(1e-5));
    }

    @Test
    void horaSemPrevisaoRepeteAVizinhaEPontoSemNenhumaERecusado() {
        String umaHora = "[" + PONTO.formatted("-60.0", "null", "null") + "," + PONTO.formatted("-58.0", "3.0", "180.0")
                + "]";
        double[] out = new double[2];
        ForecastWind.parsePreviousRuns(umaHora, grade)[3].at(-3, -60, 3600, out);
        assertThat(out[1]).isCloseTo(3, within(1e-5));

        String nenhuma = umaHora.replaceFirst("\"wind_speed_100m_previous_day3\":\\[3.0,null]",
                "\"wind_speed_100m_previous_day3\":[null,null]");
        assertThatThrownBy(() -> ForecastWind.parsePreviousRuns(nenhuma, grade))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void oPedidoDasPrevisoesAntigasTrazOs4VentosA100mDoGfs() {
        String url = ForecastWind.previousRunsUrl(grade, LocalDate.of(2024, 8, 22), LocalDate.of(2024, 9, 30));

        assertThat(url).startsWith("https://previous-runs-api.open-meteo.com/v1/forecast?")
                .contains("latitude=-3.00,-3.00").contains("longitude=-60.00,-58.00")
                .contains("start_date=2024-08-22").contains("end_date=2024-09-30")
                .contains("wind_speed_100m,wind_direction_100m,")
                .contains("wind_speed_100m_previous_day3,wind_direction_100m_previous_day3")
                .contains("models=gfs_seamless").contains("wind_speed_unit=ms").contains("timezone=GMT");
    }

    @Test
    void oPedidoAoVivoTrazOs4DiasDe925E850hPa() {
        String url = ForecastWind.liveUrl(grade);

        assertThat(url).startsWith("https://api.open-meteo.com/v1/gfs?")
                .contains("latitude=-3.00,-3.00").contains("longitude=-60.00,-58.00")
                .contains("wind_speed_850hPa,wind_direction_850hPa,wind_speed_925hPa,wind_direction_925hPa")
                .contains("forecast_days=4").contains("past_days=2").contains("wind_speed_unit=ms")
                .contains("timezone=GMT");
    }

    @Test
    void asPrevisoesSaemDoCacheSemRede(@TempDir Path pasta) throws Exception {
        String anterior = System.getProperty("pyrosim.cache");
        System.setProperty("pyrosim.cache", pasta.toString());
        try {
            Path openmeteo = Files.createDirectories(pasta.resolve("openmeteo"));
            Files.writeString(openmeteo.resolve(
                    "vento-previsto-100m_-3.00_-60.00_2.00_1x2_2024-09-10_2024-09-10.json"), PREVISOES);
            String aoVivo = PREVISOES.replace("wind_speed_100m_previous_day1", "wind_speed_850hPa")
                    .replace("wind_direction_100m_previous_day1", "wind_direction_850hPa")
                    .replace("wind_speed_100m_previous_day2", "wind_speed_925hPa")
                    .replace("wind_direction_100m_previous_day2", "wind_direction_925hPa");
            Files.writeString(openmeteo.resolve(
                    "vento-previsto-gfs_-3.00_-60.00_2.00_1x2_2026-11-28.json"), aoVivo);

            LatticeWind[] antigas = ForecastWind.previousRuns(grade, LocalDate.of(2024, 9, 10),
                    LocalDate.of(2024, 9, 10));
            LatticeWind vivo = ForecastWind.live(grade, LocalDate.of(2026, 11, 28));

            double[] out = new double[2];
            antigas[2].at(-3, -60, 0, out);
            assertThat(out[0]).isCloseTo(2, within(1e-5));
            // ao vivo: a média de 850 hPa (de norte, 1 m/s) e 925 hPa (de oeste, 2 m/s)
            vivo.at(-3, -60, 0, out);
            assertThat(out[0]).isCloseTo(1, within(1e-5));
            assertThat(out[1]).isCloseTo(-0.5, within(1e-5));
        } finally {
            if (anterior == null) {
                System.clearProperty("pyrosim.cache");
            } else {
                System.setProperty("pyrosim.cache", anterior);
            }
        }
    }

    @Test
    void aPrevisaoAoVivoComecaDoisDiasAntesDeHoje() {
        // os focos do INPE podem chegar um dia atrasados: o galho pode começar antes da meia-noite de hoje
        assertThat(ForecastWind.liveStart(LocalDate.of(2026, 11, 28))).isEqualTo(LocalDate.of(2026, 11, 26));
    }
}
