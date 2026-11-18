package io.github.emanuxl19.pyrosim.gpu;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.FireSimulationContract;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.BeforeAll;

class GpuFireEngineTest extends FireSimulationContract {

    @BeforeAll
    static void exigeGpu() {
        assumeTrue(GpuSupport.isAvailable(), GpuSupport::describe);
    }

    @Override
    protected FireSimulation criar(Landscape terreno, Weather tempo, SpreadParameters params, long semente) {
        return new GpuFireEngine(terreno, tempo, params, semente);
    }
}
