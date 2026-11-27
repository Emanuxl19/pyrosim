package io.github.emanuxl19.pyrosim.core.rothermel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class SurfaceFireTest {

    /** m/s → cadeias por hora, como a behave mostra (1 cadeia = 66 pés). */
    private static double chainsPerHour(double metersPerSecond) {
        return metersPerSecond / 0.3048 * 60 * 10.0 / 11.0;
    }

    private static final double MPH = 0.44704;

    @Test
    void reproduzOTesteDaBehaveDoModelo4() {
        // testBehave.cpp: "Test Fuel Model 4, north oriented mode, 20 foot 90 degree wind, 0 degree aspect, 40 percent
        // canopy cover" = 46,631688 cadeias/h. Umidades 6/7/8/60/90%; vento de 5 mi/h a 20 pés vindo de leste; encosta
        // de 30° voltada para o norte (morro acima = sul); copa de 30 pés, 40% de cobertura e razão de copa 0,5
        double waf = WindAdjustment.factor(0.40, 30 * 0.3048, 0.5, FuelModel.ANDERSON_4.depthFeet() * 0.3048);
        double midflame = waf * 5 * MPH;

        SurfaceFire.Spread s = SurfaceFire.spread(FuelModel.ANDERSON_4, new DeadMoisture(0.06, 0.07, 0.08), 0.60,
                0.90, midflame, Math.toRadians(270), Math.tan(Math.toRadians(30)), Math.toRadians(180));

        assertThat(chainsPerHour(s.headRate())).isCloseTo(46.631688, within(1e-5));
        assertThat(Math.toDegrees(s.headAzimuth())).as("o vento empurra para oeste, o morro sobe para o sul")
                .isCloseTo(189.95, within(0.05));
        assertThat(waf).isCloseTo(0.18990, within(1e-5));
    }

    @Test
    void semVentoNemEncostaDaAVelocidadeDeBaseEUmCirculo() {
        SurfaceFire.Spread s = SurfaceFire.spread(FuelModel.ANDERSON_1, new DeadMoisture(0.06, 0.07, 0.08), 0, 0, 0,
                0, 0, 0);

        assertThat(s.headRate()).isEqualTo(s.baseRate()).isPositive();
        assertThat(s.eccentricity()).isZero();
        assertThat(s.lengthToBreadth()).isEqualTo(1);
        assertThat(s.rateAt(Math.toRadians(123))).isEqualTo(s.headRate());
    }

    @Test
    void umidadeNaDeExtincaoOuSemCombustivelNaoAnda() {
        // o modelo 1 apaga com 12%: o morto a 12% não propaga
        SurfaceFire.Spread umido = SurfaceFire.spread(FuelModel.ANDERSON_1, new DeadMoisture(0.12, 0.13, 0.14), 0, 0,
                3, 0, 0.2, 0);
        SurfaceFire.Spread semCombustivel = SurfaceFire.spread(FuelModel.NONE, new DeadMoisture(0.03, 0.04, 0.05), 0,
                0, 3, 0, 0, 0);

        assertThat(umido.headRate()).isZero();
        assertThat(semCombustivel.headRate()).isZero();
        assertThat(semCombustivel.rateAt(1.0)).isZero();
    }

    @Test
    void ventoEEncostaJuntosAndamMaisQueCadaUmECapimSecoCorreMaisQueFolhico() {
        DeadMoisture seco = new DeadMoisture(0.06, 0.07, 0.08);
        double base = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0, 0, 0, 0, 0).headRate();
        double vento = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0, 2, 0, 0, 0).headRate();
        double encosta = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0, 0, 0, 0.3, 0).headRate();
        double juntos = SurfaceFire.spread(FuelModel.ANDERSON_1, seco, 0, 0, 2, 0, 0.3, 0).headRate();
        double folhico = SurfaceFire.spread(FuelModel.ANDERSON_8, seco, 0, 0, 2, 0, 0, 0).headRate();

        assertThat(vento).isGreaterThan(base);
        assertThat(encosta).isGreaterThan(base);
        // vento e encosta para o mesmo lado: R = R0 (1 + φw + φs)
        assertThat(juntos).isCloseTo(vento + encosta - base, within(1e-12));
        assertThat(folhico).isLessThan(vento / 10);
    }

    @Test
    void elipseDaRazaoDeFormaDaBehave() {
        // vento efetivo de 5 mi/h: L/B = 0,936 e^(0,1147·5) + 0,461 e^(−0,0692·5) − 0,397
        double lb = FireEllipse.lengthToBreadth(5 * MPH);
        double e = FireEllipse.eccentricity(lb);

        assertThat(lb).isCloseTo(0.936 * Math.exp(0.1147 * 5) + 0.461 * Math.exp(-0.0692 * 5) - 0.397, within(1e-9));
        assertThat(e).isCloseTo(Math.sqrt(lb * lb - 1) / lb, within(1e-12));
        assertThat(FireEllipse.lengthToBreadth(0)).isEqualTo(1);
        assertThat(FireEllipse.lengthToBreadth(200)).as("teto de 8").isEqualTo(8);
        double head = 2.0;
        double azimuth = Math.toRadians(30);
        assertThat(FireEllipse.rateAt(head, azimuth, e, azimuth)).isCloseTo(head, within(1e-12));
        assertThat(FireEllipse.rateAt(head, azimuth, e, azimuth + Math.PI))
                .as("recuo: R (1 − e) / (1 + e)").isCloseTo(head * (1 - e) / (1 + e), within(1e-12));
        assertThat(FireEllipse.rateAt(head, azimuth, e, azimuth + 2 * Math.PI + 0.1))
                .isCloseTo(FireEllipse.rateAt(head, azimuth, e, azimuth - 0.1), within(1e-12));
    }

    @Test
    void ventoDe10MetrosVaiA20PesEOFatorDeVentoAbertoOuAbrigado() {
        assertThat(WindAdjustment.tenMeterToTwentyFoot(2.3)).isCloseTo(2.0, within(1e-12));
        // capim de 1 pé, sem copa: 1,83 / ln((20 + 0,36) / 0,13)
        assertThat(WindAdjustment.factor(0, 0, 0, 0.3048))
                .isCloseTo(1.83 / Math.log((20 + 0.36) / 0.13), within(1e-9));
        // copa rala (fração de copa < 0,05) conta como aberta
        assertThat(WindAdjustment.factor(0.2, 20, 0.5, 0.3048))
                .isEqualTo(WindAdjustment.factor(0, 0, 0, 0.3048));
        // floresta fechada: 90% de cobertura, 25 m, razão de copa 0,5
        double h = 25 / 0.3048;
        double f = 0.5 * 0.9 / 3;
        assertThat(WindAdjustment.factor(0.9, 25, 0.5, 0.06))
                .isCloseTo(0.555 / (Math.sqrt(f * h) * Math.log((20 + 0.36 * h) / (0.13 * h))), within(1e-9));
    }

    @Test
    void ventoParaOesteNoPlanoLevaACabecaPara270Graus() {
        SurfaceFire.Spread s = SurfaceFire.spread(FuelModel.ANDERSON_1, new DeadMoisture(0.06, 0.07, 0.08), 0, 0, 2,
                Math.toRadians(270), 0, 0);

        assertThat(Math.toDegrees(s.headAzimuth())).isCloseTo(270, within(1e-9));
        assertThat(s.rateAt(Math.toRadians(270))).isCloseTo(s.headRate(), within(1e-12));
        assertThat(s.rateAt(Math.toRadians(90))).isLessThan(s.headRate() / 5);
    }

    @Test
    void leitoSoDeLenhaVivaQueimaSecoENaoQueimaUmido() {
        // sem morto, a umidade de extinção do vivo cai para a do morto (20%)
        FuelModel lenha = new FuelModel(99, "VIVO", 2.0, 0.2, 8000, 8000, 0, 0, 0, 0, 0.5, 2000, 1500, 1500, false);
        DeadMoisture qualquer = new DeadMoisture(0.06, 0.07, 0.08);

        assertThat(SurfaceFire.spread(lenha, qualquer, 0, 0.10, 0, 0, 0, 0).headRate()).isPositive();
        assertThat(SurfaceFire.spread(lenha, qualquer, 0, 0.90, 0, 0, 0, 0).headRate()).isZero();
    }

    @Test
    void leitoSemProfundidadeNaoAnda() {
        FuelModel raso = new FuelModel(98, "RASO", 0, 0.2, 8000, 8000, 0.1, 0, 0, 0, 0, 2000, 1500, 1500, false);

        assertThat(SurfaceFire.spread(raso, new DeadMoisture(0.03, 0.04, 0.05), 0, 0, 3, 0, 0.3, 0).headRate())
                .isZero();
    }

    @Test
    void copaBaixaContaComoAbertaESemLeitoOFatorEZero() {
        // copa de 1,5 m (menos de 6 pés) não abriga, por mais fechada que seja
        assertThat(WindAdjustment.factor(0.9, 1.5, 0.5, 0.3048)).isEqualTo(WindAdjustment.factor(0, 0, 0, 0.3048));
        assertThat(WindAdjustment.factor(0, 0, 0, 0)).isZero();
    }

    @Test
    void modelosDeAndersonDaBehave() {
        for (int n : new int[] {1, 3, 4, 6, 8, 9}) {
            assertThat(FuelModel.anderson(n).number()).isEqualTo(n);
        }
        assertThat(FuelModel.ANDERSON_8.load1h()).isEqualTo(0.069);
        assertThat(FuelModel.ANDERSON_8.moistureOfExtinction()).isEqualTo(0.3);
        assertThat(FuelModel.ANDERSON_9.sav1h()).isEqualTo(2500);
        assertThat(FuelModel.ANDERSON_3.depthFeet()).isEqualTo(2.5);
        assertThat(FuelModel.ANDERSON_6.load10h()).isEqualTo(0.115);
        assertThat(FuelModel.anderson(4)).isSameAs(FuelModel.ANDERSON_4);
        assertThatThrownBy(() -> FuelModel.anderson(2)).isInstanceOf(IllegalArgumentException.class);
    }
}
