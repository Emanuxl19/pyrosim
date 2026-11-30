package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class EpisodeSkillTest {

    private static final double NA = Double.NaN;

    @Test
    void asMedidasNosDiasDeFumacaEnoResto() {
        // medido: 2 dias de fumaça (40 e 100) e 2 limpos (20 e 30); um dia sem medição fica de fora
        double[] medido = {40, 100, 20, 30, NA};
        double[] previsto = {30, 60, 36, 25, 80};

        EpisodeSkill.Scores s = EpisodeSkill.score(previsto, medido);

        assertThat(s.days()).isEqualTo(4);
        assertThat(s.smokyDays()).isEqualTo(2);
        assertThat(s.smokyBias()).isCloseTo(((30 - 40) + (60 - 100)) / 2.0, within(1e-12));
        assertThat(s.hits()).as("só o de 100, previsto 60").isEqualTo(1);
        assertThat(s.falseAlarms()).as("o de 20, previsto 36").isEqualTo(1);
        assertThat(s.bias()).isCloseTo((-10 - 40 + 16 - 5) / 4.0, within(1e-12));
        assertThat(s.rmse()).isCloseTo(Math.sqrt((100 + 1600 + 256 + 25) / 4.0), within(1e-12));
        assertThat(s.r()).isCloseTo(SmokeRun.pearson(previsto, medido), within(1e-12));
    }

    @Test
    void semDiaDeFumacaOViesDelesENaN() {
        EpisodeSkill.Scores s = EpisodeSkill.score(new double[] {10, 20}, new double[] {12, 18});

        assertThat(s.smokyDays()).isZero();
        assertThat(s.smokyBias()).isNaN();
    }

    private static EpisodeSkill.Scores linha(double rmse, double r, double viesNaFumaca) {
        return new EpisodeSkill.Scores(100, rmse, 0, r, 30, viesNaFumaca, 10, 5);
    }

    @Test
    void ganhaAMenorViesNaFumacaEntreAsQuePassamNaGuarda() {
        List<EpisodeSkill.Scores> linhas = List.of(
                linha(20, 0.60, -40),   // a base
                linha(23, 0.58, -10),   // erro 15% acima: fora
                linha(21.5, 0.54, -15), // correlação 0,06 abaixo: fora
                linha(21.9, 0.56, -20), // passa
                linha(19, 0.62, -25));  // passa

        assertThat(EpisodeSkill.choose(linhas, 0)).isEqualTo(3);
    }

    @Test
    void noEmpateA01GanhaAMaisSimples() {
        List<EpisodeSkill.Scores> linhas = List.of(linha(20, 0.6, -40), linha(20, 0.6, -20.05),
                linha(20, 0.6, -20.0), linha(20, 0.6, 19.9));

        // 19,9 é o menor em valor absoluto, mas a linha 1 fica a 0,15 dele: não empata; a 2 empata (0,1) e é antes
        assertThat(EpisodeSkill.choose(linhas, 0)).isEqualTo(2);
    }

    @Test
    void semGanhoNaFumacaFicaABase() {
        List<EpisodeSkill.Scores> linhas = List.of(linha(20, 0.6, -10), linha(19, 0.65, -12), linha(30, 0.6, -1));

        assertThat(EpisodeSkill.choose(linhas, 0)).isZero();
    }

    @Test
    void aMaisSimplesNoEmpateSoGanhaSeTiverViesMenorQueOdaBase() {
        // a linha 0 empata com a base (10,05 contra 10, a menos de 0,1) e vem antes, mas o viés dela é maior
        List<EpisodeSkill.Scores> linhas = List.of(linha(20, 0.6, -10.05), linha(20, 0.6, -10));

        assertThat(EpisodeSkill.choose(linhas, 1)).isEqualTo(1);
    }

    @Test
    void aGuardaComparaComABaseMesmoQueElaNaoSejaAPrimeira() {
        List<EpisodeSkill.Scores> linhas = List.of(linha(10, 0.9, -1), linha(20, 0.6, -40), linha(21, 0.6, -30));

        // contra a base (linha 1), a linha 0 passa na guarda e tem o menor viés
        assertThat(EpisodeSkill.choose(linhas, 1)).isZero();
    }
}
