package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Weather;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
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

    /** Dois dias: de madrugada, 4 m/s do oeste; das 16 h às 21 h UTC, 3 m/s do leste; nas outras horas, calmaria. */
    private static List<OpenMeteoWind.Hour> doisDias() {
        List<OpenMeteoWind.Hour> horas = new ArrayList<>();
        for (int d = 0; d < 2; d++) {
            for (int h = 0; h < 24; h++) {
                LocalDateTime t = LocalDateTime.of(2023, 10, 3 + d, h, 0);
                if (h < 6) {
                    horas.add(new OpenMeteoWind.Hour(t, 2.5 + d * 0.5, 270));
                } else if (h >= 16 && h < 22) {
                    horas.add(new OpenMeteoWind.Hour(t, 3.0 - d, 90));
                } else {
                    horas.add(new OpenMeteoWind.Hour(t, 0, 0));
                }
            }
        }
        return horas;
    }

    @Test
    void mediaDeCadaDiaSoComAsHorasDaJanela() {
        Weather[] tarde = OpenMeteoWind.dailyMeans(doisDias(), LocalDate.of(2023, 10, 3), 2, 16, 22);

        // só as horas das 16 h às 21 h: 3 m/s do leste no dia 3, 2 m/s no dia 4; a madrugada fica fora
        assertThat(tarde).hasSize(2);
        assertThat(tarde[0].windX()).isCloseTo(-3f, within(1e-5f));
        assertThat(tarde[0].windY()).isCloseTo(0f, within(1e-5f));
        assertThat(tarde[1].windX()).isCloseTo(-2f, within(1e-5f));
    }

    @Test
    void ventosOpostosSeAnulamNaJanelaDoDia() {
        Weather[] dia = OpenMeteoWind.dailyMeans(doisDias(), LocalDate.of(2023, 10, 3), 2, 0, 24);

        // dia 3: 6 h de 2,5 m/s do oeste (+15) e 6 h de 3 m/s do leste (−18) em 24 h: −3/24 = −0,125 m/s
        assertThat(dia[0].windX()).isCloseTo(-0.125f, within(1e-5f));
        // dia 4: 6 h de 3 m/s do oeste (+18) e 6 h de 2 m/s do leste (−12): +6/24 = +0,25 m/s
        assertThat(dia[1].windX()).isCloseTo(0.25f, within(1e-5f));
    }

    @Test
    void aHoraFinalDaJanelaFicaFora() {
        List<OpenMeteoWind.Hour> horas = List.of(
                new OpenMeteoWind.Hour(LocalDateTime.of(2023, 10, 3, 15, 0), 9, 0),
                new OpenMeteoWind.Hour(LocalDateTime.of(2023, 10, 3, 16, 0), 2, 90),
                new OpenMeteoWind.Hour(LocalDateTime.of(2023, 10, 3, 21, 0), 4, 90),
                new OpenMeteoWind.Hour(LocalDateTime.of(2023, 10, 3, 22, 0), 9, 180));

        Weather[] tarde = OpenMeteoWind.dailyMeans(horas, LocalDate.of(2023, 10, 3), 1, 16, 22);

        assertThat(tarde[0].windX()).isCloseTo(-3f, within(1e-5f));
        assertThat(tarde[0].windY()).isCloseTo(0f, within(1e-5f));
    }

    @Test
    void diaSemHoraNaJanelaEErro() {
        List<OpenMeteoWind.Hour> horas = List.of(new OpenMeteoWind.Hour(LocalDateTime.of(2023, 10, 3, 10, 0), 2, 90));

        assertThatThrownBy(() -> OpenMeteoWind.dailyMeans(horas,
                LocalDate.of(2023, 10, 3), 1, 16, 22)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OpenMeteoWind.dailyMeanSpeeds(horas,
                LocalDate.of(2023, 10, 3), 1, 16, 22)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mediaDasVelocidadesNaoSeAnula() {
        double[] dia = OpenMeteoWind.dailyMeanSpeeds(doisDias(), LocalDate.of(2023, 10, 3), 2, 0, 24);
        double[] tarde = OpenMeteoWind.dailyMeanSpeeds(doisDias(), LocalDate.of(2023, 10, 3), 2, 16, 22);

        // dia 3: (6 × 2,5 + 6 × 3) / 24 = 1,375 m/s, mesmo com os ventos opostos
        assertThat(dia[0]).isCloseTo(1.375, within(1e-9));
        assertThat(dia[1]).isCloseTo((6 * 3.0 + 6 * 2.0) / 24, within(1e-9));
        assertThat(tarde).containsExactly(3.0, 2.0);
    }
}
