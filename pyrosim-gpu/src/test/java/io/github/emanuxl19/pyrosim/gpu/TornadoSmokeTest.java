package io.github.emanuxl19.pyrosim.gpu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoBackend;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.TornadoRuntime;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.common.TornadoDevice;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** Sondagem do ambiente: o TornadoVM enxerga a GPU e roda um kernel simples? */
class TornadoSmokeTest {

    static void scale(FloatArray a, FloatArray b, FloatArray c) {
        for (@Parallel int i = 0; i < c.getSize(); i++) {
            c.set(i, a.get(i) * TornadoMath.exp(b.get(i)));
        }
    }

    static void scaleDouble(FloatArray a, FloatArray b, FloatArray c) {
        for (@Parallel int i = 0; i < c.getSize(); i++) {
            c.set(i, (float) (a.get(i) * Math.exp((double) b.get(i))));
        }
    }

    @Test
    void listaOsDispositivos() {
        TornadoRuntime runtime = TornadoRuntimeProvider.getTornadoRuntime();
        for (int b = 0; b < runtime.getNumBackends(); b++) {
            TornadoBackend backend = runtime.getBackend(b);
            for (int d = 0; d < backend.getNumDevices(); d++) {
                TornadoDevice device = backend.getDevice(d);
                System.out.printf("backend %d %s | device %d: %s | %s | %s | CUs=%d | mem=%d MB%n",
                        b, backend.getName(), d, device.getDeviceName(), device.getDescription(),
                        device.getDeviceType(), device.getPhysicalDevice().getDeviceMaxComputeUnits(),
                        device.getMaxGlobalMemory() / (1024 * 1024));
                System.out.println("  info: " + device.getPhysicalDevice().getDeviceInfo());
            }
        }
        System.out.println("default: " + runtime.getDefaultDevice().getDeviceName());
        assertThat(runtime.getNumBackends()).isPositive();
    }

    @Test
    void rodaUmKernelFloat() throws Exception {
        runKernel(false);
    }

    @Test
    void rodaUmKernelDouble() throws Exception {
        runKernel(true);
    }

    private static void runKernel(boolean usaDouble) throws Exception {
        int n = 1024;
        FloatArray a = new FloatArray(n);
        FloatArray b = new FloatArray(n);
        FloatArray c = new FloatArray(n);
        for (int i = 0; i < n; i++) {
            a.set(i, i * 0.5f);
            b.set(i, (i % 7) * 0.1f);
        }
        TaskGraph graph = new TaskGraph("s" + (usaDouble ? "d" : "f"))
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, a, b);
        graph = usaDouble
                ? graph.task("t0", TornadoSmokeTest::scaleDouble, a, b, c)
                : graph.task("t0", TornadoSmokeTest::scale, a, b, c);
        graph.transferToHost(DataTransferMode.EVERY_EXECUTION, c);

        long t0 = System.nanoTime();
        try (TornadoExecutionPlan plan = new TornadoExecutionPlan(graph.snapshot())) {
            plan.execute();
        }
        System.out.printf("kernel %s: %.1f ms (inclui compilação)%n", usaDouble ? "double" : "float",
                (System.nanoTime() - t0) / 1e6);
        for (int i = 0; i < n; i++) {
            assertThat(c.get(i)).isCloseTo((float) (a.get(i) * Math.exp(b.get(i))), within(1e-3f * (1 + c.get(i))));
        }
    }
}
