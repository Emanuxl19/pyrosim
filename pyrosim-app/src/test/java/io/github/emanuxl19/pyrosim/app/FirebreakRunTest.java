package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class FirebreakRunTest {

    @Test
    void contaAsCelulasDeAceiroQueOFogoEncostou() {
        GeoGrid grade = new GeoGrid(-3.3, -59.9, 6, 6, 30f);
        byte[] osm = new byte[36];
        for (int y = 0; y < 6; y++) {
            osm[y * 6 + 3] = OsmMap.ROAD;
        }
        Firebreaks aceiro = Firebreaks.of(grade, Landscape.flat(6, 6, 30f, 0.8f, 0.2f), osm, Firebreaks.Roads.ALL);
        byte[] estado = new byte[36];
        // queimou (2, 0) e queima (2, 4): encostam nas células de via (3, 0), (3, 1), (3, 3), (3, 4) e (3, 5)
        estado[2] = CellState.BURNED;
        estado[4 * 6 + 2] = CellState.BURNING;
        // célula longe da via não conta
        estado[2 * 6] = CellState.BURNED;

        assertThat(FirebreakRun.touched(estado, aceiro, 6, 6)).isEqualTo(5);
    }

    @Test
    void iouSomadoJuntaOsPixelsDosMesesEMesVazioNaoValeUm() {
        // mês 1: 4 simulados, 6 observados, 2 em comum; mês 2: nada simulado nem observado
        BurnedAreaComparison cheio = new BurnedAreaComparison(4, 6, 2, 400, 600);
        BurnedAreaComparison vazio = new BurnedAreaComparison(0, 0, 0, 0, 0);
        BurnedAreaComparison outro = new BurnedAreaComparison(3, 1, 1, 300, 100);

        assertThat(FirebreakRun.pooledIou(List.of(cheio, vazio))).isEqualTo(2.0 / 8);
        assertThat(FirebreakRun.pooledIou(List.of(cheio, outro))).isEqualTo(3.0 / 11);
        assertThat(FirebreakRun.pooledIou(List.of(vazio))).isEqualTo(1.0);
    }

    @Test
    void mapaDaDiferencaSeparaAViaOQueOAceiroSalvouEOQueQueimouASo() {
        GeoGrid grade = new GeoGrid(-3.3, -59.9, 4, 1, 30f);
        byte[] osm = {0, OsmMap.ROAD, 0, 0};
        Firebreaks aceiro = Firebreaks.of(grade, Landscape.flat(4, 1, 30f, 0.8f, 0.2f), osm, Firebreaks.Roads.ALL);
        byte[] comAceiro = {CellState.BURNED, CellState.NON_BURNABLE, CellState.UNBURNED, CellState.BURNING};
        byte[] semAceiro = {CellState.BURNED, CellState.BURNED, CellState.BURNED, CellState.UNBURNED};

        assertThat(FirebreakRun.difference(comAceiro, semAceiro, aceiro)).containsExactly(
                FirebreakRun.SAME, FirebreakRun.FIREBREAK, FirebreakRun.SAVED, FirebreakRun.ONLY_WITH);
    }
}
