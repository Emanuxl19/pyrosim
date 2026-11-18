package io.github.emanuxl19.pyrosim.app;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForecastSkillTest {

    private final GeoGrid grade = new GeoGrid(-3.387, -59.848, 4, 1, 30f);

    private FireDetection focoNaCelula(int x) {
        return new FireDetection(grade.latitudeOf(0), grade.longitudeOf(x), LocalDateTime.of(2023, 10, 9, 17, 0),
                "NOAA-20", "CAREIRO", null);
    }

    @Test
    void comparaAcertosComAFracaoQueimadaDaAreaQueimavel() {
        // 4 células: queimada, queimando, intacta, água; a área queimável são 3, das quais 2 queimaram
        byte[] estado = {BURNED, BURNING, UNBURNED, NON_BURNABLE};
        var focos = List.of(focoNaCelula(0), focoNaCelula(2), focoNaCelula(2), focoNaCelula(1));

        var skill = ForecastSkill.evaluate(estado, grade, focos);

        assertThat(skill.hits()).isEqualTo(2);
        assertThat(skill.detections()).isEqualTo(4);
        assertThat(skill.hitRate()).isCloseTo(0.5, within(1e-12));
        assertThat(skill.burnedFraction()).isCloseTo(2.0 / 3, within(1e-12));
        // razão < 1: os focos caíram menos na área queimada do que cairiam ao acaso
        assertThat(skill.ratio()).isCloseTo(0.75, within(1e-12));
    }

    @Test
    void semFocosARazaoEhZero() {
        var skill = ForecastSkill.evaluate(new byte[] {BURNED, UNBURNED, UNBURNED, UNBURNED}, grade, List.of());

        assertThat(skill.ratio()).isZero();
    }
}
