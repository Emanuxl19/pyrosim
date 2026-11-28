package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class SmokeSkillTest {

    private static final double NA = Double.NaN;

    @Test
    void aPersistenciaRepeteOMedidoDeKDiasAntes() {
        double[] medido = {10, 20, 30, NA, 50};

        assertThat(SmokeSkill.persistence(medido, 1)).containsExactly(NA, 10, 20, 30, NA);
        assertThat(SmokeSkill.persistence(medido, 2)).containsExactly(NA, NA, 10, 20, 30);
    }

    @Test
    void aPrevisaoDoDiaIEADoGalhoEmitidoEmIMenosK() {
        // [dia D][antecedência − 1]
        double[][] galhos = {{1, 2, 3}, {4, 5, NA}, {7, NA, NA}};

        assertThat(SmokeSkill.fromIssue(galhos, 1)).containsExactly(NA, 1, 4);
        assertThat(SmokeSkill.fromIssue(galhos, 2)).containsExactly(NA, NA, 2);
        assertThat(SmokeSkill.fromIssue(galhos, 3)).containsExactly(NA, NA, NA);
    }

    @Test
    void oPm25PrevistoUsaOFundoEAEscalaDaFase30() {
        assertThat(SmokeSkill.pm25(new double[] {0, 2, NA})).containsExactly(16.87, 16.87 + 1.398, NA);
    }

    @Test
    void aHibridaSomaAoMedidoDeHojeAMudancaPrevista() {
        double[] medido = {40, 25};
        double[] agora = {1.0, 0.5};
        double[][] galhos = {{1.5, NA, NA}, {NA, NA, NA}};

        // dia 1 com 1 dia de antecedência: 40 + 0,699 × (1,5 − 1,0) = 40,3495
        double[] hibrida = SmokeSkill.hybrid(medido, agora, galhos, 1);

        assertThat(hibrida[0]).isNaN();
        assertThat(hibrida[1]).isCloseTo(40.3495, within(1e-9));
    }

    @Test
    void aHibridaDeUmDiaSoEOMedidoMaisAMudancaNaEscala() {
        // 124 medidos, o modelo de hoje 1,0 e o previsto 1,5: 124 + 0,699 × 0,5
        assertThat(SmokeSkill.hybridValue(124, 1.5, 1.0)).isCloseTo(124.3495, within(1e-9));
    }

    @Test
    void asMedidasSoContamOsDiasComPrevisaoEMedicao() {
        double[] previsto = {40, 30, 36, 10, NA};
        double[] medido = {50, 20, 30, NA, 60};

        SmokeSkill.Scores s = SmokeSkill.score(previsto, medido);

        // dias 0, 1 e 2: erros 10, 10 e 6
        assertThat(s.days()).isEqualTo(3);
        assertThat(s.rmse()).isCloseTo(Math.sqrt((100 + 100 + 36) / 3.0), within(1e-12));
        assertThat(s.bias()).isCloseTo((-10 + 10 + 6) / 3.0, within(1e-12));
        // dia de fumaça: medido de 35,5 ou mais; o dia 0 acerta, o dia 2 é alarme falso (36 previsto, 30 medido)
        assertThat(s.smokyDays()).isEqualTo(1);
        assertThat(s.hits()).isEqualTo(1);
        assertThat(s.falseAlarms()).isEqualTo(1);
        assertThat(s.r()).isCloseTo(SmokeRun.pearson(new double[] {40, 30, 36}, new double[] {50, 20, 30}),
                within(1e-12));
    }

    @Test
    void oLimiteDoDiaDeFumacaContaNoProprioValor() {
        SmokeSkill.Scores s = SmokeSkill.score(new double[] {35.5, 35.4}, new double[] {35.5, 35.4});

        assertThat(s.smokyDays()).isEqualTo(1);
        assertThat(s.hits()).isEqualTo(1);
        assertThat(s.falseAlarms()).isZero();
    }

    @Test
    void semDiaNenhumAsMedidasFicamVazias() {
        SmokeSkill.Scores s = SmokeSkill.score(new double[] {NA}, new double[] {10});

        assertThat(s.days()).isZero();
        assertThat(s.rmse()).isNaN();
    }

    @Test
    void juntaOsMesesNaOrdem() {
        assertThat(SmokeSkill.concat(java.util.List.of(new double[] {1, 2}, new double[] {3})))
                .containsExactly(1, 2, 3);
    }
}
