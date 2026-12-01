package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.List;
import org.junit.jupiter.api.Test;

class MonthLoaderTest {

    @Test
    void osAneisQueChegamDepoisEntramNumCarregadorNovoSemMudarOAntigo() {
        Landscape terreno = Landscape.flat(4, 4, 30f, 1f, 0f);
        MonthLoader semAneis = new MonthLoader(MapArea.MANAUS, terreno, new byte[16], null, null, null,
                SpreadMode.DAILY);
        RegionalMap perto = RegionalMap.of(RegionalMap.Ring.NEAR, Landscape.flat(2, 2, 600f, 1f, 0f), new byte[4],
                List.of());
        Surroundings aneis = new Surroundings(perto, null, true);

        MonthLoader comAneis = semAneis.withRings(aneis);

        assertThat(comAneis.rings()).isSameAs(aneis);
        assertThat(semAneis.rings()).isNull();
    }
}
