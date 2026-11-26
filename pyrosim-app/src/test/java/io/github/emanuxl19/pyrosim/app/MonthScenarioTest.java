package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class MonthScenarioTest {

    private static OpenMeteoDaily.Day dia(int dia) {
        return new OpenMeteoDaily.Day(LocalDate.of(2026, 11, dia), 33, 50, 0);
    }

    @Test
    void mesCorrenteVaiAteOUltimoDiaSeguidoDoEra5() {
        LocalDate primeiro = LocalDate.of(2026, 11, 1);

        // o ERA5 tem de 1 a 21; o 22 em diante ainda não saiu
        assertThat(MonthScenario.contiguousDays(List.of(dia(1), dia(2), dia(3)), primeiro)).isEqualTo(3);
        // um buraco no meio corta ali: o replay precisa de dias seguidos
        assertThat(MonthScenario.contiguousDays(List.of(dia(1), dia(2), dia(4)), primeiro)).isEqualTo(2);
        assertThat(MonthScenario.contiguousDays(List.of(dia(2)), primeiro)).isZero();
        assertThat(MonthScenario.contiguousDays(List.of(), primeiro)).isZero();
    }
}
