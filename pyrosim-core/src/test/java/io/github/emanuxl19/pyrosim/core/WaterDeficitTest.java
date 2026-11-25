package io.github.emanuxl19.pyrosim.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class WaterDeficitTest {

    private static final double E = WaterDeficit.EVAPOTRANSPIRATION_MM_PER_DAY;

    @Test
    void semChuvaODeficitCresceUmaEvapotranspiracaoPorDia() {
        double[] deficit = WaterDeficit.daily(new double[10], 0);

        // 100 mm por mês: 1.200 mm por ano, 3,29 mm por dia
        assertThat(E).isCloseTo(1200 / 365.25, within(1e-12));
        for (int d = 0; d < 10; d++) {
            assertThat(deficit[d]).isCloseTo((d + 1) * E, within(1e-9));
        }
    }

    @Test
    void chuvaDesfazODeficitMasEleNuncaFicaNegativo() {
        // 3 dias secos, 5 mm, 50 mm, 1 dia seco
        double[] deficit = WaterDeficit.daily(new double[] {0, 0, 0, 5, 50, 0}, 0);

        assertThat(deficit[2]).isCloseTo(3 * E, within(1e-9));
        assertThat(deficit[3]).isCloseTo(4 * E - 5, within(1e-9));
        // 50 mm passam do déficit acumulado: o solo enche e o déficit volta a zero
        assertThat(deficit[4]).isZero();
        assertThat(deficit[5]).isCloseTo(E, within(1e-9));
    }

    @Test
    void comecaDoDeficitInicialDado() {
        assertThat(WaterDeficit.daily(new double[] {0}, 100)[0]).isCloseTo(100 + E, within(1e-9));
    }
}
