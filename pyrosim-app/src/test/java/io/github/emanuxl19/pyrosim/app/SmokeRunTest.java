package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class SmokeRunTest {

    @Test
    void correlacaoEAjusteIgnoramOsDiasSemDado() {
        double[] x = {1, 2, 3, 4, Double.NaN, 6};
        double[] y = {12, 14, 16, 18, 99, Double.NaN};

        assertThat(SmokeRun.pearson(x, y)).isCloseTo(1, within(1e-12));
        double[] fit = SmokeRun.fit(x, y);
        assertThat(fit[0]).as("fundo").isCloseTo(10, within(1e-9));
        assertThat(fit[1]).as("escala").isCloseTo(2, within(1e-9));
        assertThat(SmokeRun.rmse(x, y, fit)).isCloseTo(0, within(1e-9));
        assertThat(SmokeRun.pearson(new double[] {1, 2, 3}, new double[] {3, 2, 1})).isCloseTo(-1, within(1e-12));
        assertThat(SmokeRun.pearson(new double[] {1, 1, 1}, new double[] {3, 2, 1})).as("x constante").isNaN();
        assertThat(SmokeRun.rmse(new double[] {0, 0}, new double[] {1, 3}, new double[] {0, 1}))
                .isCloseTo(Math.sqrt(5), within(1e-12));
    }

    @Test
    void ajusteSemRetaPossivelDevolveNaN() {
        assertThat(SmokeRun.fit(new double[] {2, 2, 2}, new double[] {1, 2, 3})).containsOnly(Double.NaN);
        assertThat(SmokeRun.fit(new double[] {1, Double.NaN}, new double[] {1, 2})).containsOnly(Double.NaN);
    }

    @Test
    void serieDoMesAbertoParaNoUltimoDiaQueJaTemFocos() {
        YearMonth novembro = YearMonth.of(2026, 11);
        double lat = MapPlaces.MANAUS.latitude();
        var focos = List.of(new FireDetection(lat, -55, LocalDateTime.of(2026, 11, 25, 17, 0), "NOAA-20", "", 1f),
                new FireDetection(lat, -55, LocalDateTime.of(2026, 10, 31, 17, 0), "NOAA-20", "", 1f));

        // em 27/11, o INPE só tem até o dia 25: o 26 ficaria como dia sem fogo
        assertThat(SmokeRun.lastDay(novembro, java.time.LocalDate.of(2026, 11, 27), focos))
                .isEqualTo(java.time.LocalDate.of(2026, 11, 25));
        // com o dia 26 publicado, a série vai até ontem
        var comO26 = List.of(new FireDetection(lat, -55, LocalDateTime.of(2026, 11, 26, 5, 0), "NOAA-20", "", 1f));
        assertThat(SmokeRun.lastDay(novembro, java.time.LocalDate.of(2026, 11, 27), comO26))
                .isEqualTo(java.time.LocalDate.of(2026, 11, 26));
        // no dia 2, com o dia 1 ainda sem focos: o último dia fica antes do mês, e a rodada pula o mês
        assertThat(SmokeRun.lastDay(novembro, java.time.LocalDate.of(2026, 11, 2), List.of()))
                .isEqualTo(java.time.LocalDate.of(2026, 10, 31));
        // mês fechado: até o fim
        assertThat(SmokeRun.lastDay(YearMonth.of(2026, 10), java.time.LocalDate.of(2026, 11, 27), List.of()))
                .isEqualTo(java.time.LocalDate.of(2026, 10, 31));
    }

    @Test
    void puffDoFocoChegaAManausNaHoraDoVentoESemVentoQuaseNaoChega() {
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        double spin = SmokeRun.SPIN_UP_DAYS * 86_400.0;
        // 100 km a oeste, solto à 1 h do primeiro dia do mês, com vento de 5 m/s para leste: chega em 20.000 s
        double west = lon - 100_000 / (PuffModel.METERS_PER_DEGREE * Math.cos(Math.toRadians(lat)));
        int tag = SmokeSources.tag(lat, west);
        var puff = new SmokeSources.Release(spin + 3600, lat, west, 1e9, tag);
        io.github.emanuxl19.pyrosim.core.smoke.WindField leste = (la, lo, t, out) -> {
            out[0] = 5;
            out[1] = 0;
        };
        var mes = new SmokeRun.MonthData(YearMonth.of(2026, 11), 1, List.of(puff), leste, new double[] {Double.NaN},
                new int[1], List.of());

        var comVento = SmokeRun.simulate(mes, PuffModel.Parameters.DEFAULT, false, null);
        var semVento = SmokeRun.simulate(mes, PuffModel.Parameters.DEFAULT, true, null);

        int pico = 0;
        for (int h = 1; h < 24; h++) {
            if (comVento.hourly()[h] > comVento.hourly()[pico]) {
                pico = h;
            }
        }
        assertThat(pico).as("1 h + 5,6 h de viagem").isBetween(6, 7);
        assertThat(comVento.hourly()[0]).as("antes de soltar").isZero();
        assertThat(comVento.daily()[0]).isCloseTo(SmokeRun.dailyMeans(comVento.hourly())[0], within(1e-12));
        assertThat(comVento.byTag()[0][tag]).as("toda a fumaça é da etiqueta do foco")
                .isCloseTo(comVento.daily()[0], within(comVento.daily()[0] * 1e-9));
        double maxSemVento = java.util.Arrays.stream(semVento.hourly()).max().orElseThrow();
        assertThat(comVento.hourly()[pico]).isGreaterThan(5 * maxSemVento);
    }

    @Test
    void oGanchoEChamadoEmCadaHoraCheiaDoMesEmOrdem() {
        var mes = new SmokeRun.MonthData(YearMonth.of(2026, 11), 2, List.of(), (la, lo, t, out) -> {
            out[0] = 0;
            out[1] = 0;
        }, new double[] {Double.NaN, Double.NaN}, new int[2], List.of());
        List<Integer> horas = new java.util.ArrayList<>();

        SmokeRun.simulateEachHour(mes, PuffModel.Parameters.DEFAULT, false, (h, model) -> horas.add(h));

        assertThat(horas).hasSize(48);
        for (int h = 0; h < 48; h++) {
            assertThat(horas.get(h)).isEqualTo(h);
        }
    }

    @Test
    void mediaDeCadaDiaSaiDas24Horas() {
        double[] hourly = new double[48];
        for (int h = 0; h < 48; h++) {
            hourly[h] = h < 24 ? 2 : h;
        }

        double[] daily = SmokeRun.dailyMeans(hourly);

        assertThat(daily).hasSize(2);
        assertThat(daily[0]).isEqualTo(2);
        assertThat(daily[1]).isCloseTo((24 + 47) / 2.0, within(1e-12));
    }

    @Test
    void focosPertoDeManausContamPorDiaDoMes() {
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        var focos = List.of(
                new FireDetection(lat, lon + 1, LocalDateTime.of(2026, 11, 3, 5, 0), "NOAA-20", "", 1f),
                new FireDetection(lat, lon + 1, LocalDateTime.of(2026, 11, 3, 17, 0), "NOAA-20", "", 1f),
                new FireDetection(lat, lon + 6, LocalDateTime.of(2026, 11, 3, 17, 0), "NOAA-20", "", 1f),
                new FireDetection(lat, lon + 1, LocalDateTime.of(2026, 10, 31, 17, 0), "NOAA-20", "", 1f));

        int[] perto = SmokeRun.countsWithin(focos, 500, YearMonth.of(2026, 11));

        assertThat(perto).hasSize(30);
        assertThat(perto[2]).as("dois a 111 km; o de 660 km fica de fora").isEqualTo(2);
        assertThat(perto[0]).as("o de outubro não entra").isZero();
    }

    @Test
    void mapaDaFumacaPoeAMassaDoPuffNaGrade() {
        WindFieldStub parado = new WindFieldStub();
        var model = new PuffModel(parado, new PuffModel.Parameters(20_000, 0, Double.POSITIVE_INFINITY, 1500,
                86_400));
        GeoGrid grade = new GeoGrid(-3, -60, 21, 21, 10_000f);
        model.release(grade.latitudeOf(10), grade.longitudeOf(10), 1e9, 0);

        double[] fumaca = SmokeRun.smokeGrid(model, grade);

        int centro = 10 * 21 + 10;
        assertThat(fumaca[centro]).isCloseTo(model.concentration(grade.latitudeOf(10), grade.longitudeOf(10)),
                within(fumaca[centro] * 1e-9));
        assertThat(fumaca[centro]).isGreaterThan(fumaca[centro + 3]);
        assertThat(fumaca[0]).as("a 140 km, 7σ").isZero();
        // a soma da coluna (C × H × área da célula) devolve a massa: a gaussiana cabe na grade
        double massa = 0;
        for (double c : fumaca) {
            massa += c * 1500 * 10_000.0 * 10_000.0;
        }
        assertThat(massa).isCloseTo(1e9, within(1e9 * 0.01));
    }

    /** Vento nenhum. */
    private static final class WindFieldStub implements io.github.emanuxl19.pyrosim.core.smoke.WindField {
        @Override
        public void at(double latitude, double longitude, double seconds, double[] eastNorth) {
            eastNorth[0] = 0;
            eastNorth[1] = 0;
        }
    }

    @Test
    void oMesEspalhadoTemAQueimaPeloCicloDoDiaEOResto() {
        List<SmokeSources.Release> base = List.of(new SmokeSources.Release(3600, -3, -58, 10, 2),
                new SmokeSources.Release(20 * 3600, -4, -57, 5, 3));
        SmokeRun.MonthData mes = new SmokeRun.MonthData(YearMonth.of(2026, 11), 3, base, (lat, lon, t, out) -> {
        }, new double[] {1, 2, 3}, new int[] {4, 5, 6}, List.of());

        SmokeRun.MonthData espalhado = SmokeRun.spread(mes);

        assertThat(espalhado.releases()).containsExactlyElementsOf(SmokeSources.diurnal(base));
        assertThat(espalhado.month()).isEqualTo(mes.month());
        assertThat(espalhado.days()).isEqualTo(3);
        assertThat(espalhado.wind()).isSameAs(mes.wind());
        assertThat(espalhado.cams()).isSameAs(mes.cams());
        assertThat(espalhado.near()).isSameAs(mes.near());
        assertThat(espalhado.detections()).isSameAs(mes.detections());
    }
}
