package io.github.emanuxl19.pyrosim.cpu;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.Test;

class ParallelEngineTest {

    private static final SpreadParameters PARAMS = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.3f);
    private static final Weather VENTO = new Weather(4f, -2f);

    @Test
    void paraleloDaExatamenteOMesmoResultadoQueUmaThreadPassoAPasso() {
        var terreno = terrenoVariado(256);
        FireSimulation umaThread = new CpuFireEngine(terreno, VENTO, PARAMS, 99L);
        FireSimulation paralelo = CpuFireEngine.parallel(terreno, VENTO, PARAMS, 99L);
        acender(umaThread);
        acender(paralelo);

        for (int passo = 1; passo <= 60; passo++) {
            umaThread.step();
            paralelo.step();
            assertThat(paralelo.snapshot()).as("passo %d", passo).containsExactly(umaThread.snapshot());
        }
        assertThat(contarQueimadas(umaThread.snapshot())).isGreaterThan(2_000);
    }

    @Test
    void paraleloContinuaIgualDepoisDoReset() {
        var terreno = terrenoVariado(128);
        FireSimulation umaThread = new CpuFireEngine(terreno, VENTO, PARAMS, 5L);
        FireSimulation paralelo = CpuFireEngine.parallel(terreno, VENTO, PARAMS, 5L);

        for (FireSimulation motor : new FireSimulation[] {umaThread, paralelo}) {
            motor.ignite(64, 64);
            for (int passo = 0; passo < 20; passo++) {
                motor.step();
            }
            motor.reset();
            motor.ignite(30, 90);
            for (int passo = 0; passo < 30; passo++) {
                motor.step();
            }
        }

        assertThat(paralelo.stepCount()).isEqualTo(30);
        assertThat(paralelo.snapshot()).containsExactly(umaThread.snapshot());
    }

    private static void acender(FireSimulation motor) {
        motor.ignite(40, 200);
        motor.ignite(128, 128);
        motor.ignite(220, 30);
    }

    /** Morros, combustível e umidade variando por célula e um lago no meio, para exercitar todos os caminhos. */
    private static Landscape terrenoVariado(int lado) {
        var terreno = Landscape.flat(lado, lado, 10f, 1f, 0f);
        for (int y = 0; y < lado; y++) {
            for (int x = 0; x < lado; x++) {
                int i = y * lado + x;
                terreno.setElevation(x, y, (float) (30 * Math.sin(x / 11.0) + 25 * Math.cos(y / 17.0)));
                terreno.setFuel(x, y, 0.5f + 0.5f * CounterRng.uniform(1L, 0, i));
                terreno.setMoisture(x, y, 0.3f * CounterRng.uniform(2L, 0, i));
                int dx = x - lado / 2 - lado / 8;
                int dy = y - lado / 2;
                if (dx * dx + dy * dy < (lado / 12) * (lado / 12)) {
                    terreno.setBarrier(x, y);
                }
            }
        }
        return terreno;
    }

    private static int contarQueimadas(byte[] estado) {
        int total = 0;
        for (byte s : estado) {
            if (s == BURNED) {
                total++;
            }
        }
        return total;
    }
}
