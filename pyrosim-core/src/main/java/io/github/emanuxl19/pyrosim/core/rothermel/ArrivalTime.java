package io.github.emanuxl19.pyrosim.core.rothermel;

import io.github.emanuxl19.pyrosim.core.CounterRng;
import java.util.Arrays;
import java.util.PriorityQueue;
import java.util.function.IntFunction;

/**
 * Tempo mínimo de chegada do fogo na grade (Finney, 2002): o caminho mais rápido de uma fonte até cada célula, com a
 * velocidade de cada célula na direção do passo. Os vizinhos são 16 (os 8 de sempre e os 8 saltos de cavalo), para a
 * frente de um campo uniforme sair quase redonda em vez de octogonal. Um passo não atravessa célula bloqueada: o
 * diagonal precisa de uma das duas laterais livre, e o de cavalo, das duas células que a linha cruza.
 * <p>
 * A grade tem a linha 0 no sul, e o azimute é medido do norte, no sentido horário, em radianos.
 */
public final class ArrivalTime {

    /** A velocidade da célula numa direção, em m/s; zero ou menos não propaga. */
    @FunctionalInterface
    public interface SpreadRates {
        double rate(int cell, double azimuthRadians);
    }

    /** As brasas de cada célula em cada dia. */
    public interface Embers {
        /** A distância máxima (m) das brasas que saem da célula no dia; zero ou menos não lança. */
        double maxDistance(int cell, int day);

        /** Para onde o vento sopra no dia, em radianos do norte no sentido horário. */
        double azimuth(int day);

        /** A probabilidade de uma brasa acender a célula onde cai, no dia. */
        double ignitionProbability(int cell, int day);
    }

    /** Desvio máximo da brasa para cada lado da direção do vento. */
    private static final double EMBER_SPREAD = Math.toRadians(15);

    /** Deslocamentos (dx para leste, dy para norte) dos 16 vizinhos. */
    private static final int[][] STEPS = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1},
            {2, 1}, {1, 2}, {-1, 2}, {-2, 1}, {-2, -1}, {-1, -2}, {1, -2}, {2, -1}};
    private static final double[] AZIMUTH = new double[STEPS.length];

    static {
        for (int k = 0; k < STEPS.length; k++) {
            AZIMUTH[k] = Math.atan2(STEPS[k][0], STEPS[k][1]);
        }
    }

    private ArrivalTime() {
    }

    /**
     * O tempo de chegada (s) de cada célula a partir das fontes (todas acesas no instante zero), com as mesmas
     * velocidades, até {@code budget} segundos; infinito onde o fogo não chega antes disso. É a {@link Season} de um
     * dia só.
     */
    public static double[] spread(int width, int height, double cellMeters, int[] sources, SpreadRates rates,
                                  double budget, boolean[] blocked) {
        return new Season(width, height, cellMeters, blocked, budget, new SpreadRates[] {rates}, d -> sources).time;
    }

    /**
     * Uma temporada de vários dias, no relógio das horas de queima: o dia {@code d} é o intervalo
     * [d·B, (d+1)·B) desse relógio, e a noite não conta. Os focos do dia {@code d} acendem no começo dele. Um passo de
     * comprimento L anda, em cada dia, com a velocidade daquele dia, 2 / (1/R_origem + 1/R_destino) na direção do
     * passo: o que andou num dia continua no seguinte, e um dia em que o passo não anda (velocidade zero, combustível
     * úmido demais) apaga o fogo que passava por ele. O que queimou não queima de novo.
     * <p>
     * Com brasas, cada célula alcançada pela frente ou acesa por foco lança {@code n} brasas quando queima. Cada uma
     * cai a uma distância sorteada entre zero e a máxima, na direção do vento com até 15° de desvio para cada lado, e
     * acende a célula onde cai, no mesmo instante, com a probabilidade de ignição dela, se a célula estiver livre e
     * ainda não tiver queimado. A célula acesa por brasa não lança brasas: ela precisa queimar a vizinha antes. O
     * sorteio de cada brasa depende só da semente, da célula de origem e do número da brasa.
     */
    public static final class Season {

        private final double[] time;
        private final int[] arrivalDay;
        private int burnedCells;
        private int[] spotSources = new int[16];
        private int[] spotTargets = new int[16];
        private int spots;

        /**
         * @param burnSeconds horas de queima por dia, em segundos
         * @param days        as velocidades de cada dia
         * @param ignitions   as células que acendem em cada dia (0 = o primeiro)
         */
        public Season(int width, int height, double cellMeters, boolean[] blocked, double burnSeconds,
                      SpreadRates[] days, IntFunction<int[]> ignitions) {
            this(width, height, cellMeters, blocked, burnSeconds, days, ignitions, null, 0, 0);
        }

        /**
         * A temporada com brasas.
         *
         * @param embers        as brasas de cada célula ({@code null} sem brasas)
         * @param embersPerCell quantas brasas cada célula lança
         * @param seed          semente do sorteio das brasas
         */
        public Season(int width, int height, double cellMeters, boolean[] blocked, double burnSeconds,
                      SpreadRates[] days, IntFunction<int[]> ignitions, Embers embers, int embersPerCell, long seed) {
            if (blocked.length != width * height) {
                throw new IllegalArgumentException("a máscara precisa de uma célula por célula da grade");
            }
            // num dia só, o orçamento é livre; com mais dias, acima de 24 h os dias se sobreporiam
            if (!(burnSeconds >= 0) || days.length > 1 && burnSeconds > 86_400) {
                throw new IllegalArgumentException("horas de queima por dia fora de 0 a 24 h: " + burnSeconds + " s");
            }
            time = new double[width * height];
            arrivalDay = new int[width * height];
            Arrays.fill(time, Double.POSITIVE_INFINITY);
            Arrays.fill(arrivalDay, -1);
            PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
            for (int d = 0; d < days.length; d++) {
                for (int cell : ignitions.apply(d)) {
                    double start = d * burnSeconds;
                    if (!blocked[cell] && start < time[cell]) {
                        time[cell] = start;
                        arrivalDay[cell] = d;
                        queue.add(new double[] {start, cell});
                    }
                }
            }
            double[] length = new double[STEPS.length];
            for (int k = 0; k < STEPS.length; k++) {
                length[k] = Math.hypot(STEPS[k][0], STEPS[k][1]) * cellMeters;
            }
            int[] dayOfArrival = new int[1];
            boolean[] litBySpot = new boolean[width * height];
            while (!queue.isEmpty()) {
                double[] head = queue.poll();
                int cell = (int) head[1];
                if (head[0] > time[cell]) {
                    continue;
                }
                burnedCells++;
                int x = cell % width;
                int y = cell / width;
                if (embers != null && !litBySpot[cell]) {
                    int day = arrivalDay[cell];
                    double reach = embers.maxDistance(cell, day);
                    double azimuth = embers.azimuth(day);
                    for (int k = 0; k < embersPerCell && reach > 0; k++) {
                        double r = reach * CounterRng.uniform(seed, 3 * k, cell);
                        double angle = azimuth + EMBER_SPREAD * (2 * CounterRng.uniform(seed, 3 * k + 1, cell) - 1);
                        int tx = x + (int) Math.round(r * Math.sin(angle) / cellMeters);
                        int ty = y + (int) Math.round(r * Math.cos(angle) / cellMeters);
                        if (tx < 0 || ty < 0 || tx >= width || ty >= height) {
                            continue;
                        }
                        int target = ty * width + tx;
                        if (blocked[target] || time[target] <= head[0]
                                || CounterRng.uniform(seed, 3 * k + 2, cell) >= embers.ignitionProbability(target, day)) {
                            continue;
                        }
                        time[target] = head[0];
                        arrivalDay[target] = day;
                        litBySpot[target] = true;
                        queue.add(new double[] {head[0], target});
                        recordSpot(cell, target);
                    }
                }
                for (int k = 0; k < STEPS.length; k++) {
                    int nx = x + STEPS[k][0];
                    int ny = y + STEPS[k][1];
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                        continue;
                    }
                    int next = ny * width + nx;
                    if (blocked[next] || time[next] <= head[0] || crossesBlocked(x, y, STEPS[k], width, blocked)) {
                        continue;
                    }
                    double arrival = traverse(head[0], arrivalDay[cell], length[k], cell, next, AZIMUTH[k], days,
                            burnSeconds, dayOfArrival);
                    if (arrival < time[next]) {
                        time[next] = arrival;
                        arrivalDay[next] = dayOfArrival[0];
                        queue.add(new double[] {arrival, next});
                    }
                }
            }
        }

        private void recordSpot(int source, int target) {
            if (spots == spotSources.length) {
                spotSources = Arrays.copyOf(spotSources, 2 * spots);
                spotTargets = Arrays.copyOf(spotTargets, 2 * spots);
            }
            spotSources[spots] = source;
            spotTargets[spots] = target;
            spots++;
        }

        /** Quantas células queimaram. */
        public int burnedCells() {
            return burnedCells;
        }

        /** As células de onde saíram as brasas que acenderam, na ordem em que acenderam. */
        public int[] spotSources() {
            return Arrays.copyOf(spotSources, spots);
        }

        /** As células que as brasas acenderam, na mesma ordem de {@link #spotSources}. */
        public int[] spotTargets() {
            return Arrays.copyOf(spotTargets, spots);
        }

        /** O dia (0 = o primeiro) em que o fogo chegou à célula; −1 se não chegou. */
        public int arrivalDay(int cell) {
            return arrivalDay[cell];
        }

        /** O instante de chegada no relógio das horas de queima, em segundos; infinito se não chegou. */
        public double arrivalTime(int cell) {
            return time[cell];
        }

        /** As células queimadas, numa cópia. */
        public boolean[] burned() {
            boolean[] burned = new boolean[time.length];
            for (int i = 0; i < burned.length; i++) {
                burned[i] = arrivalDay[i] >= 0;
            }
            return burned;
        }
    }

    /**
     * Quando o fogo que sai de {@code from} no instante {@code start} (do dia {@code startDay}) chega a {@code to},
     * andando dia a dia com a velocidade de cada dia; infinito se algum dia não anda ou se o mês acaba antes.
     */
    private static double traverse(double start, int startDay, double length, int from, int to, double azimuth,
                                   SpreadRates[] days, double burnSeconds, int[] dayOfArrival) {
        double t = start;
        double remaining = length;
        for (int day = startDay; day < days.length; day++) {
            double end = (day + 1) * burnSeconds;
            if (t < end) {
                double a = days[day].rate(from, azimuth);
                double b = days[day].rate(to, azimuth);
                if (a <= 0 || b <= 0) {
                    return Double.POSITIVE_INFINITY;
                }
                double rate = 2 / (1 / a + 1 / b);
                double reach = t + remaining / rate;
                if (reach < end) {
                    dayOfArrival[0] = day;
                    return reach;
                }
                remaining -= rate * (end - t);
            }
            t = end;
        }
        return Double.POSITIVE_INFINITY;
    }

    /** Se o passo atravessa célula bloqueada: diagonal com as duas laterais bloqueadas, ou cavalo com uma das duas. */
    private static boolean crossesBlocked(int x, int y, int[] step, int width, boolean[] blocked) {
        int dx = step[0];
        int dy = step[1];
        if (Math.abs(dx) == 1 && Math.abs(dy) == 1) {
            return blocked[y * width + x + dx] && blocked[(y + dy) * width + x];
        }
        if (Math.abs(dx) == 2) {
            // a linha cruza a célula ao lado e a de cima (ou de baixo) dela
            return blocked[y * width + x + dx / 2] || blocked[(y + dy) * width + x + dx / 2];
        }
        if (Math.abs(dy) == 2) {
            return blocked[(y + dy / 2) * width + x] || blocked[(y + dy / 2) * width + x + dx];
        }
        return false;
    }
}
