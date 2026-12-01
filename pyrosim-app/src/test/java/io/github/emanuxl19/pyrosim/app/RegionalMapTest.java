package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegionalMapTest {

    private static FireDetection foco(double lat, double lon) {
        return new FireDetection(lat, lon, LocalDateTime.of(2026, 11, 24, 17, 0), "NOAA-21", "", null);
    }

    @Test
    void osAneisTemOMesmoCentroDoQuadroEUmCabeDentroDoOutro() {
        GeoGrid quadro = MapArea.MANAUS.grid;
        GeoGrid perto = RegionalMap.Ring.NEAR.grid;
        GeoGrid longe = RegionalMap.Ring.FAR.grid;

        assertThat(perto.width() * perto.cellSizeMeters()).isEqualTo(300_000f);
        assertThat(longe.width() * longe.cellSizeMeters()).as("até 1.000 km de Manaus").isEqualTo(2_000_000f);
        for (GeoGrid g : List.of(perto, longe)) {
            assertThat(g.centerLatitude()).isEqualTo(quadro.centerLatitude());
            assertThat(g.centerLongitude()).isEqualTo(quadro.centerLongitude());
        }
        assertThat(longe.south()).isLessThan(perto.south());
        assertThat(longe.north()).isGreaterThan(perto.north());
        assertThat(longe.west()).isLessThan(perto.west());
        assertThat(longe.east()).as("passa de 51° W: o Pará dos focos de novembro").isGreaterThan(-51.0);
        assertThat(RegionalMap.Ring.FAR.inner()).isEqualTo(RegionalMap.Ring.NEAR);
        assertThat(RegionalMap.Ring.NEAR.inner()).isNull();
    }

    @Test
    void cadaFocoFicaNoAnelMaisDeDentroQueOContemForaDoQuadro() {
        GeoGrid quadro = MapArea.MANAUS.grid;
        double lat = quadro.centerLatitude();
        double lon = quadro.centerLongitude();
        FireDetection noQuadro = foco(lat, lon);
        FireDetection a100km = foco(lat, lon + 0.9);
        FireDetection a600km = foco(lat, lon + 5.4);
        FireDetection a1100km = foco(lat, lon + 9.9);

        RegionalMap.Split split = RegionalMap.split(List.of(noQuadro, a100km, a600km, a1100km), quadro);

        assertThat(split.near()).containsExactly(a100km);
        assertThat(split.far()).containsExactly(a600km);
        // em colunas (fase 36): os 176 mil focos do anel de longe não ficam como objetos
        assertThat(split.near()).isInstanceOf(io.github.emanuxl19.pyrosim.geo.DetectionColumns.class);
        assertThat(split.far()).isInstanceOf(io.github.emanuxl19.pyrosim.geo.DetectionColumns.class);
    }

    @Test
    void malhaDeCadaAnelTemUmBuracoComUmaCelulaDeSobraNaBorda() {
        // o filtro recebe o centro de cada quadrado da malha. No anel de longe, o de 300 km ocupa 75 células de 4 km,
        // dos vértices 212 a 287 no eixo de 500: o quadrado 212-213 (centro 212,5) fica, o 213-214 sai
        var buracoLonge = RegionalMap.hole(RegionalMap.Ring.FAR.grid, RegionalMap.Ring.NEAR.grid);
        assertThat(buracoLonge.skip(249.5f, 249.5f)).isTrue();
        assertThat(buracoLonge.skip(213.5f, 249.5f)).isTrue();
        assertThat(buracoLonge.skip(212.5f, 249.5f)).as("o quadrado da borda fica, para não abrir fresta").isFalse();
        assertThat(buracoLonge.skip(285.5f, 285.5f)).isTrue();
        assertThat(buracoLonge.skip(286.5f, 249.5f)).isFalse();
        assertThat(buracoLonge.skip(249.5f, 212.5f)).isFalse();
        assertThat(buracoLonge.skip(10.5f, 249.5f)).isFalse();

        // no anel de perto, o quadro de 61,44 km tem 102,4 células de 600 m: 249,5 - 51,2 + 1 = 199,3
        var buracoPerto = RegionalMap.hole(RegionalMap.Ring.NEAR.grid, MapArea.MANAUS.grid);
        assertThat(buracoPerto.skip(249.5f, 249.5f)).isTrue();
        assertThat(buracoPerto.skip(199.5f, 249.5f)).isTrue();
        assertThat(buracoPerto.skip(198.5f, 249.5f)).isFalse();
        assertThat(MapArea.MANAUS.grid.width() * MapArea.MANAUS.grid.cellSizeMeters()).isCloseTo(61_440f,
                within(0.5f));
    }
}
