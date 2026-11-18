package io.github.emanuxl19.pyrosim.cpu;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.SpreadRule;
import io.github.emanuxl19.pyrosim.core.Weather;
import java.util.Objects;

/**
 * Motor de referência em Java puro, com uma thread.
 * <p>
 * Usa double buffering: cada passo lê só {@code current} e escreve só {@code next}, e no fim os dois trocam
 * de papel. Assim nenhuma célula enxerga um vizinho que já mudou no mesmo passo, e o resultado não depende
 * da ordem de varredura.
 */
public final class CpuFireEngine implements FireSimulation {

    private final Landscape landscape;
    private final Weather weather;
    private final SpreadParameters params;
    private final long seed;

    private byte[] current;
    private byte[] next;
    private long stepCount;

    public CpuFireEngine(Landscape landscape, Weather weather, SpreadParameters params, long seed) {
        this.landscape = Objects.requireNonNull(landscape, "landscape");
        this.weather = Objects.requireNonNull(weather, "weather");
        this.params = Objects.requireNonNull(params, "params");
        this.seed = seed;
        this.current = landscape.initialState();
        this.next = new byte[current.length];
    }

    @Override
    public boolean ignite(int x, int y) {
        int i = landscape.index(x, y);
        if (current[i] != CellState.UNBURNED) {
            return false;
        }
        current[i] = CellState.BURNING;
        return true;
    }

    @Override
    public void step() {
        int width = landscape.width();
        int height = landscape.height();
        int stepIndex = (int) stepCount;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                byte state = current[i];
                if (state == CellState.BURNING) {
                    next[i] = CellState.BURNED;
                } else if (state == CellState.UNBURNED) {
                    float p = SpreadRule.ignitionProbability(x, y, current, landscape, weather, params);
                    // o gerador não tem estado: pular o sorteio quando p = 0 não muda os números das outras células
                    boolean ignites = p > 0f && CounterRng.uniform(seed, stepIndex, i) < p;
                    next[i] = ignites ? CellState.BURNING : CellState.UNBURNED;
                } else {
                    next[i] = state;
                }
            }
        }

        byte[] swap = current;
        current = next;
        next = swap;
        stepCount++;
    }

    @Override
    public void reset() {
        current = landscape.initialState();
        stepCount = 0;
    }

    @Override
    public long stepCount() {
        return stepCount;
    }

    @Override
    public byte stateAt(int x, int y) {
        return current[landscape.index(x, y)];
    }

    @Override
    public byte[] snapshot() {
        return current.clone();
    }
}
