package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import org.junit.jupiter.api.Test;

class MapAreaTest {

    @Test
    void careiroEhAGradeDasFasesAnteriores() {
        assertThat(MapArea.CAREIRO.grid).isEqualTo(new GeoGrid(RealScenario.CAREIRO_LATITUDE,
                RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f));
    }

    @Test
    void quadroDeManausContemCareiroEACidadeComAsMesmasCelulasDe30m() {
        GeoGrid manaus = MapArea.MANAUS.grid;
        GeoGrid careiro = MapArea.CAREIRO.grid;

        assertThat(manaus.cellSizeMeters()).isEqualTo(careiro.cellSizeMeters());
        assertThat(manaus.south()).isLessThan(careiro.south());
        assertThat(manaus.north()).isGreaterThan(careiro.north());
        assertThat(manaus.west()).isLessThan(careiro.west());
        assertThat(manaus.east()).isGreaterThan(careiro.east());
        // centro de Manaus e o Encontro das Águas
        assertThat(manaus.cellOf(-3.119, -60.022)).isPresent();
        assertThat(manaus.cellOf(-3.137, -59.890)).isPresent();
        // atravessa os 3° S e os 60° W: quatro blocos do WorldCover
        assertThat(WorldCover.tileNames(manaus.south(), manaus.north(), manaus.west(), manaus.east())).hasSize(4);
    }

    @Test
    void celulasDentroDeOutraGradeSaoAsDoCentroNaCaixaDela() {
        var dentro = MapArea.MANAUS.cellsInside(MapArea.CAREIRO.grid);
        GeoGrid manaus = MapArea.MANAUS.grid;

        int contagem = 0;
        for (int i = 0; i < manaus.width() * manaus.height(); i++) {
            contagem += dentro.test(i) ? 1 : 0;
        }
        // as grades não estão alinhadas: 511 a 513 células em cada direção
        assertThat(contagem).isBetween(511 * 511, 513 * 513);
        var centroDeCareiro = manaus.cellOf(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE).orElseThrow();
        assertThat(dentro.test(centroDeCareiro.y() * manaus.width() + centroDeCareiro.x())).isTrue();
        assertThat(dentro.test(0)).isFalse();
    }
}
