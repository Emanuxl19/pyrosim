package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.core.rothermel.DeadMoisture;
import io.github.emanuxl19.pyrosim.core.rothermel.Firebrand;
import io.github.emanuxl19.pyrosim.core.rothermel.FuelModel;
import io.github.emanuxl19.pyrosim.core.rothermel.SurfaceFire;
import io.github.emanuxl19.pyrosim.core.rothermel.WindAdjustment;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import org.junit.jupiter.api.Test;

class AfternoonWindRunTest {

    private static final double FEET = 0.3048;

    @Test
    void aTardeDeCareiroEDas16As22HorasUtc() {
        // Careiro fica em UTC−4 o ano todo: 12 h locais = 16 h UTC; a hora das 18 h locais fica fora
        assertThat(AfternoonWindRun.WindHours.AFTERNOON.fromUtc).isEqualTo(16);
        assertThat(AfternoonWindRun.WindHours.AFTERNOON.toUtc).isEqualTo(22);
        assertThat(AfternoonWindRun.WindHours.DAY.fromUtc).isZero();
        assertThat(AfternoonWindRun.WindHours.DAY.toUtc).isEqualTo(24);
    }

    @Test
    void aGradeDeHorasDeQueimaGanhaMeiaHora() {
        assertThat(AfternoonWindRun.BURN_HOURS).containsExactly(0.5, 1, 2, 3, 4, 6, 8, 12);
    }

    @Test
    void escolheOMaiorEFicaComOPrimeiroNoEmpate() {
        assertThat(AfternoonWindRun.best(new double[] {0.2, 0.3, 0.3, 0.1})).isEqualTo(1);
        assertThat(AfternoonWindRun.best(new double[] {0.4, 0.3})).isZero();
        assertThat(AfternoonWindRun.best(new double[] {0.1, 0.3, 0.5})).isEqualTo(2);
    }

    @Test
    void oDiaSecoMedioSoUsaAUmidadeDosDiasSemChuvaForte() {
        DeadMoisture[] m = {new DeadMoisture(0.08, 0.09, 0.10), new DeadMoisture(0.35, 0.35, 0.35),
                new DeadMoisture(0.12, 0.13, 0.14), new DeadMoisture(0.20, 0.21, 0.22)};
        double[] chuva = {0, 20, 1, DeadMoisture.SOAKING_RAIN_MM};

        AfternoonWindRun.DryDay dia = AfternoonWindRun.DryDay.of(m, chuva, new double[] {30, 26, 34, 30},
                new double[] {2, 4, 3, 3});

        // a umidade é a dos dias 1 e 3 (a chuva do limite já encharca); vento e temperatura são a média de todos os
        // dias, como nas fases 24 e 25
        assertThat(dia.oneHour()).isCloseTo(0.10, within(1e-12));
        assertThat(dia.wind()).isCloseTo(3, within(1e-12));
        assertThat(dia.temperature()).isCloseTo(30, within(1e-12));
    }

    @Test
    void oDiaSecoMedioCalculaAFisicaDoCapimEDoFolhico() {
        AfternoonWindRun.DryDay dia = new AfternoonWindRun.DryDay(0.08, 3, 33);
        DeadMoisture seco = new DeadMoisture(0.08, 0.09, 0.10);
        double vinte = WindAdjustment.tenMeterToTwentyFoot(3);
        SurfaceFire.Spread capim = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0,
                vinte * WindAdjustment.factor(0, 0, 0, FuelModel.ANDERSON_1.depthFeet() * FEET), 0, 0, 0);
        SurfaceFire.Spread folhico = SurfaceFire.spread(FuelModel.ANDERSON_8, seco, 0, 0,
                vinte * WindAdjustment.factor(RothermelRun.FOREST_CANOPY_COVER, RothermelRun.FOREST_CANOPY_HEIGHT_METERS,
                        RothermelRun.FOREST_CROWN_RATIO, FuelModel.ANDERSON_8.depthFeet() * FEET), 0, 0, 0);

        assertThat(dia.grassRate()).isCloseTo(capim.headRate(), within(1e-12));
        assertThat(dia.litterRate()).isCloseTo(folhico.headRate(), within(1e-12));
        assertThat(dia.grassEmbers()).isCloseTo(Firebrand.surfaceFireMaxDistance(capim.flameLength(), vinte,
                FuelModel.ANDERSON_1.depthFeet() * FEET, true), within(1e-9));
        assertThat(dia.litterEmbers()).isCloseTo(Firebrand.surfaceFireMaxDistance(folhico.flameLength(), vinte,
                RothermelRun.FOREST_CANOPY_HEIGHT_METERS, false), within(1e-9));
        assertThat(dia.grassEmbers()).isGreaterThan(dia.litterEmbers());
    }

    @Test
    void noFogoFracoDoCapimACoberturaAbertaContaPelaMetade() {
        // a altura crítica de Albini passa a do leito de 1 pé e a cobertura não pesa, a não ser com o capim perto da
        // umidade de extinção (12%), quando a chama fica abaixo de uns 15 cm
        AfternoonWindRun.DryDay fraco = new AfternoonWindRun.DryDay(0.118, 2, 30);
        DeadMoisture umido = new DeadMoisture(0.118, 0.128, 0.138);
        double vinte = WindAdjustment.tenMeterToTwentyFoot(2);
        double chama = SurfaceFire.spread(FuelModel.ANDERSON_1, umido, 0, 0,
                vinte * WindAdjustment.factor(0, 0, 0, FuelModel.ANDERSON_1.depthFeet() * FEET), 0, 0, 0).flameLength();
        double aberta = Firebrand.surfaceFireMaxDistance(chama, vinte, FuelModel.ANDERSON_1.depthFeet() * FEET, true);
        double fechada = Firebrand.surfaceFireMaxDistance(chama, vinte, FuelModel.ANDERSON_1.depthFeet() * FEET, false);

        assertThat(aberta).isNotCloseTo(fechada, within(1e-3));
        assertThat(fraco.grassEmbers()).isCloseTo(aberta, within(1e-9));
    }

    @Test
    void escolheOBPeloIouDosPixelsSomadosSoNosMesesDoTreino() {
        // B 0: 3 / (5 + 8 − 3) = 0,30; B 1: 6 / (9 + 8 − 6) = 0,55; B 2: 7 / (29 + 8 − 7) = 0,23; o 3º mês fica fora
        BurnedAreaComparison[][] meses = {
                {new BurnedAreaComparison(4, 6, 2, 0, 0), new BurnedAreaComparison(6, 6, 4, 0, 0),
                        new BurnedAreaComparison(20, 6, 5, 0, 0)},
                {new BurnedAreaComparison(1, 2, 1, 0, 0), new BurnedAreaComparison(3, 2, 2, 0, 0),
                        new BurnedAreaComparison(9, 2, 2, 0, 0)},
                {new BurnedAreaComparison(0, 100, 0, 0, 0), new BurnedAreaComparison(0, 100, 0, 0, 0),
                        new BurnedAreaComparison(100, 100, 100, 0, 0)}};

        assertThat(AfternoonWindRun.chooseBurnHours(meses, new int[] {0, 2})).isEqualTo(1);
        assertThat(AfternoonWindRun.chooseBurnHours(meses, new int[] {0, 3})).isEqualTo(2);
    }

    @Test
    void somaOsSaltosDoIntervaloPorSementeEDivideOsMetrosPelasBrasas() {
        EmberRun.Jumps[][] meses = {
                {new EmberRun.Jumps(10, 500, 2, 1), new EmberRun.Jumps(20, 1000, 4, 1)},
                {new EmberRun.Jumps(30, 900, 0, 2), new EmberRun.Jumps(10, 300, 2, 0)},
                {new EmberRun.Jumps(1000, 1, 1000, 1000), new EmberRun.Jumps(0, 0, 0, 0)}};

        double[] total = AfternoonWindRun.jumpTotals(meses, new int[] {0, 2});

        // por semente: 35 brasas, 1.350 m somados (média 1.350 / 35), 4 vias, 2 de água
        assertThat(total[0]).isCloseTo(35, within(1e-12));
        assertThat(total[1]).isCloseTo(1350.0 / 35, within(1e-12));
        assertThat(total[2]).isCloseTo(4, within(1e-12));
        assertThat(total[3]).isCloseTo(2, within(1e-12));
    }

    @Test
    void semBrasaNenhumaADistanciaMediaEZero() {
        EmberRun.Jumps[][] meses = {{new EmberRun.Jumps(0, 0, 0, 0)}};

        assertThat(AfternoonWindRun.jumpTotals(meses, new int[] {0, 1})).containsExactly(0, 0, 0, 0);
    }

    @Test
    void contaOsMesesEmQueABrasaDoCapimPassaAVia() {
        // capim seco com vento de 3 m/s passa; com 0,3 m/s não; com o morto acima da extinção não há fogo
        AfternoonWindRun.DryDay[] meses = {new AfternoonWindRun.DryDay(0.08, 3, 33),
                new AfternoonWindRun.DryDay(0.08, 0.3, 33), new AfternoonWindRun.DryDay(0.30, 3, 33)};

        assertThat(meses[0].grassEmbers()).isGreaterThan(45);
        assertThat(AfternoonWindRun.crossingMonths(meses, 45)).isEqualTo(1);
        assertThat(AfternoonWindRun.crossingMonths(meses, meses[0].grassEmbers())).isEqualTo(1);
        assertThat(AfternoonWindRun.crossingMonths(meses, 0)).isEqualTo(3);
    }

    @Test
    void mediaDoIouEDaAreaDasSementes() {
        BurnedAreaComparison[] sementes = {new BurnedAreaComparison(1, 2, 1, 100, 50),
                new BurnedAreaComparison(3, 2, 1, 300, 50)};

        // IoU 1 / 2 e 1 / 4: média 0,375; área média 200 ha
        assertThat(AfternoonWindRun.seedMean(sementes)).containsExactly(0.375, 200.0);
    }

    @Test
    void mostraOBDaFase24SoQuandoEleNaoFoiOEscolhido() {
        assertThat(AfternoonWindRun.shownBurnHours(0, 2)).containsExactly(0, 2);
        assertThat(AfternoonWindRun.shownBurnHours(2, 2)).containsExactly(2);
    }

    @Test
    void achaOValorNaGradeEReclamaDoQueNaoEsta() {
        assertThat(AfternoonWindRun.indexOf(AfternoonWindRun.BURN_HOURS, 2)).isEqualTo(2);
        assertThat(AfternoonWindRun.indexOf(AfternoonWindRun.BURN_HOURS, 0.5)).isZero();
        assertThatThrownBy(() -> AfternoonWindRun.indexOf(AfternoonWindRun.BURN_HOURS, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aVelocidadeDeCadaDiaEOTamanhoDoVetor() {
        assertThat(AfternoonWindRun.speeds(new Weather[] {new Weather(3, 4), new Weather(0, -2)}))
                .containsExactly(5.0, 2.0);
    }

    @Test
    void ventoMaisForteLevaAsBrasasDoCapimMaisLonge() {
        AfternoonWindRun.DryDay fraco = new AfternoonWindRun.DryDay(0.08, 1.5, 33);
        AfternoonWindRun.DryDay forte = new AfternoonWindRun.DryDay(0.08, 3, 33);

        assertThat(forte.grassRate()).isGreaterThan(fraco.grassRate());
        assertThat(forte.grassEmbers()).isGreaterThan(fraco.grassEmbers());
    }
}
