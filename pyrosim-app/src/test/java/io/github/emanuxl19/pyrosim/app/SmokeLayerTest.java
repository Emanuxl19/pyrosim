package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class SmokeLayerTest {

    private static SmokeMonth doisDias() {
        // 2 x 1 células; dia 1: 0 e 20 (do modelo); dia 2: 10 e 0
        return new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 2),
                new GeoGrid(-3.2, -59.94, 2, 1, 16_000f), new float[][] {{0, 20}, {10, 0}}, new double[] {1, 3});
    }

    @Test
    void enquantoCalculaNaoHaVeuEOAvisoDizQueEstaCalculando() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2026, 11), new CompletableFuture<>());

        camada.poll();

        assertThat(camada.calculating()).isTrue();
        assertThat(camada.veilIfChanged(new ViewFilter(30), 0, false)).isNull();
        assertThat(camada.info(new ViewFilter(30), 0, false).status()).contains("calculando").contains("11/2026");
    }

    @Test
    void depoisDeTerminarNaoEstaMaisCalculando() {
        SmokeLayer camada = new SmokeLayer();
        assertThat(camada.calculating()).as("sem mês nenhum").isFalse();
        camada.start(YearMonth.of(2026, 11), CompletableFuture.completedFuture(doisDias()));
        assertThat(camada.calculating()).as("antes do poll").isTrue();

        camada.poll();

        assertThat(camada.calculating()).isFalse();
    }

    @Test
    void quandoTerminaOVeuSaiDoDiaDoFiltroESoMudaQuandoODiaMuda() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2026, 11), CompletableFuture.completedFuture(doisDias()));
        camada.poll();
        ViewFilter filtro = new ViewFilter(30);

        byte[] dia1 = camada.veilIfChanged(filtro, 0, false);
        assertThat(dia1).isNotNull();
        assertThat(dia1[0] & 0xFF).isZero();
        assertThat(dia1[1] & 0xFF).isEqualTo(SmokeVeil.opacity(SmokeVeil.micrograms(20)));
        assertThat(camada.veilIfChanged(filtro, 0, false)).as("o mesmo dia").isNull();
        byte[] dia2 = camada.veilIfChanged(filtro, 1, false);
        assertThat(dia2[0] & 0xFF).isEqualTo(SmokeVeil.opacity(SmokeVeil.micrograms(10)));
        filtro.setMode(ViewFilter.Mode.WHOLE_MONTH, 0);
        byte[] mes = camada.veilIfChanged(filtro, 1, false);
        assertThat(mes[1] & 0xFF).isEqualTo(SmokeVeil.opacity(SmokeVeil.micrograms(10)));
    }

    @Test
    void oAvisoTrazODiaEManausDoDiaDoVeu() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2026, 11), CompletableFuture.completedFuture(doisDias()));
        camada.poll();

        SmokeLayer.Info info = camada.info(new ViewFilter(30), 1, false);

        assertThat(info.status()).isNull();
        assertThat(info.day()).isEqualTo(1);
        assertThat(info.smoke().manaus(info.day())).isEqualTo(3);
        assertThat(info.dayLabel()).isEqualTo("02/11");
        ViewFilter mes = new ViewFilter(30);
        mes.setMode(ViewFilter.Mode.WHOLE_MONTH, 0);
        assertThat(camada.info(mes, 1, false).dayLabel()).isEqualTo("média do mês");
    }

    @Test
    void erroNoCalculoViraAvisoSemVeu() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2019, 3), CompletableFuture.failedFuture(new IOException("sem vento do GFS")));

        camada.poll();

        assertThat(camada.veilIfChanged(new ViewFilter(31), 0, false)).isNull();
        assertThat(camada.info(new ViewFilter(31), 0, false).status()).contains("sem fumaça").contains("sem vento do GFS");
    }

    @Test
    void mensagemDeErroLongaFicaSoComOComeco() {
        String longa = "https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=-13,-11,-9,-7,-5,-3,-1";
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2019, 3), CompletableFuture.failedFuture(new IOException(longa)));

        camada.poll();

        String status = camada.info(new ViewFilter(31), 0, false).status();
        assertThat(status).contains(longa.substring(0, 60) + "...").doesNotContain(longa);
    }

    @Test
    void mesSemFocosPublicadosAindaNaoTemFumaca() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2026, 12), CompletableFuture.completedFuture(null));

        camada.poll();

        assertThat(camada.veilIfChanged(new ViewFilter(31), 0, false)).isNull();
        assertThat(camada.info(new ViewFilter(31), 0, false).status()).contains("sem focos publicados");
    }

    @Test
    void outroMesApagaOVeuEVoltaACalcular() {
        SmokeLayer camada = new SmokeLayer();
        camada.start(YearMonth.of(2026, 11), CompletableFuture.completedFuture(doisDias()));
        camada.poll();
        assertThat(camada.veilIfChanged(new ViewFilter(30), 0, false)).isNotNull();

        camada.start(YearMonth.of(2026, 10), new CompletableFuture<>());
        camada.poll();

        assertThat(camada.cleared()).as("o véu do mês anterior sai da tela uma vez").isTrue();
        assertThat(camada.cleared()).isFalse();
        assertThat(camada.veilIfChanged(new ViewFilter(31), 0, false)).isNull();
    }

    @Test
    void trocarDeMesCancelaOCalculoQueAindaNaoTerminou() {
        SmokeLayer camada = new SmokeLayer();
        CompletableFuture<SmokeMonth> novembro = new CompletableFuture<>();
        camada.start(YearMonth.of(2026, 11), novembro);

        camada.start(YearMonth.of(2026, 10), new CompletableFuture<>());

        assertThat(novembro.isCancelled()).as("o mês anterior não fica na fila").isTrue();
    }

    @Test
    void trocarDeMesNaoMexeNoCalculoQueJaTerminou() {
        SmokeLayer camada = new SmokeLayer();
        CompletableFuture<SmokeMonth> novembro = CompletableFuture.completedFuture(doisDias());
        camada.start(YearMonth.of(2026, 11), novembro);
        camada.poll();

        camada.start(YearMonth.of(2026, 10), new CompletableFuture<>());

        assertThat(novembro.isCancelled()).isFalse();
    }

    @Test
    void aFumacaNumPontoEBilinearEntreOsCentrosDasCelulas() {
        SmokeMonth fumaca = doisDias();
        GeoGrid g = fumaca.grid;

        assertThat(fumaca.valueAt(0, g.latitudeOf(0), g.longitudeOf(1))).isEqualTo(20);
        assertThat(fumaca.valueAt(0, g.latitudeOf(0), g.longitudeOf(0.5))).isEqualTo(10);
        assertThat(fumaca.valueAt(SmokeMonth.MONTH_MEAN, g.latitudeOf(0), g.longitudeOf(0))).isEqualTo(5);
        assertThat(fumaca.valueAt(0, g.latitudeOf(0), g.longitudeOf(5))).as("fora da grade").isZero();
    }
}
