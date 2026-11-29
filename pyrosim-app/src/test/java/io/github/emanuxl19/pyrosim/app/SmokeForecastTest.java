package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SmokeForecastTest {

    private static final WindField LESTE = (lat, lon, t, out) -> {
        out[0] = 5;
        out[1] = 0;
    };

    /** Um foco por dia, à 1 h UTC, 100 km a oeste de Manaus, com a mesma massa: o fogo de fato se repete. */
    private static SmokeRun.MonthData mesComFogoQueSeRepete(int days) {
        double lat = MapPlaces.MANAUS.latitude();
        double west = MapPlaces.MANAUS.longitude()
                - 100_000 / (PuffModel.METERS_PER_DEGREE * Math.cos(Math.toRadians(lat)));
        double spin = SmokeRun.SPIN_UP_DAYS * 86_400.0;
        List<SmokeSources.Release> focos = new ArrayList<>();
        for (int d = 0; d < days; d++) {
            focos.add(new SmokeSources.Release(spin + d * 86_400.0 + 3600, lat, west, 1e9, 0));
        }
        return new SmokeRun.MonthData(YearMonth.of(2026, 11), days, focos, LESTE, new double[days], new int[days],
                List.of());
    }

    @Test
    void comOFogoQueSeRepeteEOVentoCertoOGalhoDaOQueAconteceu() {
        SmokeRun.MonthData mes = mesComFogoQueSeRepete(5);

        SmokeForecast.Result r = SmokeForecast.run(mes, PuffModel.Parameters.DEFAULT, (variante, emissao) -> LESTE);

        for (int d = 0; d < 5; d++) {
            for (int k = 1; k <= SmokeForecast.LEADS; k++) {
                double previsto = r.forecast()[SmokeForecast.Variant.PERFECT_WIND.ordinal()][d][k - 1];
                if (d + k < 5) {
                    assertThat(previsto).as("D = %d, k = %d", d, k)
                            .isCloseTo(r.nowcast()[d + k], within(r.nowcast()[d + k] * 1e-12));
                } else {
                    assertThat(previsto).as("além do mês").isNaN();
                }
            }
        }
        assertThat(r.nowcast()[2]).isPositive();
    }

    @Test
    void oAgoraEOMesmoDaFase23() {
        SmokeRun.MonthData mes = mesComFogoQueSeRepete(4);

        SmokeForecast.Result r = SmokeForecast.run(mes, PuffModel.Parameters.DEFAULT, (variante, emissao) -> LESTE);

        assertThat(r.nowcast())
                .containsExactly(SmokeRun.simulate(mes, PuffModel.Parameters.DEFAULT, false, null).daily());
    }

    @Test
    void semFocosNovosSoFicaAFumacaQueJaEstavaNoAr() {
        SmokeRun.MonthData mes = mesComFogoQueSeRepete(5);

        SmokeForecast.Result r = SmokeForecast.run(mes, PuffModel.Parameters.DEFAULT, (variante, emissao) -> LESTE);

        double[][][] f = r.forecast();
        int sem = SmokeForecast.Variant.NO_NEW_FIRES.ordinal();
        int com = SmokeForecast.Variant.PERFECT_WIND.ordinal();
        // o puff de D chega a Manaus em ~6 h e sai do dia; no dia D + 2, sem focos novos, sobra só a cauda dele
        assertThat(f[sem][0][1]).isLessThan(f[com][0][1] / 10);
        assertThat(f[sem][0][0]).isLessThan(f[com][0][0]);
    }

    @Test
    void cadaVarianteUsaOVentoDela() {
        SmokeRun.MonthData mes = mesComFogoQueSeRepete(4);
        WindField norte = (lat, lon, t, out) -> {
            out[0] = 0;
            out[1] = 5;
        };

        SmokeForecast.Result r = SmokeForecast.run(mes, PuffModel.Parameters.DEFAULT,
                (variante, emissao) -> variante == SmokeForecast.Variant.FORECAST ? norte : LESTE);

        // com o vento para o norte, nem o puff novo (100 km a oeste) nem o de ontem (já a leste) passam por Manaus
        double[][][] f = r.forecast();
        assertThat(f[SmokeForecast.Variant.FORECAST.ordinal()][0][0])
                .isLessThan(f[SmokeForecast.Variant.PERFECT_WIND.ordinal()][0][0] / 5);
        assertThat(f[SmokeForecast.Variant.ANALYSIS_100M.ordinal()][0][0])
                .isEqualTo(f[SmokeForecast.Variant.PERFECT_WIND.ordinal()][0][0]);
    }

    @Test
    void aPrevisaoDoUltimoDiaVaiTresDiasAlemDoFimDosDados() {
        SmokeRun.MonthData quatro = mesComFogoQueSeRepete(4);
        double[] real = SmokeRun.simulate(mesComFogoQueSeRepete(7), PuffModel.Parameters.DEFAULT, false, null).daily();

        SmokeForecast.Branch b = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, true);

        // dias 5, 6 e 7: o fogo se repete e o vento é o mesmo, então a previsão é o que aconteceu no mês de 7 dias
        assertThat(b.daily()).hasSize(3);
        for (int k = 0; k < 3; k++) {
            assertThat(b.daily()[k]).isCloseTo(real[4 + k], within(real[4 + k] * 1e-12));
        }
        // toda a fumaça vem da etiqueta do foco
        assertThat(b.byTag()[1][0]).isCloseTo(b.daily()[1], within(b.daily()[1] * 1e-9));
    }

    @Test
    void aGradeDeCadaDiaPrevistoEAMediaDasQuatroHorasComoNaJanela() {
        SmokeRun.MonthData quatro = mesComFogoQueSeRepete(4);
        GeoGrid grade = SmokeRun.mapGrid();
        // o fogo se repete e o vento é o mesmo: a grade prevista dos dias 5, 6 e 7 é a deles de verdade, na fase 27
        SmokeMonth real = SmokeMonth.compute(mesComFogoQueSeRepete(7), PuffModel.Parameters.DEFAULT,
                LocalDate.of(2026, 11, 7));

        SmokeForecast.Branch b = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, true, grade);

        assertThat(b.fields()).hasNumberOfRows(SmokeForecast.LEADS);
        for (int k = 0; k < SmokeForecast.LEADS; k++) {
            float[] esperado = real.field(4 + k);
            float maximo = 0;
            for (int i = 0; i < esperado.length; i++) {
                assertThat(b.fields()[k][i]).as("dia %d, célula %d", k + 1, i)
                        .isCloseTo(esperado[i], within(esperado[i] * 1e-5f));
                maximo = Math.max(maximo, esperado[i]);
            }
            assertThat(maximo).as("dia %d", k + 1).isPositive();
        }
    }

    @Test
    void comAGradeAFumacaEmManausEAMesma() {
        SmokeRun.MonthData quatro = mesComFogoQueSeRepete(4);

        SmokeForecast.Branch sem = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, true);
        SmokeForecast.Branch com = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, true,
                SmokeRun.mapGrid());

        assertThat(com.daily()).containsExactly(sem.daily());
        assertThat(sem.fields()).as("sem grade, nenhum campo").isEmpty();
    }

    @Test
    void comAQueimaPeloCicloDoDiaAPersistenciaRepeteAJanelaDoUltimoDia() {
        // um foco às 17:30 UTC do dia 0 e outro às 17:30 UTC do dia 1 (o último), espalhados pelo ciclo do dia
        List<SmokeSources.Release> espalhados = SmokeSources.diurnal(List.of(
                new SmokeSources.Release(17.5 * 3600, 0, 0, 1, 0),
                new SmokeSources.Release(86_400 + 17.5 * 3600, 0, 0, 1, 1)));

        List<SmokeSources.Release> repetidos = SmokeForecast.persistentReleases(espalhados, 86_400);

        // a janela do dia 1 tem as caudas do foco do dia 0 (29,5 e 35,5 h) e o começo do foco do dia 1 (41,5 e 47,5 h);
        // as caudas do foco do dia 1 (53,5 e 59,5 h) caem depois dela e ficam de fora
        assertThat(repetidos).hasSize(12);
        assertThat(repetidos.subList(0, 4)).extracting(SmokeSources.Release::seconds).containsExactly(
                (29.5 + 24) * 3600, (35.5 + 24) * 3600, (41.5 + 24) * 3600, (47.5 + 24) * 3600);
        assertThat(repetidos.subList(0, 4)).extracting(SmokeSources.Release::tag).containsExactly(0, 0, 1, 1);
        assertThat(repetidos.get(11).seconds()).isEqualTo((47.5 + 72) * 3600);
    }

    @Test
    void aPrevisaoDoUltimoDiaSemFocosNovosSoTemAFumacaNoAr() {
        SmokeRun.MonthData quatro = mesComFogoQueSeRepete(4);

        SmokeForecast.Branch com = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, true);
        SmokeForecast.Branch sem = SmokeForecast.fromLastDay(quatro, PuffModel.Parameters.DEFAULT, LESTE, false);

        assertThat(sem.daily()[1]).isLessThan(com.daily()[1] / 10);
    }

    @Test
    void cadaGalhoRecebeAEmissaoDoFimDoDiaDele() {
        SmokeRun.MonthData mes = mesComFogoQueSeRepete(4);
        List<Double> emissoes = new ArrayList<>();

        SmokeForecast.run(mes, PuffModel.Parameters.DEFAULT, (variante, emissao) -> {
            if (variante == SmokeForecast.Variant.FORECAST) {
                emissoes.add(emissao);
            }
            return LESTE;
        });

        // um galho no fim de cada dia D de 0 a 2 (o do dia 3 sairia do mês): os 10 dias de aquecimento e D + 1 dias
        double spin = SmokeRun.SPIN_UP_DAYS * 86_400.0;
        assertThat(emissoes).containsExactly(spin + 86_400.0, spin + 2 * 86_400.0, spin + 3 * 86_400.0);
    }

    @Test
    void oVentoPrevistoTrocaACadaDiaDeAntecedencia() {
        WindField[] porAntecedencia = new WindField[3];
        for (int k = 0; k < 3; k++) {
            int velocidade = k + 1;
            porAntecedencia[k] = (lat, lon, t, out) -> {
                out[0] = velocidade;
                out[1] = 0;
            };
        }
        WindField vento = SmokeForecast.leadWind(porAntecedencia, 1000);
        double[] out = new double[2];

        vento.at(0, 0, 1000 + 3600, out);
        assertThat(out[0]).as("no 1º dia, o previsto 1 dia antes").isEqualTo(1);
        vento.at(0, 0, 1000 + 30 * 3600, out);
        assertThat(out[0]).isEqualTo(2);
        vento.at(0, 0, 1000 + 60 * 3600, out);
        assertThat(out[0]).isEqualTo(3);
        vento.at(0, 0, 1000 + 80 * 3600, out);
        assertThat(out[0]).as("depois dos 3 dias, fica o de 3").isEqualTo(3);
        vento.at(0, 0, 500, out);
        assertThat(out[0]).as("antes da emissão, o de 1").isEqualTo(1);
    }
}
