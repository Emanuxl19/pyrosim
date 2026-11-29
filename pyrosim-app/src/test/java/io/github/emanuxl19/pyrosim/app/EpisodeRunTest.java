package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class EpisodeRunTest {

    private static final double NA = Double.NaN;

    @Test
    void aCamadaDoDiaMultiplicaPor1500SobreAAltura() {
        double[] modelo = {1, 2, 3, 4};
        double[] camada = {1500, 750, NA, 0};

        assertThat(EpisodeRun.withMixing(modelo, camada)).containsExactly(1, 4, NA, NA);
        assertThat(EpisodeRun.REFERENCE_MIXING_METERS).isEqualTo(1500);
    }

    @Test
    void aAmostraTiraOPrimeiroDiaDoMesEODiaSemCamada() {
        double[] medido = {30, 40, 50, NA};
        boolean[] primeiro = {true, false, false, false};
        double[] camada = {1000, 1000, NA, 1000};

        assertThat(EpisodeRun.sample(medido, primeiro, camada)).containsExactly(NA, 40, NA, NA);
    }

    /** Seis dias: os três primeiros de treino. */
    private static final boolean[] TREINO = {true, true, true, false, false, false};

    @Test
    void asSeisLinhasNaOrdemDaMaisSimplesComAjusteSoNoTreino() {
        double[] base = {1, 2, 3, 1, 2, 3};
        double[] camada = {2, 4, 6, 2, 4, 6};
        double[] ciclo = {1, 3, 2, 1, 3, 2};
        // com ruído no treino (20, 36, 40), os mínimos quadrados e o eixo maior dão ajustes diferentes
        double[] medido = {20, 36, 40, 22, 28, 60};

        List<EpisodeRun.Row> linhas = EpisodeRun.evaluate(new double[][] {base, camada, ciclo}, medido, TREINO);

        assertThat(linhas).extracting(l -> l.model() + "/" + l.calibration()).containsExactly(
                "BASE/LEAST_SQUARES", "BASE/REDUCED_MAJOR_AXIS", "MIXING/LEAST_SQUARES",
                "MIXING/REDUCED_MAJOR_AXIS", "DIURNAL/LEAST_SQUARES", "DIURNAL/REDUCED_MAJOR_AXIS");
        double[] x = {1, 2, 3};
        double[] y = {20, 36, 40};
        SmokeCalibration.Fit mq = SmokeCalibration.leastSquares(x, y);
        SmokeCalibration.Fit eixo = SmokeCalibration.reducedMajorAxis(x, y);
        assertThat(mq.scale()).isLessThan(eixo.scale());
        // cada linha com o ajuste da calibração dela, feito só no treino, e medida no teste
        EpisodeRun.Row b = linhas.get(0);
        assertThat(b.fit()).isEqualTo(mq);
        assertThat(linhas.get(1).fit()).isEqualTo(eixo);
        assertThat(b.test()).isEqualTo(EpisodeSkill.score(mq.apply(new double[] {1, 2, 3}),
                new double[] {22, 28, 60}));
        assertThat(b.train().days()).isEqualTo(3);
    }

    @Test
    void todasAsLinhasUsamOsMesmosDias() {
        double[] base = {1, 2, 3, 1, 2, 3};
        double[] camada = {2, 4, 6, NA, 4, 6};
        double[] medido = {20, 30, 40, 22, 28, 60};

        List<EpisodeRun.Row> linhas = EpisodeRun.evaluate(new double[][] {base, camada, base}, medido, TREINO);

        // o dia 3 (teste) não tem a camada: sai de todas as linhas, inclusive da base
        for (EpisodeRun.Row l : linhas) {
            assertThat(l.test().days()).as(l.model() + "/" + l.calibration()).isEqualTo(2);
        }
    }
}
