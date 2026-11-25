package io.github.emanuxl19.pyrosim.gpu;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.ByteArray;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/**
 * Código que o TornadoVM compila para a GPU.
 * <p>
 * É a mesma regra do {@code SpreadRule}, reescrita em float: a Intel UHD não tem precisão dupla, e o SpreadRule
 * calcula exp e pow em double. O {@code GpuKernelsTest} compara as duas versões. O sorteio não precisa de cópia:
 * o {@link CounterRng} só usa inteiros, então o kernel chama o mesmo código da CPU e tira os mesmos números.
 */
final class GpuKernels {

    // posições no FloatArray de parâmetros, que não muda durante a simulação
    static final int WIND_X = 0;
    static final int WIND_Y = 1;
    static final int P0 = 2;
    static final int ALPHA = 3;
    static final int K_WIND = 4;
    static final int K_SLOPE = 5;
    static final int DIAGONAL_FACTOR = 6;
    static final int CELL_SIZE = 7;
    static final int MOISTURE_FACTOR = 8;
    static final int PARAM_COUNT = 9;

    // o float mais próximo de √2, o mesmo valor que (float) Math.sqrt(2) dá na CPU
    private static final float SQRT_2 = 1.4142135f;

    private GpuKernels() {
    }

    static FloatArray packParams(Landscape landscape, Weather weather, SpreadParameters params) {
        FloatArray packed = new FloatArray(PARAM_COUNT);
        packed.set(P0, params.p0());
        packed.set(ALPHA, params.alpha());
        packed.set(K_WIND, params.kWind());
        packed.set(K_SLOPE, params.kSlope());
        packed.set(DIAGONAL_FACTOR, params.diagonalFactor());
        packed.set(CELL_SIZE, landscape.cellSizeMeters());
        packWeather(packed, weather);
        return packed;
    }

    /** Grava vento e fator de umidade no vetor de parâmetros, que vai para a GPU a cada passo. */
    static void packWeather(FloatArray packed, Weather weather) {
        packed.set(WIND_X, weather.windX());
        packed.set(WIND_Y, weather.windY());
        packed.set(MOISTURE_FACTOR, weather.moistureFactor());
    }

    /** Um passo inteiro: cada célula (x, y) vira uma thread da GPU. Lê só {@code current}, escreve só {@code next}. */
    static void step(ByteArray current, ByteArray next, FloatArray fuel, FloatArray moisture, FloatArray elevation,
                     FloatArray params, IntArray stepIndex, int width, int height, long seed) {
        int step = stepIndex.get(0);
        for (@Parallel int y = 0; y < height; y++) {
            for (@Parallel int x = 0; x < width; x++) {
                int i = y * width + x;
                byte state = current.get(i);
                byte result = state;
                if (state == CellState.BURNING) {
                    result = CellState.BURNED;
                } else if (state == CellState.UNBURNED) {
                    float p = ignitionProbability(x, y, width, height, current, fuel, moisture, elevation, params);
                    if (p > 0f && CounterRng.uniform(seed, step, i) < p) {
                        result = CellState.BURNING;
                    }
                }
                next.set(i, result);
            }
        }
    }

    /** Equivalente float de {@code SpreadRule.ignitionProbability}. */
    static float ignitionProbability(int x, int y, int width, int height, ByteArray state, FloatArray fuel,
                                     FloatArray moisture, FloatArray elevation, FloatArray params) {
        int i = y * width + x;
        float probability = 0f;
        if (state.get(i) == CellState.UNBURNED) {
            float wetness = TornadoMath.min(1f, moisture.get(i) * params.get(MOISTURE_FACTOR));
            float survival = 1f;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx;
                    int ny = y + dy;
                    boolean neighbor = (dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < width && ny < height;
                    if (neighbor && state.get(ny * width + nx) == CellState.BURNING) {
                        int n = ny * width + nx;
                        boolean diagonal = dx != 0 && dy != 0;
                        float distance = diagonal ? SQRT_2 : 1f;
                        // d̂ aponta do vizinho para a candidata: (−dx, −dy) / distância
                        float windAlong = -(params.get(WIND_X) * dx + params.get(WIND_Y) * dy) / distance;
                        float slope = (elevation.get(i) - elevation.get(n)) / (params.get(CELL_SIZE) * distance);
                        float fd = diagonal ? params.get(DIAGONAL_FACTOR) : 1f;
                        survival *= 1f - neighborProbability(fuel.get(i), wetness, windAlong, slope, fd, params);
                    }
                }
            }
            probability = 1f - survival;
        }
        return probability;
    }

    /** Equivalente float de {@code SpreadRule.neighborProbability}. */
    static float neighborProbability(float fuel, float moisture, float windAlong, float slope, float fd,
                                     FloatArray params) {
        float p = fd * params.get(P0) * fuel * TornadoMath.pow(1f - moisture, params.get(ALPHA))
                * TornadoMath.exp(params.get(K_WIND) * windAlong)
                * TornadoMath.exp(params.get(K_SLOPE) * slope);
        return TornadoMath.min(1f, TornadoMath.max(0f, p));
    }
}
