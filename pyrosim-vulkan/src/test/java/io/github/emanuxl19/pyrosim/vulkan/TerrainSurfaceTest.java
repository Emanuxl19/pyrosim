package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Landscape;
import org.junit.jupiter.api.Test;

class TerrainSurfaceTest {

    @Test
    void semClassesOCombustivelViraPorcentagemEBarreiraViraAgua() {
        var terreno = Landscape.flat(3, 1, 30f, 0.25f, 0f);
        terreno.setFuel(1, 0, 0.904f);
        terreno.setBarrier(2, 0);

        byte[] superficie = TerrainSurface.encode(terreno, null, null);

        assertThat(superficie).containsExactly((byte) (TerrainSurface.FUEL_BASE + 25),
                (byte) (TerrainSurface.FUEL_BASE + 90), (byte) TerrainSurface.WATER);
    }

    @Test
    void comAsClassesDoWorldCoverCadaCelulaGuardaOTipoDeCobertura() {
        var terreno = Landscape.flat(7, 1, 30f, 0.5f, 0f);
        byte[] classes = {10, 30, 50, 80, 95, 100, 0};

        byte[] superficie = TerrainSurface.encode(terreno, classes, null);

        assertThat(superficie).containsExactly((byte) TerrainSurface.FOREST, (byte) TerrainSurface.GRASS,
                (byte) TerrainSurface.URBAN, (byte) TerrainSurface.WATER, (byte) TerrainSurface.MANGROVE,
                (byte) TerrainSurface.MOSS, (byte) (TerrainSurface.FUEL_BASE + 50));
    }

    @Test
    void queimadoObservadoPorFuncaoDaOMesmoQueAMascara() {
        var terreno = Landscape.flat(3, 1, 30f, 1f, 0f);
        byte[] classes = {10, 30, 80};

        byte[] porMascara = TerrainSurface.encode(terreno, classes, new boolean[] {true, false, true});
        byte[] porFuncao = TerrainSurface.encodeWithObserved(terreno, classes, i -> i != 1);

        assertThat(porFuncao).containsExactly(porMascara);
    }

    @Test
    void ruasEZonasDoOsmPorCimaDaCoberturaComAPonteSobreAAgua() {
        var terreno = Landscape.flat(5, 1, 30f, 1f, 0f);
        terreno.setBarrier(3, 0);
        terreno.setBarrier(4, 0);
        byte[] superficie = TerrainSurface.encode(terreno, new byte[] {50, 10, 30, 80, 80},
                new boolean[] {true, false, false, false, false});
        // rua na cidade, via principal na floresta, zona no pasto, ponte e zona sobre a água
        byte[] osm = {3, 4, 1, 4, 1};

        TerrainSurface.overlayOsm(superficie, osm);

        assertThat(superficie[0] & 0x7F).isEqualTo(TerrainSurface.ROAD);
        assertThat(superficie[0] & TerrainSurface.OBSERVED).as("o bit do observado fica").isNotZero();
        assertThat(superficie[1]).isEqualTo((byte) TerrainSurface.MAJOR_ROAD);
        assertThat(superficie[2]).isEqualTo((byte) TerrainSurface.ZONE);
        assertThat(superficie[3]).as("ponte").isEqualTo((byte) TerrainSurface.MAJOR_ROAD);
        assertThat(superficie[4]).as("zona não cobre a água").isEqualTo((byte) TerrainSurface.WATER);
    }

    @Test
    void queimadoObservadoLigaOBitAlto() {
        var terreno = Landscape.flat(2, 1, 30f, 1f, 0f);

        byte[] superficie = TerrainSurface.encode(terreno, new byte[] {10, 30}, new boolean[] {false, true});

        assertThat(superficie[0]).isEqualTo((byte) TerrainSurface.FOREST);
        assertThat(superficie[1] & 0x7F).isEqualTo(TerrainSurface.GRASS);
        assertThat(superficie[1] & TerrainSurface.OBSERVED).isEqualTo(TerrainSurface.OBSERVED);
    }
}
