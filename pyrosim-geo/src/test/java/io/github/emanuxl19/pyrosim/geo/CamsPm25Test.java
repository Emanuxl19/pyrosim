package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CamsPm25Test {

    @Test
    void mediaDoDiaIgnoraAsHorasSemDado() {
        String json = """
                {"latitude":-3.1,"longitude":-60.0,"hourly_units":{"time":"iso8601","pm2_5":"μg/m³"},"hourly":{\
                "time":["2026-11-24T22:00","2026-11-24T23:00","2026-11-25T00:00","2026-11-25T01:00","2026-11-26T00:00"],\
                "pm2_5":[40.0,60.0,null,30.0,null]}}
                """;

        var series = CamsPm25.parse(json);

        assertThat(series.hours()).hasSize(5);
        assertThat(series.hourly()[2]).isNaN();
        assertThat(series.dailyMean(LocalDate.of(2026, 11, 24))).isCloseTo(50, within(1e-9));
        assertThat(series.dailyMean(LocalDate.of(2026, 11, 25))).isCloseTo(30, within(1e-9));
        assertThat(series.dailyMean(LocalDate.of(2026, 11, 26))).as("dia sem dado").isNaN();
        assertThat(series.dailyMean(LocalDate.of(2026, 11, 27))).as("dia fora da série").isNaN();
    }

    @Test
    void enderecoPedeOPm25DoPontoEmUtc() {
        String url = CamsPm25.url(-3.119, -60.022, LocalDate.of(2023, 8, 1), LocalDate.of(2023, 8, 31));

        assertThat(url).startsWith("https://air-quality-api.open-meteo.com/v1/air-quality?")
                .contains("latitude=-3.1190").contains("longitude=-60.0220").contains("hourly=pm2_5")
                .contains("start_date=2023-08-01").contains("end_date=2023-08-31").contains("timezone=GMT");
    }
}
