package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoundaryLayerTest {

    private static final String JSON = """
            {"latitude":-3.1,"longitude":-60.0,"hourly_units":{"time":"iso8601","boundary_layer_height":"m"},
            "hourly":{"time":["2026-11-20T00:00","2026-11-20T18:00","2026-11-20T23:00","2026-11-21T00:00",
            "2026-11-21T19:00","2026-11-22T00:00"],
            "boundary_layer_height":[335.00,1800.50,null,210.00,2090.00,null]}}
            """;

    @Test
    void leAsHorasSemAsNulas() {
        List<BoundaryLayer.Hour> horas = BoundaryLayer.parse(JSON);

        assertThat(horas).containsExactly(
                new BoundaryLayer.Hour(LocalDateTime.of(2026, 11, 20, 0, 0), 335),
                new BoundaryLayer.Hour(LocalDateTime.of(2026, 11, 20, 18, 0), 1800.5),
                new BoundaryLayer.Hour(LocalDateTime.of(2026, 11, 21, 0, 0), 210),
                new BoundaryLayer.Hour(LocalDateTime.of(2026, 11, 21, 19, 0), 2090));
    }

    @Test
    void oMaximoDeCadaDiaUtcENaNSemHora() {
        double[] maximo = BoundaryLayer.dailyMax(BoundaryLayer.parse(JSON), LocalDate.of(2026, 11, 20), 3);

        assertThat(maximo[0]).isEqualTo(1800.5);
        assertThat(maximo[1]).isEqualTo(2090);
        assertThat(maximo[2]).as("22/11 só tem hora nula").isNaN();
    }

    @Test
    void oEnderecoPedeOEra5HoraAHoraEmUtc() {
        String url = BoundaryLayer.url(-3.119, -60.022, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));

        assertThat(url).startsWith("https://archive-api.open-meteo.com/v1/archive?")
                .contains("latitude=-3.1190", "longitude=-60.0220", "start_date=2026-08-01", "end_date=2026-08-31",
                        "hourly=boundary_layer_height", "timezone=GMT");
    }

    @Test
    void comOArquivoNoCacheNaoVaiARede(@TempDir Path pasta) throws IOException {
        String antes = System.getProperty("pyrosim.cache");
        System.setProperty("pyrosim.cache", pasta.toString());
        try {
            LocalDate inicio = LocalDate.of(2026, 11, 20);
            LocalDate fim = LocalDate.of(2026, 11, 22);
            Path arquivo = BoundaryLayer.cacheFile(-3.119, -60.022, inicio, fim);
            Files.createDirectories(arquivo.getParent());
            Files.writeString(arquivo, JSON, StandardCharsets.UTF_8);

            assertThat(BoundaryLayer.hourly(-3.119, -60.022, inicio, fim)).hasSize(4);
        } finally {
            if (antes == null) {
                System.clearProperty("pyrosim.cache");
            } else {
                System.setProperty("pyrosim.cache", antes);
            }
        }
    }
}
