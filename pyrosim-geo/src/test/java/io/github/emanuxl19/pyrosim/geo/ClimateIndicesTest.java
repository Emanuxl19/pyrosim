package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class ClimateIndicesTest {

    // mesmo formato do oni.ascii.txt do CPC/NOAA
    private static final String ONI = """
             SEAS  YR   TOTAL   ANOM
              DJF 2026  26.31  -0.18
              MJJ 2026  29.02   1.39
              ASO 2026  29.23   2.46
            """;

    // mesmo formato dos índices mensais da PSL/NOAA (tna.data): anos, 12 meses por linha, -99.99 sem dado
    private static final String TNA = """
              1948         2026
             2025     0.66    0.41    0.25    0.06    0.12    0.11    0.32    0.42    0.35    0.31    0.47    0.25
             2026     0.24    0.38    0.04    0.07    0.14    0.13    0.43    0.64    0.64  -99.99  -99.99  -99.99
              -99.99
              TNA Tropical Northern Atlantic Index
            """;

    @Test
    void oniPorTrimestreEAno() {
        var oni = ClimateIndices.parseOni(ONI);

        assertThat(oni.get("MJJ 2026")).isEqualTo(1.39);
        assertThat(oni.get("ASO 2026")).isEqualTo(2.46);
        assertThat(oni).hasSize(3);
    }

    @Test
    void indiceMensalDaPslIgnoraSemDadoEOsRodapes() {
        var tna = ClimateIndices.parseMonthly(TNA);

        assertThat(tna.get(YearMonth.of(2026, 3))).isEqualTo(0.04);
        assertThat(tna.get(YearMonth.of(2025, 12))).isEqualTo(0.25);
        assertThat(tna).doesNotContainKey(YearMonth.of(2026, 10));
        assertThat(tna).hasSize(12 + 9);
    }

    @Test
    void mediaDeMesesDoAno() {
        var tna = ClimateIndices.parseMonthly(TNA);

        // maio a julho de 2026: (0,14 + 0,13 + 0,43) / 3
        assertThat(ClimateIndices.mean(tna, 2026, 5, 7)).isCloseTo(0.70 / 3, within(1e-12));
        assertThatThrownBy(() -> ClimateIndices.mean(tna, 2026, 9, 11)).isInstanceOf(IllegalArgumentException.class);
    }
}
