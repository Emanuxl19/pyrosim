package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class UpperWindTest {

    // grade de 1 linha por 2 colunas (o ponto oeste e o leste), 3 horas; o Open-Meteo devolve um objeto por ponto
    private static final String DOIS_PONTOS = """
            [{"latitude":-3.0,"longitude":-60.0,"hourly_units":{"time":"iso8601"},"hourly":{"time":["2026-11-24T00:00","2026-11-24T01:00","2026-11-24T02:00"],\
            "wind_speed_850hPa":[10.0,10.0,null],"wind_direction_850hPa":[90.0,90.0,null],\
            "wind_speed_925hPa":[6.0,6.0,null],"wind_direction_925hPa":[90.0,90.0,null]}},\
            {"latitude":-3.0,"longitude":-58.0,"hourly_units":{"time":"iso8601"},"hourly":{"time":["2026-11-24T00:00","2026-11-24T01:00","2026-11-24T02:00"],\
            "wind_speed_850hPa":[null,4.0,4.0],"wind_direction_850hPa":[null,0.0,0.0],\
            "wind_speed_925hPa":[null,2.0,2.0],"wind_direction_925hPa":[null,0.0,0.0]}}]
            """;

    private final UpperWind.Lattice grade = new UpperWind.Lattice(-3, -60, 2, 1, 2);

    @Test
    void ventoDeOndeVemViraOVetorParaOndeSopraNaMediaDasDuasCamadas() {
        var wind = UpperWind.parse(DOIS_PONTOS, grade);
        double[] out = new double[2];

        // vento de leste (90°) a 10 e 6 m/s: sopra para oeste, a 8 m/s na média
        wind.at(-3, -60, 0, out);
        assertThat(out[0]).isCloseTo(-8, within(1e-5));
        assertThat(out[1]).isCloseTo(0, within(1e-5));
        // vento de norte (0°) a 4 e 2 m/s: sopra para sul, a 3 m/s
        wind.at(-3, -58, 3600, out);
        assertThat(out[0]).isCloseTo(0, within(1e-5));
        assertThat(out[1]).isCloseTo(-3, within(1e-5));
        assertThat(wind.instants()).isEqualTo(3);
    }

    @Test
    void horaSemDadoRepeteAVizinhaMaisPerto() {
        var wind = UpperWind.parse(DOIS_PONTOS, grade);
        double[] out = new double[2];

        wind.at(-3, -60, 2 * 3600, out);
        assertThat(out[0]).as("a última hora repete a anterior").isCloseTo(-8, within(1e-5));
        wind.at(-3, -58, 0, out);
        assertThat(out[1]).as("a primeira hora copia a seguinte").isCloseTo(-3, within(1e-5));
    }

    @Test
    void pontoSemNenhumaHoraOuForaDeOrdemERecusado() {
        String vazio = DOIS_PONTOS.replace("[10.0,10.0,null]", "[null,null,null]")
                .replace("[6.0,6.0,null]", "[null,null,null]");
        assertThatThrownBy(() -> UpperWind.parse(vazio, grade)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("-3").hasMessageContaining("-60");
        assertThatThrownBy(() -> UpperWind.parse(DOIS_PONTOS, new UpperWind.Lattice(-3, -60, 2, 1, 3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3");
    }

    @Test
    void pedidoListaOsPontosDoSulParaONorteEDoOesteParaOLeste() {
        var g = new UpperWind.Lattice(-12, -69, 2, 2, 3);

        String url = UpperWind.url(g, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 25));

        assertThat(url).contains("latitude=-12.00,-12.00,-12.00,-10.00,-10.00,-10.00")
                .contains("longitude=-69.00,-67.00,-65.00,-69.00,-67.00,-65.00")
                .contains("start_date=2026-11-01").contains("end_date=2026-11-25")
                .contains("models=gfs025").contains("wind_direction_925hPa").contains("timezone=GMT");
        assertThat(g.latitude(1)).isEqualTo(-10);
        assertThat(g.longitude(2)).isEqualTo(-65);
    }
}
