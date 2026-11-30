package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import io.github.emanuxl19.pyrosim.geo.OsmXml;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingBundleTest {

    private static final int CELULAS = 500 * 500;
    private static final int QUADRADOS_SEM_BURACO = 499 * 499 * 6;

    /** Um anel plano, todo de floresta (classe 10 do WorldCover), sem focos, com 10 m só na célula (0, 0). */
    private static RegionalMap anel(RegionalMap.Ring ring) {
        GeoGrid g = ring.grid;
        byte[] cobertura = new byte[g.width() * g.height()];
        Arrays.fill(cobertura, (byte) 10);
        Landscape terreno = Landscape.flat(g.width(), g.height(), g.cellSizeMeters(), 1f, 0f);
        terreno.setElevation(0, 0, 10f);
        return RegionalMap.of(ring, terreno, cobertura, List.of());
    }

    private static Surroundings osDois() {
        return new Surroundings(anel(RegionalMap.Ring.NEAR), anel(RegionalMap.Ring.FAR), true);
    }

    @Test
    void osDoisAneisSaemComSuperficieEstradasLugaresEMalhaComBuraco() throws IOException {
        List<GeoGrid> pedidas = new ArrayList<>();
        byte[] umaEstrada = new byte[CELULAS];
        umaEstrada[123] = 4;
        List<OsmXml.Place> perto = List.of(new OsmXml.Place("Itacoatiara", "town", -3.14, -58.44));
        List<OsmXml.Place> longe = List.of(new OsmXml.Place("Santarém", "city", -2.44, -54.71));
        RingBundle.Roads estradas = grid -> {
            pedidas.add(grid);
            return new OsmMap.Regional(umaEstrada.clone(), grid == RegionalMap.Ring.NEAR.grid ? perto : longe);
        };
        Surroundings aneis = osDois();

        RingBundle b = RingBundle.of(aneis, MapArea.MANAUS.grid, estradas, 8f);

        assertThat(pedidas).containsExactly(RegionalMap.Ring.NEAR.grid, RegionalMap.Ring.FAR.grid);
        assertThat(b.nearSurface()).hasSize(CELULAS);
        assertThat(b.farSurface()).hasSize(CELULAS);
        assertThat(b.nearSurface()[123] & 0x7F).isEqualTo(TerrainSurface.MAJOR_ROAD);
        assertThat(b.farSurface()[123] & 0x7F).isEqualTo(TerrainSurface.MAJOR_ROAD);
        assertThat(b.nearPlaces()).isEqualTo(perto);
        assertThat(b.farPlaces()).isEqualTo(longe);
        // cada malha tem o buraco onde fica a de dentro: o quadro simulado no de 300 km, o de 300 km no de 2.000 km
        assertThat(b.nearMesh().indexCount()).isPositive().isLessThan(QUADRADOS_SEM_BURACO)
                .isEqualTo(aneis.near().mesh(MapArea.MANAUS.grid, 8f).indexCount());
        assertThat(b.farMesh().indexCount()).isPositive().isLessThan(QUADRADOS_SEM_BURACO)
                .isEqualTo(aneis.far().mesh(RegionalMap.Ring.NEAR.grid, 8f).indexCount())
                .isNotEqualTo(aneis.far().mesh(MapArea.MANAUS.grid, 8f).indexCount());
        // a célula (0, 0) tem 10 m: a malha sai com o exagero pedido
        assertThat(b.nearMesh().vertices()[1]).isEqualTo(80f);
        assertThat(b.farMesh().vertices()[1]).isEqualTo(80f);
    }

    @Test
    void semAsEstradasOsAneisSaemSoComACobertura() throws IOException {
        RingBundle b = RingBundle.of(osDois(), MapArea.MANAUS.grid, null, 8f);

        RegionalMap perto = b.rings().near();
        assertThat(b.nearSurface()).isEqualTo(TerrainSurface.encode(perto.landscape, perto.landCover, null));
        assertThat(b.nearPlaces()).isNull();
        assertThat(b.farPlaces()).isNull();
    }

    @Test
    void estradaQueFalhaNaoDerrubaOAnel() throws IOException {
        RingBundle b = RingBundle.of(osDois(), MapArea.MANAUS.grid, grid -> {
            throw new IOException("Overpass fora do ar");
        }, 8f);

        RegionalMap longe = b.rings().far();
        assertThat(b.farSurface()).isEqualTo(TerrainSurface.encode(longe.landscape, longe.landCover, null));
        assertThat(b.nearPlaces()).isNull();
        assertThat(b.nearMesh()).isNotNull();
    }

    @Test
    void semOAnelDeLongeSoODePerto() throws IOException {
        RingBundle b = RingBundle.of(new Surroundings(anel(RegionalMap.Ring.NEAR), null, true), MapArea.MANAUS.grid,
                null, 8f);

        assertThat(b.nearMesh()).isNotNull();
        assertThat(b.farSurface()).isNull();
        assertThat(b.farMesh()).isNull();
        assertThat(b.farPlaces()).isNull();
    }
}
