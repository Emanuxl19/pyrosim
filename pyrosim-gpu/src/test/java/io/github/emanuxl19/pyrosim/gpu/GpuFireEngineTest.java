package io.github.emanuxl19.pyrosim.gpu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.FireSimulationContract;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GpuFireEngineTest extends FireSimulationContract {

    @BeforeAll
    static void exigeGpu() {
        assumeTrue(GpuSupport.isAvailable(), GpuSupport::describe);
    }

    @Override
    protected FireSimulation criar(Landscape terreno, Weather tempo, SpreadParameters params, long semente) {
        return new GpuFireEngine(terreno, tempo, params, semente);
    }

    @Test
    void prepararEmSegundoPlanoNaoMudaOResultado() {
        Landscape terreno = io.github.emanuxl19.pyrosim.core.TestLandscapes.varied(64);
        Weather tempo = new Weather(3f, 1f);

        try (GpuFireEngine preparado = new GpuFireEngine(terreno, tempo, REALISTA, 7L);
             GpuFireEngine direto = new GpuFireEngine(terreno, tempo, REALISTA, 7L)) {
            preparado.prepareInBackground();
            preparado.ignite(32, 32);
            direto.ignite(32, 32);
            for (int i = 0; i < 20; i++) {
                preparado.step();
                direto.step();
            }
            byte[] a = new byte[terreno.cellCount()];
            byte[] b = new byte[terreno.cellCount()];
            preparado.snapshotInto(a);
            direto.snapshotInto(b);

            assertThat(a).containsExactly(b);
            assertThat(preparado.stepCount()).isEqualTo(20);
        }
    }

    @Test
    void oMotorUsaAsCamadasDoTerrenoSemCopiar() {
        Landscape terreno = Landscape.flat(32, 16, 30f, 0.7f, 0.2f);

        try (GpuFireEngine motor = new GpuFireEngine(terreno, Weather.calm(), SpreadParameters.DEFAULT, 1L)) {
            assertThat(motor.layers()).hasSize(3);
            assertThat(motor.layers().get(0).getSegment().address())
                    .isEqualTo(terreno.fuelWithRoom().address() + Landscape.HEADER_ROOM);
            assertThat(motor.layers().get(1).getSegment().address())
                    .isEqualTo(terreno.moistureWithRoom().address() + Landscape.HEADER_ROOM);
            assertThat(motor.layers().get(2).getSegment().address())
                    .isEqualTo(terreno.elevationWithRoom().address() + Landscape.HEADER_ROOM);
            assertThat(motor.layers().get(0).getSize()).isEqualTo(terreno.cellCount());
        }
    }
}
