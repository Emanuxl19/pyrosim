package io.github.emanuxl19.pyrosim.core.rothermel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class FirebrandTest {

    private static final double FEET = 0.3048;
    private static final double MPH = 0.44704;
    private static final double MILE = 1609.344;
    private static final double TONS_PER_ACRE = 2000.0 / 43560.0;
    /** GS4 de Scott e Burgan (2005), dinâmico, como em {@code fuelModels.cpp}. */
    static final FuelModel GS4 = new FuelModel(124, "GS4", 2.1, 0.40, 8000, 8000, 1.9 * TONS_PER_ACRE,
            0.3 * TONS_PER_ACRE, 0.1 * TONS_PER_ACRE, 3.4 * TONS_PER_ACRE, 7.1 * TONS_PER_ACRE, 1800, 1600, 1600, true);
    private static final DeadMoisture LOW = new DeadMoisture(0.06, 0.07, 0.08);

    private static double fahrenheitToCelsius(double f) {
        return (f - 32) * 5 / 9;
    }

    @Test
    void probabilidadeDeIgnicaoDaBrasaComoNaBehave() {
        // testBehave.cpp, testIgniteModule: 6% e 80 °F com 50% de sombra; 7% e 90 °F com 25% de sombra
        assertThat(Firebrand.ignitionProbability(fahrenheitToCelsius(80), 0.50, 0.06)).isCloseTo(0.54831705,
                within(1e-8));
        assertThat(Firebrand.ignitionProbability(fahrenheitToCelsius(90), 0.25, 0.07)).isCloseTo(0.50717573,
                within(1e-8));
    }

    @Test
    void probabilidadeFicaEntreZeroEUm() {
        assertThat(Firebrand.ignitionProbability(45, 0, 0.02)).isEqualTo(1);
        // o calor de ignição chega ao teto de 400 cal/g perto de 40% de umidade
        assertThat(Firebrand.ignitionProbability(20, 1, 0.40)).isZero();
        assertThat(Firebrand.ignitionProbability(20, 1, 0.35)).isPositive().isLessThan(1e-3);
    }

    @Test
    void semCoberturaEComChamaMuitoBaixaNaoHaBrasa() {
        // altura crítica negativa e nenhuma cobertura: a behave devolve zero em vez da raiz de um negativo
        assertThat(Firebrand.surfaceFireMaxDistance(1e-6, 2, 0, true)).isZero();
    }

    @Test
    void intensidadeDaLinhaDeFogoDoGs4ComoNaBehave() {
        // testBehave.cpp, testFirelineIntensity: GS4 com umidades 6/7/8/60/90%, vento de 5 mi/h a 20 pés morro acima,
        // encosta de 30%, copa de 30 pés com 50% de cobertura e razão 0,5 (fator de vento abrigado)
        double waf = WindAdjustment.factor(0.5, 30 * FEET, 0.5, GS4.depthFeet() * FEET);

        SurfaceFire.Spread s = SurfaceFire.spread(GS4, LOW, 0.60, 0.90, waf * 5 * MPH, 0, 0.30, 0);

        assertThat(s.firelineIntensity() / SurfaceFire.KW_PER_M_PER_BTU_PER_FT_S).isCloseTo(598.339039, within(1e-4));
        assertThat(s.flameLength() / FEET)
                .isCloseTo(0.45 * Math.pow(598.339039, 0.46), within(1e-5));
    }

    @Test
    void capimVivoAbaixoDe30PorCentoCuraTodoEAcimaDe120NaoCuraNada() {
        FuelModel estatico = new FuelModel(GS4.number(), GS4.code(), GS4.depthFeet(), GS4.moistureOfExtinction(),
                GS4.heatDead(), GS4.heatLive(), GS4.load1h(), GS4.load10h(), GS4.load100h(), GS4.loadHerb(),
                GS4.loadWoody(), GS4.sav1h(), GS4.savHerb(), GS4.savWoody(), false);

        // todo o capim virou morto: a umidade do capim vivo não pesa mais
        assertThat(SurfaceFire.spread(GS4, LOW, 0.25, 0.90, 2, 0, 0, 0))
                .isEqualTo(SurfaceFire.spread(GS4, LOW, 0.10, 0.90, 2, 0, 0, 0));
        assertThat(SurfaceFire.spread(GS4, LOW, 0.25, 0.90, 2, 0, 0, 0).headRate())
                .isGreaterThan(SurfaceFire.spread(GS4, LOW, 0.60, 0.90, 2, 0, 0, 0).headRate());
        // acima de 120%, nada cura: o dinâmico é igual ao estático
        assertThat(SurfaceFire.spread(GS4, LOW, 1.50, 0.90, 2, 0, 0, 0))
                .isEqualTo(SurfaceFire.spread(estatico, LOW, 1.50, 0.90, 2, 0, 0, 0));
    }

    @Test
    void capimTodoCuradoSemLenhaENaUmidadeDeExtincaoNaoDaNaN() {
        // dinâmico sem carga lenhosa: com o capim todo curado, não sobra vivo fino; a behave zera a razão de finos
        // morto/vivo nesse caso, em vez de dividir por zero. Com o morto em 25% = extinção, a divisão daria ∞ × 0
        FuelModel capim = new FuelModel(101, "DIN", 1.0, 0.25, 8000, 8000, 0.05, 0, 0, 0.1, 0, 2000, 1800, 1500, true);

        SurfaceFire.Spread naExtincao = SurfaceFire.spread(capim, new DeadMoisture(0.25, 0.25, 0.25), 0.20, 0, 2, 0, 0, 0);
        SurfaceFire.Spread seco = SurfaceFire.spread(capim, LOW, 0.20, 0, 2, 0, 0, 0);

        assertThat(naExtincao.headRate()).isZero();
        assertThat(seco.headRate()).isPositive().isFinite();
    }

    @Test
    void distanciaMaximaDasBrasasDoFogoDeSuperficieComoNaBehave() {
        // testBehave.cpp, testSpotModule: GS4 com fator de vento 1 (5 mi/h a meia chama), vento do norte numa encosta
        // de 30% voltada para o norte (morro acima = sul), cobertura fechada de 30 pés a favor do vento
        SurfaceFire.Spread s = SurfaceFire.spread(GS4, LOW, 0.60, 0.90, 5 * MPH, Math.PI, 0.30, Math.PI);

        double distance = Firebrand.surfaceFireMaxDistance(s.flameLength(), 5 * MPH, 30 * FEET, false);

        assertThat(distance / MILE).isCloseTo(0.22005, within(1e-5));
    }

    @Test
    void semVentoOuSemChamaNaoHaBrasaECoberturaAbertaContaPelaMetade() {
        assertThat(Firebrand.surfaceFireMaxDistance(1.0, 0, 9, false)).isZero();
        assertThat(Firebrand.surfaceFireMaxDistance(0, 3, 9, false)).isZero();
        // aberta de 18 m equivale a fechada de 9 m
        assertThat(Firebrand.surfaceFireMaxDistance(1.0, 3, 18, true))
                .isEqualTo(Firebrand.surfaceFireMaxDistance(1.0, 3, 9, false));
        // cobertura mais baixa que a crítica: vale a crítica, e a distância não depende mais da cobertura
        assertThat(Firebrand.surfaceFireMaxDistance(1.0, 3, 0.1, true))
                .isEqualTo(Firebrand.surfaceFireMaxDistance(1.0, 3, 0.5, true));
    }

    @Test
    void capimSecoComVentoLancaMaisLongeQueFolhicoSobACopa() {
        double capim = Firebrand.surfaceFireMaxDistance(1.0, 1.5, FuelModel.ANDERSON_1.depthFeet() * FEET, true);
        double folhico = Firebrand.surfaceFireMaxDistance(0.15, 1.5, 25, false);

        assertThat(capim).isBetween(30.0, 300.0);
        assertThat(folhico).isLessThan(capim / 5);
    }
}
