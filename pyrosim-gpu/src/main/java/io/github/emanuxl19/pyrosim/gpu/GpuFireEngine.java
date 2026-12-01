package io.github.emanuxl19.pyrosim.gpu;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.TornadoExecutionResult;
import uk.ac.manchester.tornado.api.TornadoProfilerResult;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.enums.ProfilerMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.types.arrays.ByteArray;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;
import uk.ac.manchester.tornado.api.types.arrays.TornadoNativeArray;

/**
 * Motor que roda o passo na GPU pelo TornadoVM.
 * <p>
 * O estado oficial fica no host: a cada passo ele vai para a GPU, o kernel escreve o próximo estado num segundo
 * buffer, que volta para o host e é copiado sobre o atual. Assim {@link #ignite}, {@link #reset} e
 * {@link #restore} são simples escritas na memória do host. Terreno e parâmetros vão para a GPU uma vez só.
 * <p>
 * Segura memória da GPU: feche com {@link #close()}.
 */
public final class GpuFireEngine implements FireSimulation, AutoCloseable {

    private static final AtomicInteger GRAPH_IDS = new AtomicInteger();

    private final Landscape landscape;
    private final int cellCount;
    private final ByteArray current;
    private final ByteArray next;
    private final IntArray stepIndex;
    private final FloatArray packed;
    private final List<FloatArray> layers;
    // trava privada: um synchronized no próprio motor deixaria qualquer código de fora travar nele
    private final Object preparationLock = new Object();
    private CompletableFuture<Void> preparing;
    private final TornadoExecutionPlan plan;
    private final boolean profiling;
    private long stepCount;
    private GpuStepProfile lastProfile;

    public GpuFireEngine(Landscape landscape, Weather weather, SpreadParameters params, long seed) {
        this(landscape, weather, params, seed, false);
    }

    /** Versão que registra, a cada passo, quanto tempo foi do kernel e quanto das transferências. */
    public static GpuFireEngine profiled(Landscape landscape, Weather weather, SpreadParameters params, long seed) {
        return new GpuFireEngine(landscape, weather, params, seed, true);
    }

    private GpuFireEngine(Landscape landscape, Weather weather, SpreadParameters params, long seed, boolean profiling) {
        this.profiling = profiling;
        this.landscape = Objects.requireNonNull(landscape, "landscape");
        Objects.requireNonNull(weather, "weather");
        Objects.requireNonNull(params, "params");
        this.cellCount = landscape.cellCount();
        this.current = ByteArray.fromArray(landscape.initialState());
        this.next = new ByteArray(cellCount);
        this.stepIndex = new IntArray(1);
        // as camadas do terreno sem cópia (fase 34): o FloatArray usa a memória do Landscape, com o cabeçalho na folga
        FloatArray fuel = shallow(landscape.fuelWithRoom());
        FloatArray moisture = shallow(landscape.moistureWithRoom());
        FloatArray elevation = shallow(landscape.elevationWithRoom());
        this.layers = List.of(fuel, moisture, elevation);
        this.packed = GpuKernels.packParams(landscape, weather, params);

        // os parâmetros (36 bytes) vão a cada passo: setWeather troca vento e umidade entre um passo e outro
        TaskGraph graph = new TaskGraph("pyrosim" + GRAPH_IDS.incrementAndGet())
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, fuel, moisture, elevation)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, current, stepIndex, packed)
                .task("step", GpuKernels::step, current, next, fuel, moisture, elevation, packed, stepIndex,
                        landscape.width(), landscape.height(), seed)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, next);
        this.plan = new TornadoExecutionPlan(graph.snapshot());
        if (profiling) {
            plan.withProfiler(ProfilerMode.SILENT);
        }
    }

    @Override
    public boolean ignite(int x, int y) {
        int i = landscape.index(x, y);
        if (current.get(i) != CellState.UNBURNED) {
            return false;
        }
        current.set(i, CellState.BURNING);
        return true;
    }

    /** Compila o kernel numa linha de fundo ({@code withPreCompilation}); o primeiro passo espera ela terminar. */
    @Override
    public void prepareInBackground() {
        synchronized (preparationLock) {
            if (preparing == null) {
                preparing = CompletableFuture.runAsync(plan::withPreCompilation);
            }
        }
    }

    /** Espera a compilação em segundo plano; se ela falhou, o passo compila como antes. */
    private void awaitPreparation() {
        CompletableFuture<Void> pending;
        synchronized (preparationLock) {
            pending = preparing;
            preparing = null;
        }
        if (pending != null) {
            try {
                pending.join();
            } catch (CompletionException e) {
                System.out.println("a compilacao do kernel em segundo plano falhou; o passo compila: " + e.getCause());
            }
        }
    }

    @Override
    public void step() {
        awaitPreparation();
        stepIndex.set(0, (int) stepCount);
        TornadoExecutionResult result = plan.execute();
        if (profiling) {
            TornadoProfilerResult p = result.getProfilerResult();
            lastProfile = new GpuStepProfile(p.getDeviceKernelTime(), p.getDeviceWriteTime(), p.getDeviceReadTime(),
                    p.getTotalTime(), p.getTotalBytesCopyIn(), p.getTotalBytesCopyOut());
        }
        MemorySegment.copy(next.getSegment(), 0, current.getSegment(), 0, cellCount);
        stepCount++;
    }

    /**
     * Um {@code FloatArray} sobre uma camada do terreno, sem copiar: o cabeçalho do TornadoVM ({@code ARRAY_HEADER}
     * bytes) fica no fim da folga, colado nos dados.
     */
    static FloatArray shallow(MemorySegment withRoom) {
        long header = TornadoNativeArray.ARRAY_HEADER;
        if (header > Landscape.HEADER_ROOM) {
            throw new IllegalStateException("o cabeçalho do TornadoVM (" + header + " bytes) não cabe na folga do terreno ("
                    + Landscape.HEADER_ROOM + ")");
        }
        return FloatArray.fromSegmentShallow(withRoom.asSlice(Landscape.HEADER_ROOM - header));
    }

    /** O combustível, a umidade e o relevo como o kernel os lê. */
    List<FloatArray> layers() {
        return layers;
    }

    /** Perfil do último passo, ou {@code null} se o motor não foi criado com {@link #profiled}. */
    public GpuStepProfile lastProfile() {
        return lastProfile;
    }

    @Override
    public void reset() {
        load(landscape.initialState());
        stepCount = 0;
    }

    @Override
    public long stepCount() {
        return stepCount;
    }

    @Override
    public byte stateAt(int x, int y) {
        return current.get(landscape.index(x, y));
    }

    @Override
    public byte[] snapshot() {
        return current.toHeapArray();
    }

    /** Copia do segmento nativo direto para o array, sem o array intermediário do {@code toHeapArray}. */
    @Override
    public void snapshotInto(byte[] target) {
        if (target.length != cellCount) {
            throw new IllegalArgumentException("array com " + target.length + " posições para " + cellCount + " células");
        }
        MemorySegment.copy(current.getSegment(), 0, MemorySegment.ofArray(target), 0, cellCount);
    }

    @Override
    public void restore(byte[] state, long stepCount) {
        if (state.length != cellCount) {
            throw new IllegalArgumentException("estado com " + state.length + " células para uma grade de " + cellCount);
        }
        load(state);
        this.stepCount = stepCount;
    }

    @Override
    public void setWeather(Weather weather) {
        GpuKernels.packWeather(packed, Objects.requireNonNull(weather, "weather"));
    }

    /** Libera a memória que o plano de execução reservou na GPU. */
    @Override
    public void close() {
        awaitPreparation();
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException("falha ao liberar a memória da GPU", e);
        }
    }

    private void load(byte[] state) {
        MemorySegment.copy(MemorySegment.ofArray(state), 0, current.getSegment(), 0, cellCount);
    }
}
