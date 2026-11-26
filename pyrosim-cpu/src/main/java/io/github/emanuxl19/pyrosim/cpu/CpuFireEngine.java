package io.github.emanuxl19.pyrosim.cpu;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.CounterRng;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.SpreadRule;
import io.github.emanuxl19.pyrosim.core.Weather;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Motor em Java puro: o construtor cria a versão de uma thread (a referência) e {@link #parallel} a que divide
 * as linhas da grade entre os núcleos.
 * <p>
 * Usa double buffering: cada passo lê só {@code current} e escreve só {@code next}, e no fim os dois trocam
 * de papel. Assim nenhuma célula enxerga um vizinho que já mudou no mesmo passo, e o resultado não depende
 * da ordem de varredura. É isso, junto com o sorteio sem estado, que deixa a versão paralela idêntica bit a bit
 * à de uma thread.
 */
public final class CpuFireEngine implements FireSimulation {

    private final Landscape landscape;
    private Weather weather;
    private final SpreadParameters params;
    private final long seed;
    private final boolean parallel;

    private byte[] current;
    private byte[] next;
    private long stepCount;

    public CpuFireEngine(Landscape landscape, Weather weather, SpreadParameters params, long seed) {
        this(landscape, weather, params, seed, false);
    }

    private CpuFireEngine(Landscape landscape, Weather weather, SpreadParameters params, long seed, boolean parallel) {
        this.landscape = Objects.requireNonNull(landscape, "landscape");
        this.weather = Objects.requireNonNull(weather, "weather");
        this.params = Objects.requireNonNull(params, "params");
        this.seed = seed;
        this.parallel = parallel;
        this.current = landscape.initialState();
        this.next = new byte[current.length];
    }

    /** Versão que calcula as linhas em paralelo, no pool comum do ForkJoin. Mesmo resultado da de uma thread. */
    public static CpuFireEngine parallel(Landscape landscape, Weather weather, SpreadParameters params, long seed) {
        return new CpuFireEngine(landscape, weather, params, seed, true);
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
        int stepIndex = (int) stepCount;
        if (parallel) {
            IntStream.range(0, landscape.height()).parallel().forEach(y -> updateRow(y, stepIndex));
        } else {
            for (int y = 0; y < landscape.height(); y++) {
                updateRow(y, stepIndex);
            }
        }

        byte[] swap = current;
        current = next;
        next = swap;
        stepCount++;
    }

    /** Lê só {@code current} e escreve só a linha y de {@code next}: linhas diferentes podem rodar em threads diferentes. */
    private void updateRow(int y, int stepIndex) {
        int width = landscape.width();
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

    @Override
    public void snapshotInto(byte[] target) {
        if (target.length != current.length) {
            throw new IllegalArgumentException("array com " + target.length + " posições para " + current.length
                    + " células");
        }
        System.arraycopy(current, 0, target, 0, current.length);
    }

    @Override
    public void restore(byte[] state, long stepCount) {
        if (state.length != current.length) {
            throw new IllegalArgumentException(
                    "estado com " + state.length + " células para uma grade de " + current.length);
        }
        System.arraycopy(state, 0, current, 0, state.length);
        this.stepCount = stepCount;
    }

    @Override
    public void setWeather(Weather weather) {
        this.weather = Objects.requireNonNull(weather, "weather");
    }
}
