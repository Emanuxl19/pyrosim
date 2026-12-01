package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BulletinRunTest {

    private static final YearMonth NOVEMBRO = YearMonth.of(2026, 11);

    private static FireDetection foco(LocalDate dia, double lat, double lon) {
        return new FireDetection(lat, lon, dia.atTime(17, 0), "NPP-375", "X", null, null, null, FireDetection.BRAZIL);
    }

    /** Um mês de 10 dias: o modelo em i/10, os sensores de 30 + i só nos dias pares, e focos nos dias 9 e 10. */
    private static SmokeTodayRun.Today hoje(boolean sensores) {
        int dias = 10;
        double[] agora = new double[dias];
        Map<LocalDate, Double> medido = new HashMap<>();
        for (int i = 0; i < dias; i++) {
            agora[i] = i / 10.0;
            if (sensores && i % 2 == 1) {
                medido.put(NOVEMBRO.atDay(i + 1), 30.0 + i);
            }
        }
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        List<FireDetection> focos = List.of(foco(NOVEMBRO.atDay(9), lat, lon + 3),
                foco(NOVEMBRO.atDay(10), lat, lon + 3), foco(NOVEMBRO.atDay(10), lat, lon + 4),
                foco(NOVEMBRO.atDay(10), lat + 3, lon), foco(NOVEMBRO.atDay(10), lat, lon - 3));
        SmokeRun.MonthData mes = new SmokeRun.MonthData(NOVEMBRO, dias, List.of(), (la, lo, t, out) -> {
        }, new double[dias], new int[dias], focos);
        double[][] porEtiqueta = new double[3][SmokeSources.TAGS];
        porEtiqueta[0][2 * FarMapRun.BANDS.length + 3] = 1;
        SmokeForecast.Branch com = new SmokeForecast.Branch(new double[] {1.0, 2.0, 0.5}, porEtiqueta,
                new float[3][0]);
        SmokeForecast.Branch sem = new SmokeForecast.Branch(new double[] {0.8, 0.4, 0.1}, porEtiqueta,
                new float[0][]);
        return new SmokeTodayRun.Today(LocalDate.of(2026, 11, 12), mes, NOVEMBRO.atDay(10), com, sem, agora, medido,
                16, sensores ? null : "sem a chave", null);
    }

    @Test
    void osDiasQuePassaramSaoOsSeteUltimosComOsSensoresEOModelo() {
        Bulletin.Data d = BulletinRun.data(hoje(true), List.of(), List.of(), null);

        assertThat(d.recent()).hasSize(BulletinRun.RECENT_DAYS);
        assertThat(d.recent().getFirst().date()).isEqualTo(NOVEMBRO.atDay(4));
        assertThat(d.recent().getFirst().measured()).isEqualTo(33);
        assertThat(d.recent().get(1).measured()).as("dia 5, sem medição").isNaN();
        assertThat(d.recent().getLast().date()).isEqualTo(NOVEMBRO.atDay(10));
        assertThat(d.recent().getLast().model()).isEqualTo(SmokeVeil.pm25(0.9));
        assertThat(d.measured()).isEqualTo(39);
        assertThat(d.sensors()).isEqualTo(16);
    }

    @Test
    void osDiasPrevistosComAHibridaDaFase28() {
        Bulletin.Data d = BulletinRun.data(hoje(true), List.of(), List.of(), null);

        assertThat(d.leads()).extracting(Bulletin.Lead::date).containsExactly(NOVEMBRO.atDay(11),
                NOVEMBRO.atDay(12), NOVEMBRO.atDay(13));
        Bulletin.Lead dois = d.leads().get(1);
        assertThat(dois.lead()).isEqualTo(2);
        assertThat(dois.model()).isEqualTo(SmokeVeil.pm25(2.0));
        assertThat(dois.noNewFires()).isEqualTo(SmokeVeil.pm25(0.4));
        assertThat(dois.hybrid()).isCloseTo(SmokeSkill.hybridValue(39, 2.0, 0.9), within(1e-12));
    }

    @Test
    void semSensoresNaoHaHibridaEOAvisoVai() {
        Bulletin.Data d = BulletinRun.data(hoje(false), List.of(), List.of(), "sem a chave");

        assertThat(d.measured()).isNaN();
        assertThat(d.leads()).allSatisfy(l -> assertThat(l.hybrid()).isNaN());
        assertThat(d.note()).isEqualTo("sem a chave");
    }

    @Test
    void osFocosDoUltimoDiaPorSetor() {
        Bulletin.Data d = BulletinRun.data(hoje(true), List.of(), List.of(), null);

        // no dia 10: dois a leste, um ao norte e um a oeste (o do dia 9 não conta)
        assertThat(d.fires()).isEqualTo(4);
        assertThat(d.fireSectors()[2]).as("L").isCloseTo(0.5, within(1e-12));
        assertThat(d.fireSectors()[0]).as("N").isCloseTo(0.25, within(1e-12));
        assertThat(d.fireSectors()[6]).as("O").isCloseTo(0.25, within(1e-12));
        // a fumaça prevista vem toda da etiqueta do setor L, faixa 500 a 750 km
        assertThat(d.smokeSectors()[2]).isEqualTo(1);
        assertThat(d.smokeBands()[3]).isEqualTo(1);
    }

    @Test
    void semFocosNoDiaAsPartesFicamZeradas() {
        assertThat(BulletinRun.sectorShares(List.of())).containsOnly(0);
        assertThat(BulletinRun.firesOf(List.of(foco(NOVEMBRO.atDay(3), 0, 0)), NOVEMBRO.atDay(4))).isEmpty();
        assertThat(BulletinRun.firesOf(List.of(new FireDetection(0, 0, LocalDateTime.of(2026, 11, 4, 0, 0), "S",
                "X", null, null, null, "Brasil")), NOVEMBRO.atDay(4))).hasSize(1);
    }
}
