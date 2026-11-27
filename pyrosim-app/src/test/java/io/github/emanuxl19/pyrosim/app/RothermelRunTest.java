package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.assertj.core.api.Assertions.withinPercentage;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.core.rothermel.FuelModel;
import io.github.emanuxl19.pyrosim.core.rothermel.SurfaceFire;
import io.github.emanuxl19.pyrosim.core.rothermel.WindAdjustment;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RothermelRunTest {

    private static final int N = 101;
    private static final float CELL = 30;

    @Test
    void combustivelPorClasseDoWorldCover() {
        RothermelRun.Fuels base = RothermelRun.Fuels.BASE;

        assertThat(RothermelRun.fuelOf(10, base)).isSameAs(FuelModel.ANDERSON_8);
        assertThat(RothermelRun.fuelOf(95, base)).isSameAs(FuelModel.ANDERSON_8);
        assertThat(RothermelRun.fuelOf(20, base)).isSameAs(FuelModel.ANDERSON_6);
        for (int grass : new int[] {30, 40, 90}) {
            assertThat(RothermelRun.fuelOf(grass, base)).isSameAs(FuelModel.ANDERSON_1);
            assertThat(RothermelRun.fuelOf(grass, RothermelRun.Fuels.GRASS_3)).isSameAs(FuelModel.ANDERSON_3);
        }
        for (int none : new int[] {0, 50, 60, 70, 80, 100}) {
            assertThat(RothermelRun.fuelOf(none, base)).isSameAs(FuelModel.NONE);
        }
        assertThat(RothermelRun.fuelOf(10, RothermelRun.Fuels.FOREST_9)).isSameAs(FuelModel.ANDERSON_9);
        assertThat(RothermelRun.fuelOf((byte) 10, RothermelRun.Fuels.GRASS_3)).isSameAs(FuelModel.ANDERSON_8);
    }

    @Test
    void declividadeEDirecaoMorroAcimaDeUmPlano() {
        // sobe 10% para leste e 20% para norte, em qualquer célula, inclusive na borda
        Landscape plano = Landscape.flat(5, 4, CELL, 1, 0);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 5; x++) {
                plano.setElevation(x, y, (float) (0.1 * x * CELL + 0.2 * y * CELL));
            }
        }

        RothermelRun.Terrain t = RothermelRun.terrain(plano, grass(5 * 4), RothermelRun.Fuels.BASE, null);

        for (int c : new int[] {0, 7, 19}) {
            assertThat(t.slopeTan[c]).isCloseTo(Math.hypot(0.1, 0.2), within(1e-5));
            assertThat(t.upslopeAzimuth[c]).isCloseTo(Math.atan2(0.1, 0.2), within(1e-5));
        }
    }

    @Test
    void barreiraSemCombustivelEViaBloqueiamEOVentoSoEAbrigadoNaFloresta() {
        Landscape terreno = Landscape.flat(4, 1, CELL, 1, 0);
        terreno.setBarrier(3, 0);
        byte[] classes = {10, 30, 50, 30};
        boolean[] via = {false, true, false, false};

        RothermelRun.Terrain t = RothermelRun.terrain(terreno, classes, RothermelRun.Fuels.BASE, via);

        assertThat(t.blocked).containsExactly(false, true, true, true);
        assertThat(t.windFactor[0]).isEqualTo(WindAdjustment.factor(RothermelRun.FOREST_CANOPY_COVER,
                RothermelRun.FOREST_CANOPY_HEIGHT_METERS, RothermelRun.FOREST_CROWN_RATIO,
                FuelModel.ANDERSON_8.depthFeet() * 0.3048));
        assertThat(t.windFactor[1]).isEqualTo(WindAdjustment.factor(0, 0, 0,
                FuelModel.ANDERSON_1.depthFeet() * 0.3048));
        assertThat(t.windFactor[0]).isLessThan(t.windFactor[1] / 2);
    }

    @Test
    void velocidadeDoDiaEADoRothermelNaCelula() {
        Landscape encosta = Landscape.flat(3, 3, CELL, 1, 0);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                encosta.setElevation(x, y, (float) (0.3 * x * CELL));
            }
        }
        RothermelRun.Terrain t = RothermelRun.terrain(encosta, grass(9), RothermelRun.Fuels.BASE, null);
        DeadMoisture seco = new DeadMoisture(0.06, 0.07, 0.08);
        // vento de 10 m: 2,3 m/s para o norte
        RothermelRun.DayRates rates = new RothermelRun.DayRates(t, seco, new Weather(0, 2.3f));

        double midflame = WindAdjustment.tenMeterToTwentyFoot(2.3f) * t.windFactor[4];
        SurfaceFire.Spread s = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0, midflame, 0, t.slopeTan[4],
                t.upslopeAzimuth[4]);
        assertThat(rates.rate(4, 1.0)).isCloseTo(s.rateAt(1.0), withinPercentage(1e-4));
        assertThat(rates.rate(4, 1.0)).as("na segunda vez, da memória")
                .isCloseTo(s.rateAt(1.0), withinPercentage(1e-4));
    }

    @Test
    void temporadaSinteticaDeCapimComVentoParaLeste() {
        Landscape plano = Landscape.flat(N, N, CELL, 1, 0);
        RothermelRun.Terrain t = RothermelRun.terrain(plano, grass(N * N), RothermelRun.Fuels.BASE, null);
        int center = 50 * N + 50;
        DeadMoisture[] seco = {new DeadMoisture(0.08, 0.09, 0.10)};
        Weather[] leste = {new Weather(1.5f, 0)};

        boolean[][] burned = RothermelRun.simulate(t, seco, leste, d -> new int[] {center}, new double[] {1, 2});

        int curto = count(burned[0]);
        int longo = count(burned[1]);
        assertThat(curto).isGreaterThan(1);
        assertThat(longo).isGreaterThan(curto);
        assertThat(extent(burned[1], 50, 1)).as("mais para leste que para oeste")
                .isGreaterThan(extent(burned[1], 50, -1));
        byte[] state = RothermelRun.state(burned[1]);
        assertThat(state[center]).isEqualTo(CellState.BURNED);
        assertThat(count(state)).isEqualTo(longo);
    }

    @Test
    void chuvaForteNoDiaSoQueimaOFoco() {
        Landscape plano = Landscape.flat(N, N, CELL, 1, 0);
        RothermelRun.Terrain t = RothermelRun.terrain(plano, grass(N * N), RothermelRun.Fuels.BASE, null);
        int center = 50 * N + 50;

        boolean[][] burned = RothermelRun.simulate(t, new DeadMoisture[] {DeadMoisture.afternoon(35, 40, 10)},
                new Weather[] {new Weather(3, 0)}, d -> new int[] {center}, new double[] {12});

        assertThat(count(burned[0])).isEqualTo(1);
    }

    private static byte[] grass(int cells) {
        byte[] classes = new byte[cells];
        Arrays.fill(classes, (byte) 30);
        return classes;
    }

    private static int count(boolean[] burned) {
        int n = 0;
        for (boolean b : burned) {
            n += b ? 1 : 0;
        }
        return n;
    }

    private static int count(byte[] state) {
        int n = 0;
        for (byte b : state) {
            n += b == CellState.BURNED ? 1 : 0;
        }
        return n;
    }

    /** Quantas células queimadas seguidas, a partir do centro da linha {@code row}, no sentido {@code dx}. */
    private static int extent(boolean[] burned, int row, int dx) {
        int n = 0;
        for (int x = 50 + dx; x >= 0 && x < N && burned[row * N + x]; x += dx) {
            n++;
        }
        return n;
    }
}
