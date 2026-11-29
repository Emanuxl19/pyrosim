package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LoadTimerTest {

    @Test
    void cadaEtapaMedeDesdeAAnterior() {
        long[] agora = {1_000_000_000L};
        LoadTimer relogio = new LoadTimer(() -> agora[0]);

        agora[0] = 3_500_000_000L;
        relogio.mark("cenario");
        agora[0] = 4_000_000_000L;
        relogio.mark("osm");

        assertThat(relogio.stages()).containsExactly(new LoadTimer.Stage("cenario", 2.5),
                new LoadTimer.Stage("osm", 0.5));
        assertThat(relogio.totalSeconds()).isEqualTo(3.0);
        assertThat(relogio.report()).isEqualTo("carga: cenario 2.5 s | osm 0.5 s | total 3.0 s");
    }

    @Test
    void semEtapaORelatorioSoTemOTotal() {
        LoadTimer relogio = new LoadTimer(() -> 7L);

        assertThat(relogio.stages()).isEmpty();
        assertThat(relogio.report()).isEqualTo("carga: total 0.0 s");
    }
}
