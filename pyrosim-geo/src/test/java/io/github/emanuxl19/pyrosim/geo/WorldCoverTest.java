package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class WorldCoverTest {

    @Test
    void caixaQueCruzaOs3GrausSulEOs60OesteTocaQuatroBlocos() {
        // Manaus e Careiro: de 3,48° a 2,92° S e de 60,22° a 59,66° W
        assertThat(WorldCover.tileNames(-3.48, -2.92, -60.22, -59.66))
                .containsExactlyInAnyOrder("S03W063", "S03W060", "S06W063", "S06W060");
    }

    @Test
    void caixaDentroDeUmBlocoTocaSoEle() {
        assertThat(WorldCover.tileNames(-3.46, -3.32, -59.92, -59.78)).containsExactly("S06W060");
    }

    @Test
    void bordaDoBlocoNaoPuxaOVizinho() {
        // termina exatamente em 3° S e começa exatamente em 60° W: o bloco ao norte e o a oeste não entram
        assertThat(WorldCover.tileNames(-3.5, -3.0, -60.0, -59.5)).containsExactly("S06W060");
    }

    @Test
    void mosaicoUsaOBlocoQueContemOCentroDaCaixa() {
        LandCoverSource floresta = (s, n, w, e) -> 10;
        LandCoverSource agua = (s, n, w, e) -> 80;
        LandCoverSource mosaico = WorldCover.mosaic(Map.of("S06W063", floresta, "S06W060", agua));

        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.05, -60.01)).isEqualTo(10);
        assertThat(mosaico.dominantClass(-3.2, -3.1, -59.99, -59.95)).isEqualTo(80);
        // caixas que atravessam a borda: vale o bloco do centro, não o do canto sudoeste (sempre a oeste)
        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.02, -59.99)).isEqualTo(10);
        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.01, -59.97)).isEqualTo(80);
        assertThatThrownBy(() -> mosaico.dominantClass(-2.9, -2.8, -59.99, -59.95))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S03W060");
    }
}
