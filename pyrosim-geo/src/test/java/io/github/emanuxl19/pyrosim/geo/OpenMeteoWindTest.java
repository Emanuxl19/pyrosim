package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Weather;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenMeteoWindTest {

    private static final String JSON = """
            {"latitude":-3.41,"longitude":-59.85,"hourly_units":{"time":"iso8601","wind_speed_10m":"m/s",\
            "wind_direction_10m":"°"},"hourly":{"time":["2023-10-03T00:00","2023-10-03T01:00","2023-10-03T02:00",\
            "2023-10-04T00:00"],"wind_speed_10m":[2.0,4.0,null,1.0],"wind_direction_10m":[0,90,45,180]}}""";

    @Test
    void leAsHorasIgnorandoValoresAusentes() {
        List<OpenMeteoWind.Hour> horas = OpenMeteoWind.parse(JSON);

        assertThat(horas).hasSize(3);
        assertThat(horas.get(0).time()).isEqualTo(LocalDateTime.of(2023, 10, 3, 0, 0));
        assertThat(horas.get(1).speed()).isEqualTo(4.0);
        assertThat(horas.get(1).fromDegrees()).isEqualTo(90.0);
    }

    @Test
    void ventoDoNorteSopraParaOSulEDoLesteParaOOeste() {
        // convenção meteorológica: a direção diz de onde o vento vem
        Weather doNorte = OpenMeteoWind.toward(2.0, 0.0);
        Weather doLeste = OpenMeteoWind.toward(2.0, 90.0);

        assertThat(doNorte.windX()).isCloseTo(0f, within(1e-6f));
        assertThat(doNorte.windY()).isCloseTo(-2f, within(1e-6f));
        assertThat(doLeste.windX()).isCloseTo(-2f, within(1e-6f));
        assertThat(doLeste.windY()).isCloseTo(0f, within(1e-6f));
    }

    @Test
    void mediaVetorialDoPeriodo() {
        List<OpenMeteoWind.Hour> horas = OpenMeteoWind.parse(JSON);

        // 2 m/s do norte e 4 m/s do leste, no dia 3: média (−2, −1); a hora do dia 4 fica fora
        Weather media = OpenMeteoWind.meanToward(horas, LocalDateTime.of(2023, 10, 3, 0, 0),
                LocalDateTime.of(2023, 10, 4, 0, 0));

        assertThat(media.windX()).isCloseTo(-2f, within(1e-5f));
        assertThat(media.windY()).isCloseTo(-1f, within(1e-5f));
    }
}
