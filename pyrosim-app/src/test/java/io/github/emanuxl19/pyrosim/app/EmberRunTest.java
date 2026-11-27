package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.core.rothermel.ArrivalTime;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.core.rothermel.Firebrand;
import io.github.emanuxl19.pyrosim.core.rothermel.FuelModel;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class EmberRunTest {

    private static final int N = 81;
    private static final float CELL = 30;
    private static final double FEET = 0.3048;

    @Test
    void coberturaESombraPorClasse() {
        EmberRun.Cover c = EmberRun.cover(new byte[] {10, 95, 30, 40, 90, 20, 50, 80});

        assertThat(c.height[0]).isEqualTo(RothermelRun.FOREST_CANOPY_HEIGHT_METERS);
        assertThat(c.open[0]).isFalse();
        assertThat(c.shade[0]).isEqualTo(RothermelRun.FOREST_CANOPY_COVER);
        assertThat(c.height[1]).isEqualTo(c.height[0]);
        for (int k = 2; k <= 4; k++) {
            assertThat(c.height[k]).isEqualTo(FuelModel.ANDERSON_1.depthFeet() * FEET);
            assertThat(c.open[k]).isTrue();
            assertThat(c.shade[k]).isZero();
        }
        assertThat(c.height[5]).isEqualTo(FuelModel.ANDERSON_6.depthFeet() * FEET);
        assertThat(c.height[6]).isZero();
        assertThat(c.height[7]).isZero();
    }

    @Test
    void brasasDoMesSaemDaChamaDoDiaEDoVentoA20Pes() {
        Landscape plano = Landscape.flat(3, 1, CELL, 1, 0);
        plano.setBarrier(2, 0);
        byte[] classes = {30, 10, 30};
        RothermelRun.Terrain t = RothermelRun.terrain(plano, classes, RothermelRun.Fuels.BASE, null);
        EmberRun.Cover c = EmberRun.cover(classes);
        DeadMoisture seco = new DeadMoisture(0.07, 0.08, 0.09);
        RothermelRun.DayRates dia = new RothermelRun.DayRates(t, seco, new Weather(2.3f, 0));

        EmberRun.MonthEmbers e = new EmberRun.MonthEmbers(t, c, new RothermelRun.DayRates[] {dia},
                new DeadMoisture[] {seco}, new double[] {34});

        assertThat(e.maxDistance(0, 0)).isEqualTo(Firebrand.surfaceFireMaxDistance(dia.flameLength(0),
                dia.windTwentyFoot(), FuelModel.ANDERSON_1.depthFeet() * FEET, true)).isPositive();
        assertThat(e.maxDistance(1, 0)).as("folhiço sob a copa").isLessThan(e.maxDistance(0, 0) / 5);
        assertThat(e.azimuth(0)).isCloseTo(Math.PI / 2, within(1e-12));
        assertThat(e.ignitionProbability(0, 0)).isEqualTo(Firebrand.ignitionProbability(34, 0, 0.07));
        assertThat(e.ignitionProbability(1, 0)).isLessThan(e.ignitionProbability(0, 0));
        assertThat(e.ignitionProbability(2, 0)).as("barreira").isZero();
        assertThat(e.maxDistance(2, 0)).isZero();
    }

    @Test
    void linhaRetaQueAtravessaUmaCelulaMarcadaSemContarAsPontas() {
        boolean[] marca = new boolean[N * N];
        marca[10 * N + 12] = true;

        assertThat(EmberRun.crosses(10 * N + 10, 10 * N + 15, N, marca)).isTrue();
        assertThat(EmberRun.crosses(10 * N + 10, 10 * N + 12, N, marca)).as("a ponta não conta").isFalse();
        assertThat(EmberRun.crosses(11 * N + 10, 11 * N + 15, N, marca)).as("a linha de cima").isFalse();
        assertThat(EmberRun.crosses(9 * N + 10, 13 * N + 14, N, marca)).as("diagonal que passa ao lado").isFalse();
        assertThat(EmberRun.crosses(8 * N + 10, 12 * N + 14, N, marca)).as("diagonal sobre a marca").isTrue();
    }

    @Test
    void linhaQuePassaPelaQuinaDeUmaCelulaTambemConta() {
        // de (10, 10) a (12, 11): a linha y = 10 + (x − 10)/2 cruza a célula (11, 10) entre x = 10,5 e 11
        boolean[] marca = new boolean[N * N];
        marca[10 * N + 11] = true;

        assertThat(EmberRun.crosses(10 * N + 10, 11 * N + 12, N, marca)).isTrue();
    }

    @Test
    void comBrasasOFogoDoCapimPulaAViaSemBrasasNao() {
        // capim seco, vento de 3 m/s para leste, uma via de uma célula na coluna 45 e o foco na coluna 40
        Landscape plano = Landscape.flat(N, N, CELL, 1, 0);
        byte[] classes = new byte[N * N];
        Arrays.fill(classes, (byte) 30);
        boolean[] via = new boolean[N * N];
        for (int y = 0; y < N; y++) {
            via[y * N + 45] = true;
        }
        RothermelRun.Terrain t = RothermelRun.terrain(plano, classes, RothermelRun.Fuels.BASE, via);
        EmberRun.Cover c = EmberRun.cover(classes);
        DeadMoisture[] seco = {new DeadMoisture(0.06, 0.07, 0.08)};
        Weather[] leste = {new Weather(3, 0)};
        int foco = 40 * N + 40;

        ArrivalTime.Season sem = EmberRun.season(t, c, seco, new double[] {35}, leste, d -> new int[] {foco},
                EmberRun.BURN_HOURS, 0, 1);
        ArrivalTime.Season com = EmberRun.season(t, c, seco, new double[] {35}, leste, d -> new int[] {foco},
                EmberRun.BURN_HOURS, 16, 1);

        assertThat(eastOf(sem.burned(), 45)).isZero();
        assertThat(eastOf(com.burned(), 45)).isPositive();
        assertThat(com.spotTargets()).isNotEmpty();
        boolean pulou = false;
        for (int k = 0; k < com.spotTargets().length; k++) {
            pulou |= EmberRun.crosses(com.spotSources()[k], com.spotTargets()[k], N, via);
        }
        assertThat(pulou).isTrue();
    }

    @Test
    void aTemporadaAndaAsHorasDeQueimaRecebidas() {
        // capim seco e vento fraco para leste: a cabeça anda velocidade × B, e o fogo para na coluna que ela alcança
        Landscape plano = Landscape.flat(N, N, CELL, 1, 0);
        byte[] classes = new byte[N * N];
        Arrays.fill(classes, (byte) 30);
        RothermelRun.Terrain t = RothermelRun.terrain(plano, classes, RothermelRun.Fuels.BASE, null);
        EmberRun.Cover c = EmberRun.cover(classes);
        DeadMoisture[] seco = {new DeadMoisture(0.10, 0.11, 0.12)};
        Weather[] leste = {new Weather(1, 0)};
        int foco = 40 * N + 10;
        double cabeca = new RothermelRun.DayRates(t, seco[0], leste[0]).rate(foco, Math.PI / 2);

        for (double b : new double[] {0.5, 1}) {
            ArrivalTime.Season s = EmberRun.season(t, c, seco, new double[] {35}, leste, d -> new int[] {foco}, b, 0,
                    1);
            int alcance = 0;
            while (s.burned()[foco + alcance + 1]) {
                alcance++;
            }
            assertThat(alcance).isEqualTo((int) (cabeca * b * 3600 / CELL));
        }
    }

    private static int eastOf(boolean[] burned, int column) {
        int n = 0;
        for (int i = 0; i < burned.length; i++) {
            n += burned[i] && i % N > column ? 1 : 0;
        }
        return n;
    }
}
