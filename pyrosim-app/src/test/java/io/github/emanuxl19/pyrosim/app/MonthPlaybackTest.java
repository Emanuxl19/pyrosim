package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

class MonthPlaybackTest {

    /** Motor de mentira que anota as chamadas, na ordem. */
    private static final class Recorder implements FireSimulation {
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean ignite(int x, int y) {
            calls.add("acende " + x + "," + y);
            return true;
        }

        @Override
        public void step() {
            calls.add("passo");
        }

        @Override
        public void reset() {
            calls.add("reset");
        }

        @Override
        public long stepCount() {
            return 0;
        }

        @Override
        public byte stateAt(int x, int y) {
            return 0;
        }

        @Override
        public byte[] snapshot() {
            return new byte[0];
        }

        @Override
        public void restore(byte[] state, long stepCount) {
        }

        @Override
        public void setWeather(Weather weather) {
            calls.add("tempo " + weather);
        }
    }

    private static final Weather[] WIND = {new Weather(1f, 0f), new Weather(0f, 2f)};
    private static final float[] FACTORS = {0.5f, 1.5f};

    @Test
    void naViradaDeCadaDiaTrocaOTempoEAcendeAsCelulasDoDia() {
        var motor = new Recorder();
        // grade de largura 10: a célula 23 é (3, 2)
        var mes = new MonthPlayback(motor, 10, WIND, FACTORS, 2, d -> d == 0 ? new int[] {23} : new int[] {5, 7});

        while (mes.step()) {
            // até o fim do mês
        }

        assertThat(motor.calls).containsExactly(
                "tempo " + new Weather(1f, 0f, 0.5f), "acende 3,2", "passo", "passo",
                "tempo " + new Weather(0f, 2f, 1.5f), "acende 5,0", "acende 7,0", "passo", "passo");
        assertThat(mes.finished()).isTrue();
        assertThat(mes.day()).isEqualTo(2);
        assertThat(mes.step()).isFalse();
        assertThat(motor.calls).hasSize(9);
    }

    @Test
    void diaDoProximoPassoERecomeco() {
        var motor = new Recorder();
        var mes = new MonthPlayback(motor, 10, WIND, FACTORS, 3, d -> new int[0]);

        assertThat(mes.day()).isZero();
        mes.step();
        mes.step();
        mes.step();
        assertThat(mes.day()).isEqualTo(1);
        assertThat(mes.days()).isEqualTo(2);

        mes.reset();
        assertThat(mes.day()).isZero();
        assertThat(mes.finished()).isFalse();
        assertThat(motor.calls).endsWith("reset");
    }

    @Test
    void daOMesmoEstadoQueOLacoDiarioAntigoDoReplay() {
        var terreno = Landscape.flat(40, 30, 30f, 0.9f, 0.2f);
        var params = new SpreadParameters(0.6f, 1f, 0.15f, 3.5f, 0.3f);
        IntFunction<int[]> celulas = d -> new int[] {d * 41 + 5, 600 + d};

        // o laço do MonthScenario.run antes da fase 16
        FireSimulation antigo = CpuFireEngine.parallel(terreno, WIND[0], params, 7L);
        for (int d = 0; d < WIND.length; d++) {
            antigo.setWeather(new Weather(WIND[d].windX(), WIND[d].windY(), FACTORS[d]));
            for (int cell : celulas.apply(d)) {
                antigo.ignite(cell % 40, cell / 40);
            }
            for (int i = 0; i < 6; i++) {
                antigo.step();
            }
        }

        FireSimulation novo = CpuFireEngine.parallel(terreno, WIND[0], params, 7L);
        var mes = new MonthPlayback(novo, 40, WIND, FACTORS, 6, celulas);
        while (mes.step()) {
            // até o fim do mês
        }

        assertThat(novo.snapshot()).isEqualTo(antigo.snapshot());
        assertThat(novo.stepCount()).isEqualTo(12);
    }
}
