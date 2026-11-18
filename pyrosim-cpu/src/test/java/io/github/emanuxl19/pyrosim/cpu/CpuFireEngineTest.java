package io.github.emanuxl19.pyrosim.cpu;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.FireSimulationContract;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;

class CpuFireEngineTest extends FireSimulationContract {

    @Override
    protected FireSimulation criar(Landscape terreno, Weather tempo, SpreadParameters params, long semente) {
        return new CpuFireEngine(terreno, tempo, params, semente);
    }
}
