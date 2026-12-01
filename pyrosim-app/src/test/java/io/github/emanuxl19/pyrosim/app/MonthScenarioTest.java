package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoWind;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MonthScenarioTest {

    private static OpenMeteoDaily.Day dia(int dia) {
        return new OpenMeteoDaily.Day(LocalDate.of(2026, 11, dia), 33, 50, 0);
    }

    @Test
    void mesCorrenteVaiAteOUltimoDiaSeguidoDoEra5() {
        LocalDate primeiro = LocalDate.of(2026, 11, 1);

        // o ERA5 tem de 1 a 21; o 22 em diante ainda não saiu
        assertThat(MonthScenario.contiguousDays(List.of(dia(1), dia(2), dia(3)), primeiro)).isEqualTo(3);
        // um buraco no meio corta ali: o replay precisa de dias seguidos
        assertThat(MonthScenario.contiguousDays(List.of(dia(1), dia(2), dia(4)), primeiro)).isEqualTo(2);
        assertThat(MonthScenario.contiguousDays(List.of(dia(2)), primeiro)).isZero();
        assertThat(MonthScenario.contiguousDays(List.of(), primeiro)).isZero();
    }

    @Test
    void oVentoDeUmaJanelaComecaNoDia1DoMesETemUmValorPorDia() {
        // out/2023: das 16 h às 21 h UTC, 3 m/s do leste no dia 1, 1 m/s no dia 2 e 5 m/s no dia 3; de madrugada,
        // 4 m/s do norte nos três dias
        List<OpenMeteoWind.Hour> horas = new ArrayList<>();
        for (int d = 1; d <= 3; d++) {
            for (int h = 0; h < 24; h++) {
                LocalDateTime t = LocalDateTime.of(2023, 10, d, h, 0);
                horas.add(h >= 16 && h < 22 ? new OpenMeteoWind.Hour(t, d == 1 ? 3 : d == 2 ? 1 : 5, 90)
                        : new OpenMeteoWind.Hour(t, h < 6 ? 4 : 0, 0));
            }
        }

        Weather[] tarde = MonthScenario.windBetween(horas, YearMonth.of(2023, 10), 2, 16, 22);
        double[] velocidades = MonthScenario.speedBetween(horas, YearMonth.of(2023, 10), 2, 16, 22);

        assertThat(tarde).hasSize(2);
        assertThat(tarde[0].windX()).isCloseTo(-3f, within(1e-5f));
        assertThat(tarde[1].windX()).isCloseTo(-1f, within(1e-5f));
        assertThat(tarde[0].windY()).isCloseTo(0f, within(1e-5f));
        assertThat(velocidades).containsExactly(3.0, 1.0);
    }

    @Test
    void focoQueCaiNaViaAcendeOMatoDoLadoESoNoDiaDele() {
        GeoGrid grade = new GeoGrid(-3.3, -59.9, 10, 10, 30f);
        byte[] osm = new byte[100];
        for (int y = 0; y < 10; y++) {
            osm[y * 10 + 5] = OsmMap.MAJOR_ROAD;
        }
        Landscape terreno = Landscape.flat(10, 10, 30f, 0.8f, 0.2f);
        Firebreaks aceiro = Firebreaks.of(grade, terreno, osm, Firebreaks.Roads.MAJOR);
        Firebreaks semAceiro = Firebreaks.of(grade, terreno, osm, Firebreaks.Roads.NONE);
        LocalDateTime dia3 = LocalDateTime.of(2026, 9, 3, 17, 40);
        List<FireDetection> focos = List.of(
                new FireDetection(grade.latitudeOf(2), grade.longitudeOf(5.3), dia3, "NPP-375", "CAREIRO", 4f),
                new FireDetection(grade.latitudeOf(7), grade.longitudeOf(1), dia3, "NPP-375", "CAREIRO", 4f),
                new FireDetection(grade.latitudeOf(4), grade.longitudeOf(8), dia3.plusDays(1), "NPP-375", "CAREIRO",
                        4f),
                new FireDetection(grade.latitudeOf(4), grade.longitudeOf(30), dia3, "NPP-375", "CAREIRO", 4f));

        assertThat(MonthScenario.detectionCells(focos, LocalDate.of(2026, 9, 3), grade, aceiro))
                .containsExactly(2 * 10 + 6, 7 * 10 + 1);
        // sem aceiro, o foco fica na célula da via, como antes
        assertThat(MonthScenario.detectionCells(focos, LocalDate.of(2026, 9, 3), grade, semAceiro))
                .containsExactly(2 * 10 + 5, 7 * 10 + 1);
        assertThat(MonthScenario.detectionCells(focos, LocalDate.of(2026, 9, 3), grade, null))
                .containsExactly(2 * 10 + 5, 7 * 10 + 1);
        assertThat(MonthScenario.detectionCells(focos, LocalDate.of(2026, 9, 4), grade, aceiro))
                .containsExactly(4 * 10 + 8);
    }

    @Test
    void naViradaDoMesOMesQueAcabouVaiAteOntemEFicaParcialSemTodosOsDias() {
        YearMonth novembro = YearMonth.of(2026, 11);

        assertThat(MonthScenario.lastRequested(novembro, LocalDate.of(2026, 12, 1))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(MonthScenario.lastRequested(novembro, LocalDate.of(2026, 11, 15))).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(MonthScenario.lastRequested(YearMonth.of(2026, 10), LocalDate.of(2026, 12, 1)))
                .isEqualTo(LocalDate.of(2026, 10, 31));
        // o ERA5 só até o dia 29: o mês que acabou ontem ainda é parcial, como o corrente
        assertThat(MonthScenario.complete(novembro, 29)).isFalse();
        assertThat(MonthScenario.complete(novembro, 30)).isTrue();
        // um mês que acabou há mais de 10 dias já devia estar completo: faltar dia nele é erro, não mês parcial
        assertThat(MonthScenario.overdue(novembro, LocalDate.of(2026, 12, 1))).isFalse();
        assertThat(MonthScenario.overdue(novembro, LocalDate.of(2026, 12, 11))).isTrue();
        assertThat(MonthScenario.overdue(YearMonth.of(2026, 10), LocalDate.of(2026, 12, 1))).isTrue();
    }

    @Test
    void semOAq1kmOsPixelsComFocosParamComMensagem() {
        // as rodadas de calibração pedem os pixels com focos antes da comparação: o nulo tem de parar com mensagem aqui
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MonthScenario.requireBurned(null, YearMonth.of(2026, 11)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("AQ1km de 2026-11");
    }

    @Test
    void noDia1DoMesNaoHaDiaAPedirAoEra5() {
        YearMonth dezembro = YearMonth.of(2026, 12);

        // ontem é antes do dia 1: o pedido iria à rede com o fim antes do começo
        assertThat(MonthScenario.noDayToRequest(dezembro, LocalDate.of(2026, 12, 1))).isTrue();
        assertThat(MonthScenario.noDayToRequest(dezembro, LocalDate.of(2026, 12, 2))).isFalse();
        assertThat(MonthScenario.noDayToRequest(YearMonth.of(2026, 11), LocalDate.of(2026, 12, 1))).isFalse();
    }

    @Test
    void oEra5DesdeJaneiroCurtoOuComBuracoNaoCobreOMes() {
        LocalDate primeiro = LocalDate.of(2026, 11, 1);
        List<OpenMeteoDaily.Day> curto = List.of(new OpenMeteoDaily.Day(primeiro, 30, 60, 0));
        List<OpenMeteoDaily.Day> certo = List.of(new OpenMeteoDaily.Day(primeiro.minusDays(1), 30, 60, 0),
                new OpenMeteoDaily.Day(primeiro, 30, 60, 0), new OpenMeteoDaily.Day(primeiro.plusDays(1), 30, 60, 0));

        assertThat(MonthScenario.sinceJanuaryCovers(curto, 2, primeiro)).as("menos dias que o mês").isFalse();
        assertThat(MonthScenario.sinceJanuaryCovers(certo, 2, primeiro)).isTrue();
        assertThat(MonthScenario.sinceJanuaryCovers(certo, 3, primeiro)).as("o dia 1 fora do lugar").isFalse();
    }
}
