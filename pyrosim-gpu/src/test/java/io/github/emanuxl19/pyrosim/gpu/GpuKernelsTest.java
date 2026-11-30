package io.github.emanuxl19.pyrosim.gpu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.SpreadRule;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.Test;
import uk.ac.manchester.tornado.api.types.arrays.ByteArray;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * A fórmula do kernel é uma cópia em float do SpreadRule (a GPU não tem double). Este teste roda o código do
 * kernel na própria JVM, sem GPU, e compara com o SpreadRule em milhares de células e parâmetros aleatórios.
 */
class GpuKernelsTest {

    private static final int LADO = 24;

    @Test
    void probabilidadeDoKernelBateComASpreadRuleEmCenariosAleatorios() {
        int comparadas = 0;
        int comFogoPorPerto = 0;
        for (int cenario = 0; cenario < 40; cenario++) {
            var terreno = terrenoAleatorio(cenario);
            byte[] estado = estadoAleatorio(cenario);
            var tempo = new Weather(entre(-8, 8, cenario, 1), entre(-8, 8, cenario, 2), entre(0.3f, 1.6f, cenario, 8));
            var params = new SpreadParameters(entre(0.05f, 1, cenario, 3), entre(0, 3, cenario, 4),
                    entre(0, 0.3f, cenario, 5), entre(0, 5, cenario, 6), entre(0.05f, 1, cenario, 7));

            ByteArray estadoGpu = ByteArray.fromArray(estado);
            FloatArray fuel = camada(terreno, terreno::fuel);
            FloatArray moisture = camada(terreno, terreno::moisture);
            FloatArray elevation = camada(terreno, terreno::elevation);
            FloatArray parametros = GpuKernels.packParams(terreno, tempo, params);

            for (int y = 0; y < LADO; y++) {
                for (int x = 0; x < LADO; x++) {
                    float cpu = SpreadRule.ignitionProbability(x, y, estado, terreno, tempo, params);
                    float gpu = GpuKernels.ignitionProbability(
                            x, y, LADO, LADO, estadoGpu, fuel, moisture, elevation, parametros);
                    assertThat(gpu).as("cenário %d, célula (%d, %d)", cenario, x, y).isCloseTo(cpu, within(1e-5f));
                    comparadas++;
                    if (cpu > 0f) {
                        comFogoPorPerto++;
                    }
                }
            }
        }
        assertThat(comparadas).isEqualTo(40 * LADO * LADO);
        // a maioria das comparações tem de ter p > 0, senão o teste só confirmaria zeros
        assertThat(comFogoPorPerto).isGreaterThan(comparadas / 3);
    }

    /** Uma camada do terreno num {@code FloatArray} próprio, como o kernel recebe. */
    private static FloatArray camada(Landscape terreno, java.util.function.IntToDoubleFunction valor) {
        FloatArray a = new FloatArray(terreno.cellCount());
        for (int i = 0; i < terreno.cellCount(); i++) {
            a.set(i, (float) valor.applyAsDouble(i));
        }
        return a;
    }

    private static Landscape terrenoAleatorio(int cenario) {
        var terreno = Landscape.flat(LADO, LADO, entre(5, 30, cenario, 10), 1f, 0f);
        for (int y = 0; y < LADO; y++) {
            for (int x = 0; x < LADO; x++) {
                int i = y * LADO + x;
                terreno.setFuel(x, y, CounterRng.uniform(cenario, 11, i));
                terreno.setMoisture(x, y, CounterRng.uniform(cenario, 12, i));
                terreno.setElevation(x, y, entre(-40, 40, cenario, 1000 + i));
            }
        }
        return terreno;
    }

    /** 40% intactas, 35% queimando, 15% queimadas, 10% barreira. */
    private static byte[] estadoAleatorio(int cenario) {
        byte[] estado = new byte[LADO * LADO];
        for (int i = 0; i < estado.length; i++) {
            float r = CounterRng.uniform(cenario, 13, i);
            estado[i] = r < 0.40f ? CellState.UNBURNED
                    : r < 0.75f ? CellState.BURNING
                    : r < 0.90f ? CellState.BURNED
                    : CellState.NON_BURNABLE;
        }
        return estado;
    }

    private static float entre(float min, float max, int cenario, int canal) {
        return min + (max - min) * CounterRng.uniform(cenario, 14, canal);
    }
}
