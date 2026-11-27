package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class ViewFilterTest {

    @Test
    void ateODiaDaSimulacaoMostraOsDiasAteHojeEBrilhaHoje() {
        var filtro = new ViewFilter(30);

        assertThat(filtro.mode()).isEqualTo(ViewFilter.Mode.UNTIL_TODAY);
        assertThat(filtro.shows(4, 9, false, 29)).isTrue();
        assertThat(filtro.shows(10, 9, false, 29)).isFalse();
        assertThat(filtro.glows(9, 9, false, 29)).isTrue();
        assertThat(filtro.glows(4, 9, false, 29)).isFalse();
        // no fim do período, o "hoje" é o último dia com foco
        assertThat(filtro.shows(25, 30, true, 25)).isTrue();
        assertThat(filtro.glows(25, 30, true, 25)).isTrue();
    }

    @Test
    void soODiaEscolhidoComecaNoDiaDaSimulacaoEAndaDentroDoMes() {
        var filtro = new ViewFilter(30);

        filtro.setMode(ViewFilter.Mode.ONE_DAY, 13);
        assertThat(filtro.day()).isEqualTo(13);
        assertThat(filtro.shows(13, 2, false, 29)).isTrue();
        assertThat(filtro.shows(12, 20, false, 29)).isFalse();
        assertThat(filtro.glows(13, 2, false, 29)).isTrue();

        filtro.nextDay();
        assertThat(filtro.day()).isEqualTo(14);
        for (int i = 0; i < 40; i++) {
            filtro.nextDay();
        }
        assertThat(filtro.day()).isEqualTo(29);
        for (int i = 0; i < 40; i++) {
            filtro.previousDay();
        }
        assertThat(filtro.day()).isZero();
        // dia da simulação depois do fim do mês fica no último dia
        filtro.setMode(ViewFilter.Mode.ONE_DAY, 30);
        assertThat(filtro.day()).isEqualTo(29);
    }

    @Test
    void mesInteiroMostraTudoEBrilhaODiaEscolhido() {
        var filtro = new ViewFilter(31);
        filtro.setMode(ViewFilter.Mode.WHOLE_MONTH, 5);

        assertThat(filtro.shows(30, 0, false, 30)).isTrue();
        assertThat(filtro.glows(5, 0, false, 30)).isTrue();
        assertThat(filtro.glows(6, 0, false, 30)).isFalse();
    }

    @Test
    void modoGiraNaOrdem() {
        var filtro = new ViewFilter(30);

        filtro.nextMode(7);
        assertThat(filtro.mode()).isEqualTo(ViewFilter.Mode.ONE_DAY);
        assertThat(filtro.day()).isEqualTo(7);
        filtro.nextMode(7);
        assertThat(filtro.mode()).isEqualTo(ViewFilter.Mode.WHOLE_MONTH);
        filtro.nextMode(7);
        assertThat(filtro.mode()).isEqualTo(ViewFilter.Mode.UNTIL_TODAY);
    }

    @Test
    void mesEAnoAndamEntre2012EOMesCorrente() {
        YearMonth agora = YearMonth.of(2026, 11);

        assertThat(ViewFilter.step(YearMonth.of(2026, 9), 1, agora)).isEqualTo(YearMonth.of(2026, 10));
        assertThat(ViewFilter.step(YearMonth.of(2026, 9), 12, agora)).isEqualTo(agora);
        assertThat(ViewFilter.step(YearMonth.of(2026, 9), -12, agora)).isEqualTo(YearMonth.of(2025, 9));
        assertThat(ViewFilter.step(YearMonth.of(2012, 3), -12, agora)).isEqualTo(ViewFilter.FIRST);
    }
}
