package io.github.emanuxl19.pyrosim.cpu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Sem vento e no plano, o fogo deve chegar tão rápido na diagonal quanto no eixo.
 * <p>
 * Mede a velocidade (distância real / passo de chegada) em células sobre os 4 eixos e as 4 diagonais,
 * longe da ignição, e compara a média das duas.
 */
class IsotropyTest {

    private static final int LADO = 121;
    private static final int CENTRO = 60;
    private static final int SEMENTES = 6;

    @ParameterizedTest
    @ValueSource(floats = {0.6f, 0.8f, 1.0f})
    void comOFatorDiagonalPadraoAFrenteSemVentoEhRedonda(float p0) {
        var params = new SpreadParameters(p0, 1f, 0f, 0f, SpreadParameters.DEFAULT.diagonalFactor());

        assertThat(razaoDiagonalPorEixo(params)).isCloseTo(1.0, within(0.07));
    }

    @Test
    void semDescontoNaDiagonalAFrenteFicaQuadrada() {
        var params = new SpreadParameters(0.8f, 1f, 0f, 0f, 1f);

        assertThat(razaoDiagonalPorEixo(params)).isGreaterThan(1.15);
    }

    private static double razaoDiagonalPorEixo(SpreadParameters params) {
        double eixo = 0;
        double diagonal = 0;
        for (long semente = 1; semente <= SEMENTES; semente++) {
            double[] v = velocidades(params, semente);
            eixo += v[0];
            diagonal += v[1];
        }
        return diagonal / eixo;
    }

    /** {velocidade média no eixo, velocidade média na diagonal}, em células por passo. */
    private static double[] velocidades(SpreadParameters params, long semente) {
        FireSimulation motor = new CpuFireEngine(
                Landscape.flat(LADO, LADO, 10f, 1f, 0f), Weather.calm(), params, semente);
        motor.ignite(CENTRO, CENTRO);

        int[][] eixos = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[][] diagonais = {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
        // eixo: 15 a 45 células; diagonal: 11 a 31 passos de √2, ou 15,6 a 43,8 células
        int[][] chegadaEixo = new int[4][46];
        int[][] chegadaDiagonal = new int[4][32];

        for (int passo = 1; passo <= 300 && !todasChegaram(chegadaEixo, chegadaDiagonal) && aceso(motor); passo++) {
            motor.step();
            for (int d = 0; d < 4; d++) {
                for (int r = 15; r <= 45; r++) {
                    registrar(motor, chegadaEixo[d], r, eixos[d], passo);
                }
                for (int k = 11; k <= 31; k++) {
                    registrar(motor, chegadaDiagonal[d], k, diagonais[d], passo);
                }
            }
        }

        // células que escaparam do fogo (chegada 0) ficam de fora da média
        double eixo = 0;
        double diagonal = 0;
        int alcancadasEixo = 0;
        int alcancadasDiagonal = 0;
        for (int d = 0; d < 4; d++) {
            for (int r = 15; r <= 45; r++) {
                if (chegadaEixo[d][r] > 0) {
                    eixo += (double) r / chegadaEixo[d][r];
                    alcancadasEixo++;
                }
            }
            for (int k = 11; k <= 31; k++) {
                if (chegadaDiagonal[d][k] > 0) {
                    diagonal += k * Math.sqrt(2) / chegadaDiagonal[d][k];
                    alcancadasDiagonal++;
                }
            }
        }
        // o fogo precisa ter atravessado a região medida, senão a semente não diz nada
        assertThat(alcancadasEixo).as("semente %d: células alcançadas no eixo", semente).isGreaterThan(100);
        assertThat(alcancadasDiagonal).as("semente %d: células alcançadas na diagonal", semente).isGreaterThan(70);
        return new double[] {eixo / alcancadasEixo, diagonal / alcancadasDiagonal};
    }

    private static boolean aceso(FireSimulation motor) {
        for (byte s : motor.snapshot()) {
            if (s == CellState.BURNING) {
                return true;
            }
        }
        return false;
    }

    private static void registrar(FireSimulation motor, int[] chegada, int distancia, int[] direcao, int passo) {
        if (chegada[distancia] == 0
                && motor.stateAt(CENTRO + direcao[0] * distancia, CENTRO + direcao[1] * distancia) != CellState.UNBURNED) {
            chegada[distancia] = passo;
        }
    }

    private static boolean todasChegaram(int[][] chegadaEixo, int[][] chegadaDiagonal) {
        for (int d = 0; d < 4; d++) {
            if (chegadaEixo[d][45] == 0 || chegadaDiagonal[d][31] == 0) {
                return false;
            }
        }
        return true;
    }
}
