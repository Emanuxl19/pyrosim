package io.github.emanuxl19.pyrosim.core.rothermel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class ArrivalTimeTest {

    private static final int N = 101;
    private static final double CELL = 30;
    private static final int CENTER = 50 * N + 50;

    private static int cell(int x, int y) {
        return y * N + x;
    }

    @Test
    void campoUniformeSemVentoQueimaUmCirculo() {
        // 0,1 m/s em toda direção; 1.400 s de orçamento: 140 m
        double[] t = ArrivalTime.spread(N, N, CELL, new int[] {CENTER}, (c, az) -> 0.1, 1400, new boolean[N * N]);

        assertThat(t[CENTER]).isZero();
        assertThat(t[cell(53, 50)]).isCloseTo(900, within(1e-6));
        assertThat(t[cell(50, 54)]).isCloseTo(1200, within(1e-6));
        assertThat(t[cell(55, 50)]).as("150 m, além do orçamento").isEqualTo(Double.POSITIVE_INFINITY);
        // a diagonal (3, 3) a 127 m e a (2, 4) a 134 m, em linha reta graças aos 16 vizinhos
        assertThat(t[cell(53, 53)]).isCloseTo(Math.hypot(90, 90) / 0.1, within(1e-6));
        assertThat(t[cell(52, 54)]).isCloseTo(Math.hypot(60, 120) / 0.1, within(1e-6));
    }

    @Test
    void ventoParaLesteAlongaAFrente() {
        // velocidade de elipse: 0,3 m/s para leste (azimute 90°), 0,05 para oeste
        ArrivalTime.SpreadRates leste = (c, az) -> {
            double e = (0.3 - 0.05) / (0.3 + 0.05);
            return 0.3 * (1 - e) / (1 - e * Math.cos(az - Math.PI / 2));
        };

        double[] t = ArrivalTime.spread(N, N, CELL, new int[] {CENTER}, leste, 3600, new boolean[N * N]);

        assertThat(t[cell(60, 50)]).as("300 m a leste a 0,3 m/s").isCloseTo(1000, within(1e-6));
        assertThat(t[cell(45, 50)]).as("150 m a oeste a 0,05 m/s").isCloseTo(3000, within(1e-6));
        assertThat(t[cell(40, 50)]).as("300 m a oeste levariam 6.000 s").isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void barreiraDiagonalDeUmaCelulaNaoVazaNemPeloSaltoDeCavalo() {
        boolean[] blocked = new boolean[N * N];
        // a diagonal x = y, uma célula de largura, de borda a borda: só as quinas se tocam, e o passo diagonal e o de
        // cavalo que cruzam a linha têm sempre uma célula bloqueada no caminho
        for (int k = 0; k < N; k++) {
            blocked[cell(k, k)] = true;
        }
        int origem = cell(60, 40);

        double[] t = ArrivalTime.spread(N, N, CELL, new int[] {origem}, (c, az) -> 1.0, 1e6, blocked);

        assertThat(t[cell(45, 55)]).as("do outro lado da diagonal").isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(t[cell(40, 41)]).as("colada na linha, do outro lado").isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(t[cell(90, 10)]).isLessThan(Double.POSITIVE_INFINITY);
        assertThat(t[cell(41, 40)]).as("colada na linha, do mesmo lado").isLessThan(Double.POSITIVE_INFINITY);
        assertThat(t[cell(40, 40)]).as("a própria barreira").isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void celulaQueNaoQueimaParaAFrente() {
        // metade de baixo com velocidade zero: o fogo do centro sobe, mas não desce
        double[] t = ArrivalTime.spread(N, N, CELL, new int[] {CENTER},
                (c, az) -> c / N < 50 ? 0 : 0.5, 1e5, new boolean[N * N]);

        assertThat(t[cell(50, 90)]).isLessThan(Double.POSITIVE_INFINITY);
        assertThat(t[cell(50, 10)]).isEqualTo(Double.POSITIVE_INFINITY);
    }

    private static ArrivalTime.SpreadRates[] uniform(double... rates) {
        ArrivalTime.SpreadRates[] days = new ArrivalTime.SpreadRates[rates.length];
        for (int d = 0; d < rates.length; d++) {
            double r = rates[d];
            days[d] = (c, az) -> r;
        }
        return days;
    }

    @Test
    void oQueAndouNumDiaContinuaNoOutro() {
        // 0,01 m/s em 1 hora de queima por dia: 36 m por dia; a diagonal de 42,4 m chega no começo do segundo dia,
        // pelo relógio das horas de queima (a noite não conta)
        var temporada = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 3600, uniform(0.01, 0.01),
                d -> d == 0 ? new int[] {CENTER} : new int[0]);

        assertThat(temporada.arrivalTime(cell(51, 50))).isCloseTo(3000, within(1e-9));
        assertThat(temporada.arrivalDay(cell(51, 50))).isZero();
        assertThat(temporada.arrivalTime(cell(51, 51))).isCloseTo(3600 + (Math.hypot(30, 30) - 36) / 0.01,
                within(1e-9));
        assertThat(temporada.arrivalDay(cell(51, 51))).isEqualTo(1);
        assertThat(temporada.arrivalTime(cell(52, 50))).as("60 m pela vizinha").isCloseTo(6000, within(1e-9));
        assertThat(temporada.burned()[cell(53, 50)]).as("90 m, além dos 72 m dos dois dias").isFalse();
    }

    @Test
    void umDiaUmidoApagaOFogoQueEstavaAndando() {
        // dia 0 anda 36 m; dia 1 úmido; dia 2 seco de novo, mas o que estava a caminho apagou no dia 1
        var temporada = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 3600, uniform(0.01, 0, 0.01),
                d -> d == 0 ? new int[] {CENTER} : new int[0]);

        assertThat(temporada.burnedCells()).as("o centro e os 4 vizinhos a 30 m").isEqualTo(5);
        assertThat(temporada.arrivalDay(cell(51, 50))).isZero();
        assertThat(temporada.arrivalDay(cell(51, 51))).isEqualTo(-1);
        assertThat(temporada.arrivalTime(cell(52, 50))).isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void passoQueAtravessaVariosDiasAndaComAVelocidadeDeCadaUm() {
        // uma linha de 3 células, 1.000 s de queima por dia: 1 m no dia 0, 10 m no dia 1, os 19 m que faltam a 0,1 m/s
        var temporada = new ArrivalTime.Season(3, 1, CELL, new boolean[3], 1000, uniform(0.001, 0.01, 0.1),
                d -> d == 0 ? new int[] {0} : new int[0]);
        var curta = new ArrivalTime.Season(3, 1, CELL, new boolean[3], 1000, uniform(0.001, 0.01),
                d -> d == 0 ? new int[] {0} : new int[0]);

        assertThat(temporada.arrivalTime(1)).isCloseTo(2190, within(1e-9));
        assertThat(temporada.arrivalDay(1)).isEqualTo(2);
        assertThat(temporada.arrivalTime(2)).isCloseTo(2490, within(1e-9));
        assertThat(curta.arrivalDay(1)).as("o mês acaba antes").isEqualTo(-1);
    }

    /** Brasas iguais em toda célula: distância máxima, direção do vento e probabilidade de ignição fixas. */
    private record Uniform(double maxDistance, double probability, double azimuth) implements ArrivalTime.Embers {

        /** Vento para leste. */
        Uniform(double maxDistance, double probability) {
            this(maxDistance, probability, Math.PI / 2);
        }

        @Override
        public double maxDistance(int cell, int day) {
            return maxDistance;
        }

        @Override
        public double azimuth(int day) {
            return azimuth;
        }

        @Override
        public double ignitionProbability(int cell, int day) {
            return probability;
        }
    }

    private static ArrivalTime.Season embers(boolean[] blocked, double rate, ArrivalTime.Embers e, int n, long seed) {
        return new ArrivalTime.Season(N, N, CELL, blocked, 3600, uniform(rate), d -> new int[] {CENTER}, e, n, seed);
    }

    @Test
    void brasasCaemAFavorDoVentoENuncaAlemDaDistanciaMaxima() {
        // sem propagação: só as brasas do foco do centro, até 600 m (20 células) para leste com até 15° de desvio
        var temporada = embers(new boolean[N * N], 0, new Uniform(600, 1), 64, 7);

        int[] from = temporada.spotSources();
        int[] to = temporada.spotTargets();
        assertThat(to).isNotEmpty().hasSameSizeAs(from);
        for (int k = 0; k < to.length; k++) {
            int dx = to[k] % N - from[k] % N;
            int dy = to[k] / N - from[k] / N;
            assertThat(from[k]).as("célula acesa por brasa não lança brasa").isEqualTo(CENTER);
            assertThat(Math.hypot(dx, dy) * CELL).isLessThanOrEqualTo(600 + CELL * Math.sqrt(0.5));
            assertThat(dx).isPositive();
            // |dy| ≤ |dy real| + 0,5 ≤ tan 15° × (dx + 0,5) + 0,5
            assertThat((double) Math.abs(dy)).isLessThanOrEqualTo(dx * Math.tan(Math.toRadians(15)) + 0.64);
            assertThat(temporada.arrivalTime(to[k])).isZero();
            assertThat(temporada.arrivalDay(to[k])).isZero();
        }
        assertThat(temporada.burnedCells()).isEqualTo(1 + to.length);
    }

    @Test
    void mesmaSementeMesmoResultadoESemBrasasEAFase24() {
        var a = embers(new boolean[N * N], 0.01, new Uniform(150, 0.5), 8, 11);
        var b = embers(new boolean[N * N], 0.01, new Uniform(150, 0.5), 8, 11);
        var c = embers(new boolean[N * N], 0.01, new Uniform(150, 0.5), 8, 12);
        var semBrasas = embers(new boolean[N * N], 0.01, new Uniform(150, 0.5), 0, 11);
        var fase24 = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 3600, uniform(0.01),
                d -> new int[] {CENTER});

        assertThat(a.burned()).isEqualTo(b.burned());
        assertThat(a.spotTargets()).isEqualTo(b.spotTargets());
        assertThat(c.burned()).isNotEqualTo(a.burned());
        assertThat(semBrasas.burned()).isEqualTo(fase24.burned());
        assertThat(semBrasas.spotTargets()).isEmpty();
        assertThat(a.burnedCells()).isGreaterThan(semBrasas.burnedCells());
    }

    @Test
    void brasaNaoAcendeBloqueadaNemComProbabilidadeZeroEDistanciaZeroNaoLanca() {
        boolean[] tudoBloqueadoMenosOCentro = new boolean[N * N];
        java.util.Arrays.fill(tudoBloqueadoMenosOCentro, true);
        tudoBloqueadoMenosOCentro[CENTER] = false;

        assertThat(embers(tudoBloqueadoMenosOCentro, 0, new Uniform(100, 1), 64, 1).burnedCells()).isEqualTo(1);
        assertThat(embers(new boolean[N * N], 0, new Uniform(100, 0), 64, 1).burnedCells()).isEqualTo(1);
        assertThat(embers(new boolean[N * N], 0, new Uniform(0, 1), 64, 1).burnedCells()).isEqualTo(1);
    }

    @Test
    void asBrasasDeCadaCelulaSaoAsDoDiaEmQueElaQueima() {
        // dia 0 sem brasas, dia 1 com brasas de 300 m; um foco a oeste no dia 0 e outro a leste no dia 1
        int oeste = cell(20, 50);
        int leste = cell(60, 50);
        ArrivalTime.Embers porDia = new ArrivalTime.Embers() {
            @Override
            public double maxDistance(int cell, int day) {
                return day == 0 ? 0 : 300;
            }

            @Override
            public double azimuth(int day) {
                return Math.PI / 2;
            }

            @Override
            public double ignitionProbability(int cell, int day) {
                return day == 1 ? 1 : 0;
            }
        };

        var temporada = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 3600, uniform(0, 0),
                d -> d == 0 ? new int[] {oeste} : new int[] {leste}, porDia, 16, 9);

        assertThat(temporada.spotSources()).isNotEmpty().containsOnly(leste);
        for (int target : temporada.spotTargets()) {
            assertThat(temporada.arrivalDay(target)).isEqualTo(1);
            assertThat(temporada.arrivalTime(target)).isEqualTo(3600);
        }
    }

    @Test
    void brasaQueCaiForaDaGradeNaoAcendeNada() {
        // um foco em cada borda, com o vento soprando para fora dela
        int[][] bordas = {{N - 1, 50, 90}, {0, 50, 270}, {50, N - 1, 0}, {50, 0, 180}};
        for (int[] b : bordas) {
            int foco = cell(b[0], b[1]);
            var temporada = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 3600, uniform(0),
                    d -> new int[] {foco}, new Uniform(100, 1, Math.toRadians(b[2])), 16, 5);

            assertThat(temporada.spotTargets()).as("borda (%d, %d)", b[0], b[1]).isEmpty();
            assertThat(temporada.burnedCells()).isEqualTo(1);
        }
    }

    @Test
    void brasaPulaBarreiraDeUmaCelulaMasNaoUmaMaisLargaQueADistanciaMaxima() {
        boolean[] estreita = new boolean[N * N];
        boolean[] larga = new boolean[N * N];
        for (int y = 0; y < N; y++) {
            estreita[cell(52, y)] = true;
            for (int x = 51; x <= 56; x++) {
                larga[cell(x, y)] = true;
            }
        }

        var pulou = embers(estreita, 0, new Uniform(100, 1), 64, 3);
        var naoPulou = embers(larga, 0, new Uniform(100, 1), 64, 3);

        assertThat(java.util.Arrays.stream(pulou.spotTargets()).map(c -> c % N)).anyMatch(x -> x > 52);
        assertThat(naoPulou.spotTargets()).as("até 121 m, a brasa cai dentro da barreira de 180 m").isEmpty();
    }

    @Test
    void semHorasDeQueimaSoOFocoQueima() {
        var temporada = new ArrivalTime.Season(N, N, CELL, new boolean[N * N], 0, uniform(1, 1),
                d -> d == 0 ? new int[] {CENTER, CENTER} : new int[0]);

        assertThat(temporada.burnedCells()).isEqualTo(1);
        assertThatThrownBy(() -> new ArrivalTime.Season(N, N, CELL, new boolean[3], 100, uniform(1), d -> new int[0]))
                .isInstanceOf(IllegalArgumentException.class);
        // horas de queima negativas, ou acima de 24 h com mais de um dia, sobreporiam os dias
        for (double invalido : new double[] {-1, 86_401, Double.NaN}) {
            assertThatThrownBy(() -> new ArrivalTime.Season(N, N, CELL, new boolean[N * N], invalido, uniform(1, 1),
                    d -> new int[0])).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(new ArrivalTime.Season(3, 1, CELL, new boolean[3], 86_400, uniform(1, 1), d -> new int[] {0})
                .burnedCells()).as("24 h por dia ainda vale").isEqualTo(3);
        assertThat(ArrivalTime.spread(3, 1, CELL, new int[] {0}, (c, az) -> 1, 1e6, new boolean[3])[2])
                .as("num dia só, o orçamento é livre").isCloseTo(60, within(1e-9));
    }

    @Test
    void focoNaBarreiraOuJaQueimadoNaoAcendeDeNovoEFocoDoDiaAcendeNoComecoDele() {
        boolean[] blocked = new boolean[N * N];
        blocked[cell(10, 10)] = true;
        var temporada = new ArrivalTime.Season(N, N, CELL, blocked, 3600, uniform(0, 0),
                d -> d == 0 ? new int[] {cell(10, 10), CENTER} : new int[] {CENTER, cell(20, 20)});

        assertThat(temporada.arrivalDay(cell(10, 10))).isEqualTo(-1);
        assertThat(temporada.arrivalDay(CENTER)).isZero();
        assertThat(temporada.arrivalDay(cell(20, 20))).isEqualTo(1);
        assertThat(temporada.arrivalTime(cell(20, 20))).isEqualTo(3600);
        assertThat(temporada.burnedCells()).isEqualTo(2);
    }
}
