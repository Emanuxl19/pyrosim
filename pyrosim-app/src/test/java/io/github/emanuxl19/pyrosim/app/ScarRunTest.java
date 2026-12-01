package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.CellState;
import org.junit.jupiter.api.Test;

class ScarRunTest {

    /** Uma máscara 7 × 5 a partir de linhas de texto, a primeira linha com y = 0: '#' é verdadeiro. */
    private static boolean[] mascara(String... linhas) {
        int largura = linhas[0].length();
        boolean[] m = new boolean[largura * linhas.length];
        for (int y = 0; y < linhas.length; y++) {
            for (int x = 0; x < largura; x++) {
                m[y * largura + x] = linhas[y].charAt(x) == '#';
            }
        }
        return m;
    }

    @Test
    void umaViaDeUmaCelulaComQueimadoDosDoisLadosEUmaTravessiaPorLinha() {
        boolean[] via = mascara(
                "...#...",
                "...#...",
                "...#...",
                "...#...",
                "...#...");
        boolean[] queimado = mascara(
                "..#.#..",
                "..#....",
                ".......",
                "..#.#..",
                "....#..");

        // as linhas 0 e 3 têm queimado logo antes e logo depois da via; a coluna da via não tem faixa atravessável
        assertThat(ScarRun.crossings(queimado, via, 7, 5, ScarRun.MAX_RUN)).isEqualTo(2);
    }

    @Test
    void faixaMaisLargaQueOLimiteNaoConta() {
        boolean[] rio = mascara(
                ".####..",
                ".###...",
                ".......",
                ".......",
                ".......");
        boolean[] queimado = mascara(
                "#....#.",
                "#...#..",
                ".......",
                ".......",
                ".......");

        // linha 0: faixa de 4 células (120 m) não conta; linha 1: faixa de 3 conta
        assertThat(ScarRun.crossings(queimado, rio, 7, 5, ScarRun.MAX_RUN)).isEqualTo(1);
        assertThat(ScarRun.crossings(queimado, rio, 7, 5, 4)).isEqualTo(2);
    }

    @Test
    void asColunasTambemContamEABordaNaoAtravessa() {
        boolean[] via = mascara(
                ".......",
                "#######",
                ".......",
                ".......",
                "#######");
        boolean[] queimado = mascara(
                ".#.....",
                ".......",
                ".#..#..",
                "....#..",
                ".......");

        // coluna 1: queimado em y = 0 e y = 2, com a via em y = 1 no meio; coluna 4: a via de y = 4 encosta na borda
        assertThat(ScarRun.crossings(queimado, via, 7, 5, ScarRun.MAX_RUN)).isEqualTo(1);
    }

    @Test
    void semBarreiraNaoHaTravessia() {
        boolean[] nada = new boolean[35];
        boolean[] tudo = new boolean[35];
        java.util.Arrays.fill(tudo, true);

        assertThat(ScarRun.crossings(tudo, nada, 7, 5, ScarRun.MAX_RUN)).isZero();
    }

    @Test
    void oIouSomaAsCelulasDosMesesDoIntervalo() {
        // mês 0: simulado {0, 1}, observado {1, 2}; mês 1: simulado {3}, observado {3}; mês 2 fica de fora
        java.util.List<boolean[]> simulado = java.util.List.of(new boolean[] {true, true, false, false},
                new boolean[] {false, false, false, true}, new boolean[] {true, true, true, true});
        java.util.List<boolean[]> observado = java.util.List.of(new boolean[] {false, true, true, false},
                new boolean[] {false, false, false, true}, new boolean[] {false, false, false, false});

        // em comum: célula 1 do mês 0 e célula 3 do mês 1 (2); na união: 3 do mês 0 e 1 do mês 1 (4)
        assertThat(ScarRun.pooledIou(simulado, observado, new int[] {0, 2})).isEqualTo(0.5);
        assertThat(ScarRun.pooledIou(observado, observado, new int[] {2, 3})).isNaN();
    }

    @Test
    void oIouDeCadaSementeUsaASementeEmTodosOsMeses() {
        boolean[] certo = {true, false};
        boolean[] errado = {false, true};
        // dois meses, duas sementes: a semente 0 acerta os dois, a 1 erra os dois
        java.util.List<java.util.List<boolean[]>> porMes = java.util.List.of(java.util.List.of(certo, errado),
                java.util.List.of(certo, errado));

        assertThat(ScarRun.seedIous(porMes, java.util.List.of(certo, certo), new int[] {0, 2}))
                .containsExactly(1.0, 0.0);
    }

    @Test
    void aRegraEscolheOMaiorIouENoEmpateOMenorN() {
        assertThat(ScarRun.best(new double[] {0.146, 0.148, 0.150, 0.149})).isEqualTo(2);
        assertThat(ScarRun.best(new double[] {0.150, 0.150, 0.149})).isZero();
        assertThat(ScarRun.best(new double[] {0.1})).isZero();
    }

    @Test
    void asMedidasDasSementes() {
        double[] v = {0.2, 0.5, 0.3};

        assertThat(ScarRun.mean(v)).isCloseTo(1.0 / 3, org.assertj.core.api.Assertions.within(1e-12));
        assertThat(ScarRun.min(v)).isEqualTo(0.2);
        assertThat(ScarRun.max(v)).isEqualTo(0.5);
    }

    @Test
    void asAreasSomamOsMesesDoIntervalo() {
        boolean[] dois = {true, true, false};
        boolean[] um = {false, true, false};
        java.util.List<boolean[]> meses = java.util.List.of(dois, um, dois);

        // os meses 0 e 1: 3 células de 0,09 ha
        assertThat(ScarRun.hectares(meses, new int[] {0, 2}, 0.09)).isCloseTo(0.27,
                org.assertj.core.api.Assertions.within(1e-12));
        // média das sementes: mês 0 com sementes de 2 e 1 células (1,5), mês 1 com 1 semente de 2 células
        java.util.List<java.util.List<boolean[]>> porMes = java.util.List.of(java.util.List.of(dois, um),
                java.util.List.of(dois));
        assertThat(ScarRun.meanHectares(porMes, new int[] {0, 2})).isEqualTo(3.5);
    }

    @Test
    void asTravessiasSomamOsMesesDoIntervalo() {
        io.github.emanuxl19.pyrosim.geo.GeoGrid grade = new io.github.emanuxl19.pyrosim.geo.GeoGrid(-3.387f,
                -59.848f, 3, 1, 30f);
        boolean[] via = {false, true, false};
        boolean[] atravessa = {true, false, true};
        boolean[] nao = {true, false, false};

        assertThat(ScarRun.sumCrossings(java.util.List.of(atravessa, nao, atravessa), via, grade, new int[] {0, 2}))
                .isEqualTo(1);
        assertThat(ScarRun.sumCrossings(java.util.List.of(atravessa, nao, atravessa), via, grade, new int[] {0, 3}))
                .isEqualTo(2);
    }

    @Test
    void oObservadoVemDoRasterNaOrdemDaGrade() {
        io.github.emanuxl19.pyrosim.geo.GeoGrid grade = new io.github.emanuxl19.pyrosim.geo.GeoGrid(-3.387f,
                -59.848f, 3, 2, 30f);
        // o raster tem o norte na primeira linha; na grade, y = 1 é o norte
        byte[] classes = {
            1, 0, 0,
            0, 0, 1};

        boolean[] observado = ScarRun.observed(io.github.emanuxl19.pyrosim.geo.MapBiomasFire.raster(grade, classes),
                grade);

        assertThat(observado).containsExactly(false, false, true, true, false, false);
    }

    @Test
    void oIouAoAcasoUsaSoAsAreasDeCadaMes() {
        // mês 0: 4 células, 2 simuladas e 2 observadas -> em comum esperado 1, união 3; mês 1: 1 e 1 -> 0,25 e 1,75
        java.util.List<boolean[]> simulado = java.util.List.of(new boolean[] {true, true, false, false},
                new boolean[] {true, false, false, false});
        java.util.List<boolean[]> observado = java.util.List.of(new boolean[] {false, false, true, true},
                new boolean[] {false, false, false, true});

        assertThat(ScarRun.chanceIou(simulado, observado, new int[] {0, 2})).isCloseTo(1.25 / 4.75,
                org.assertj.core.api.Assertions.within(1e-12));
        assertThat(ScarRun.chanceIou(simulado, observado, new int[] {0, 1})).isCloseTo(1.0 / 3,
                org.assertj.core.api.Assertions.within(1e-12));
    }

    @Test
    void virarNorteESulTrocaAsLinhas() {
        // 3 colunas, 2 linhas: a linha y = 0 vira a y = 1
        boolean[] mascara = {true, false, false, false, true, true};

        assertThat(ScarRun.flipNorthSouth(mascara, 3, 2)).containsExactly(false, true, true, true, false, false);
    }

    @Test
    void travessiasPorMilCelulasQueimadas() {
        assertThat(ScarRun.perThousand(39, 3843 / 0.09)).isCloseTo(39 / (3843 / 0.09) * 1000,
                org.assertj.core.api.Assertions.within(1e-12));
        assertThat(ScarRun.perThousand(5, 0)).isNaN();
    }

    @Test
    void aSimulacaoContaQueimadaEQueimando() {
        byte[] estado = {CellState.UNBURNED, CellState.BURNING, CellState.BURNED, 3};

        assertThat(ScarRun.simulated(estado)).containsExactly(false, true, true, false);
    }
}
