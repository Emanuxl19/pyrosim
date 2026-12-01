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
    void comOContadorDeAlocacaoCadaEtapaDizQuantoAlocouNaLinhaDela() {
        long[] agora = {0};
        long[] bytes = {100L << 20};
        LoadTimer relogio = new LoadTimer(() -> agora[0], () -> bytes[0]);

        agora[0] = 2_000_000_000L;
        bytes[0] += 300L << 20;
        relogio.mark("quadro");
        agora[0] = 2_500_000_000L;
        bytes[0] += 50L << 20;
        relogio.mark("aneis");

        assertThat(relogio.stages()).containsExactly(new LoadTimer.Stage("quadro", 2.0, 300),
                new LoadTimer.Stage("aneis", 0.5, 50));
        assertThat(relogio.report()).isEqualTo("carga: quadro 2.0 s 300 MB | aneis 0.5 s 50 MB | total 2.5 s");
    }

    @Test
    void semContadorDeAlocacaoAEtapaFicaSoComOTempo() {
        LoadTimer relogio = new LoadTimer(() -> 0L, () -> -1L);

        relogio.mark("quadro");

        assertThat(relogio.stages().get(0).megabytes()).isNaN();
        assertThat(relogio.report()).isEqualTo("carga: quadro 0.0 s | total 0.0 s");
    }

    @Test
    void semEtapaORelatorioSoTemOTotal() {
        LoadTimer relogio = new LoadTimer(() -> 7L);

        assertThat(relogio.stages()).isEmpty();
        assertThat(relogio.report()).isEqualTo("carga: total 0.0 s");
    }

    @Test
    void comOTempoDeVidaDaJvmORelatorioDizAJvmAteOMainEOTempoDesdeAJvm() {
        long[] agora = {0};
        long[] vida = {800};
        LoadTimer relogio = new LoadTimer(() -> agora[0], () -> -1L, () -> vida[0]);
        agora[0] = 2_000_000_000L;
        vida[0] = 9_999;
        relogio.mark("quadro");
        agora[0] = 2_500_000_000L;
        relogio.mark("aneis");

        assertThat(relogio.jvmBeforeMainSeconds()).isEqualTo(0.8);
        assertThat(relogio.report())
                .isEqualTo("carga: jvm ate o main 0.8 s | quadro 2.0 s | aneis 0.5 s | total 2.5 s | desde a JVM 3.3 s");
    }
}
