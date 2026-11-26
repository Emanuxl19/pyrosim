package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Landscape;
import org.junit.jupiter.api.Test;

class TerrainSurfaceTest {

    @Test
    void combustivelViraPorcentagemEBarreiraViraAgua() {
        var terreno = Landscape.flat(3, 1, 30f, 0.25f, 0f);
        terreno.setFuel(1, 0, 0.904f);
        terreno.setBarrier(2, 0);

        byte[] superficie = TerrainSurface.encode(terreno, null, null);

        assertThat(superficie).containsExactly((byte) 25, (byte) 90, (byte) TerrainSurface.WATER);
    }

    @Test
    void barreiraUrbanaNaoEhAguaEOQueimadoObservadoLigaOBitAlto() {
        var terreno = Landscape.flat(3, 1, 30f, 1f, 0f);
        terreno.setBarrier(0, 0);
        terreno.setBarrier(1, 0);

        byte[] superficie = TerrainSurface.encode(terreno, new boolean[] {true, false, true},
                new boolean[] {false, false, true});

        assertThat(superficie[0]).isEqualTo((byte) TerrainSurface.URBAN);
        assertThat(superficie[1]).isEqualTo((byte) TerrainSurface.WATER);
        // célula com combustível marcada urbana: o combustível vale, a marca só pinta barreiras
        assertThat(superficie[2] & 0x7F).isEqualTo(100);
        assertThat(superficie[2] & TerrainSurface.OBSERVED).isEqualTo(TerrainSurface.OBSERVED);
    }
}
