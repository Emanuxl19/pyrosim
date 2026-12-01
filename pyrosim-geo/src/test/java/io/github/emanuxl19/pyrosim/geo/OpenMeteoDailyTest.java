package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenMeteoDailyTest {

    private static final String JSON = """
            {"latitude":-3.41,"daily_units":{"time":"iso8601","temperature_2m_max":"°C"},"daily":{"time":["2026-09-01",\
            "2026-09-02","2026-09-03"],"temperature_2m_max":[34.1,35.0,null],"relative_humidity_2m_min":[38,35,60],\
            "precipitation_sum":[0.0,0.2,12.5]}}""";

    @Test
    void leOsDiasIgnorandoOsQueTemValorAusente() {
        List<OpenMeteoDaily.Day> dias = OpenMeteoDaily.parse(JSON);

        assertThat(dias).hasSize(2);
        assertThat(dias.get(0)).isEqualTo(new OpenMeteoDaily.Day(LocalDate.of(2026, 9, 1), 34.1, 38, 0.0));
        assertThat(dias.get(1).precipitationMillimeters()).isEqualTo(0.2);
    }

    @Test
    void periodoRecenteLevaODiaDeHojeNoNomeDoCacheEOAntigoNao() {
        LocalDate inicio = LocalDate.of(2026, 11, 1);
        LocalDate fim = LocalDate.of(2026, 11, 30);

        // o ERA5 chega com dias de atraso: o período recente é baixado de novo a cada dia, até ficar completo
        // o v2 deixa de lado os arquivos de antes da fase 35, que podem ter guardado um período incompleto com o nome fixo
        assertThat(OpenMeteoJson.cacheName("diario", -3.2, -59.94, inicio, fim, LocalDate.of(2026, 12, 1)))
                .isEqualTo("diario_v2_-3.2000_-59.9400_2026-11-01_2026-11-30_em_2026-12-01.json");
        assertThat(OpenMeteoJson.cacheName("diario", -3.2, -59.94, inicio, fim, LocalDate.of(2026, 12, 20)))
                .isEqualTo("diario_v2_-3.2000_-59.9400_2026-11-01_2026-11-30.json");
    }
}
