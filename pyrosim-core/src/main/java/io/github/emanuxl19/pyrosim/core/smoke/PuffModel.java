package io.github.emanuxl19.pyrosim.core.smoke;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * Transporte da fumaça por puffs gaussianos (modelo lagrangiano). Cada puff tem um centro que anda com o vento, uma
 * largura que cresce com a difusão horizontal e uma massa que cai com o tempo de vida; a fumaça fica misturada numa
 * camada de altura constante. A concentração num ponto é a soma das gaussianas:
 * C = Σ m / (2π σ² H) × e^(−d²/2σ²).
 * <p>
 * Os puffs ficam em arrays paralelos (são centenas de milhares por mês). O passo é o do ponto médio: o vento do meio
 * do caminho, que segue melhor um vento que muda no espaço do que o passo de Euler. Puff velho sai.
 */
public final class PuffModel {

    /** Metros por grau de latitude (e de longitude no equador), numa Terra esférica de 6.378 km. */
    public static final double METERS_PER_DEGREE = 111_320;
    /** Além de 6σ, a contribuição é menor que 1,6 × 10⁻⁸ do pico: fica de fora da soma. */
    private static final double CUTOFF_SIGMAS_SQUARED = 36;
    private static final int BLOCK = 4096;
    /** Puffs de um grupo da grade: os fatores de 64 puffs numa grade de 125 × 125 cabem em 128 KB. */
    private static final int CHUNK = 64;
    /** Linhas de uma faixa da grade: 8 linhas de 125 pontos são 8 KB, dentro da cache L1. */
    private static final int ROWS = 8;

    /**
     * @param sigma0Meters       largura inicial do puff
     * @param diffusivity        difusão horizontal K, em m²/s: σ² = σ₀² + 2Kt
     * @param lifetimeSeconds    tempo de vida τ: m = m₀ e^(−t/τ); infinito sem decaimento
     * @param mixingHeightMeters altura da camada em que a fumaça fica misturada
     * @param maxAgeSeconds      idade em que o puff sai
     */
    public record Parameters(double sigma0Meters, double diffusivity, double lifetimeSeconds, double mixingHeightMeters,
                             double maxAgeSeconds) {

        /** σ₀ = 2 km, K = 5 × 10⁴ m²/s, τ = 4 dias, H = 1.500 m, saída aos 10 dias (fase 23). */
        public static final Parameters DEFAULT = new Parameters(2000, 5e4, 4 * 86_400, 1500, 10 * 86_400);

        public Parameters {
            if (sigma0Meters <= 0 || diffusivity < 0 || lifetimeSeconds <= 0 || mixingHeightMeters <= 0
                    || maxAgeSeconds <= 0) {
                throw new IllegalArgumentException("parâmetros do puff fora do domínio: " + sigma0Meters + ", "
                        + diffusivity + ", " + lifetimeSeconds + ", " + mixingHeightMeters + ", " + maxAgeSeconds);
            }
        }
    }

    private final WindField wind;
    private final Parameters parameters;
    private double time;
    private int size;
    private double[] latitude = new double[1024];
    private double[] longitude = new double[1024];
    private double[] mass0 = new double[1024];
    private double[] age = new double[1024];
    private int[] tag = new int[1024];

    public PuffModel(WindField wind, Parameters parameters) {
        this.wind = wind;
        this.parameters = parameters;
    }

    /**
     * Os mesmos puffs, no mesmo instante, andando daqui em diante com {@code otherWind}: o galho de uma previsão. A
     * cópia e o original não compartilham nada.
     */
    public PuffModel copy(WindField otherWind) {
        PuffModel c = new PuffModel(otherWind, parameters);
        c.time = time;
        c.size = size;
        c.latitude = Arrays.copyOf(latitude, latitude.length);
        c.longitude = Arrays.copyOf(longitude, longitude.length);
        c.mass0 = Arrays.copyOf(mass0, mass0.length);
        c.age = Arrays.copyOf(age, age.length);
        c.tag = Arrays.copyOf(tag, tag.length);
        return c;
    }

    /**
     * Os puffs vivos num instante, para guardar e retomar o cálculo depois (fase 33): as posições, as massas iniciais, as
     * idades e as etiquetas, um índice por puff. Os arrays entram e saem copiados.
     */
    public static final class State {

        private final double time;
        private final double[] latitude;
        private final double[] longitude;
        private final double[] mass0;
        private final double[] age;
        private final int[] tag;

        public State(double time, double[] latitude, double[] longitude, double[] mass0, double[] age, int[] tag) {
            int n = latitude.length;
            if (longitude.length != n || mass0.length != n || age.length != n || tag.length != n) {
                throw new IllegalArgumentException("um valor por puff em cada array: " + n + ", " + longitude.length
                        + ", " + mass0.length + ", " + age.length + ", " + tag.length);
            }
            this.time = time;
            this.latitude = latitude.clone();
            this.longitude = longitude.clone();
            this.mass0 = mass0.clone();
            this.age = age.clone();
            this.tag = tag.clone();
        }

        /** Segundos desde o início do campo de vento. */
        public double time() {
            return time;
        }

        /** Quantos puffs. */
        public int size() {
            return latitude.length;
        }

        public double[] latitudes() {
            return latitude.clone();
        }

        public double[] longitudes() {
            return longitude.clone();
        }

        /** As massas na saída, em gramas, antes do decaimento. */
        public double[] initialMasses() {
            return mass0.clone();
        }

        /** As idades, em segundos. */
        public double[] ages() {
            return age.clone();
        }

        public int[] tags() {
            return tag.clone();
        }
    }

    /** Os puffs vivos agora. */
    public State state() {
        return new State(time, Arrays.copyOf(latitude, size), Arrays.copyOf(longitude, size),
                Arrays.copyOf(mass0, size), Arrays.copyOf(age, size), Arrays.copyOf(tag, size));
    }

    /**
     * Os puffs de {@code state}, andando daqui em diante com {@code wind}: com o mesmo vento e as mesmas solturas, o
     * cálculo segue igual, bit a bit, ao de não ter parado.
     */
    public static PuffModel resume(WindField wind, Parameters parameters, State state) {
        PuffModel model = new PuffModel(wind, parameters);
        int capacity = Math.max(1024, state.size());
        model.time = state.time;
        model.size = state.size();
        model.latitude = Arrays.copyOf(state.latitude, capacity);
        model.longitude = Arrays.copyOf(state.longitude, capacity);
        model.mass0 = Arrays.copyOf(state.mass0, capacity);
        model.age = Arrays.copyOf(state.age, capacity);
        model.tag = Arrays.copyOf(state.tag, capacity);
        return model;
    }

    /** Segundos desde o início do campo de vento. */
    public double time() {
        return time;
    }

    /** Quantos puffs estão vivos. */
    public int size() {
        return size;
    }

    /**
     * Solta um puff agora.
     *
     * @param massGrams massa de PM2.5 solta, em gramas
     * @param tag       etiqueta para separar a concentração por origem ({@link #concentration(double, double, double[])})
     */
    public void release(double lat, double lon, double massGrams, int tag) {
        if (size == latitude.length) {
            int capacity = size * 2;
            latitude = Arrays.copyOf(latitude, capacity);
            longitude = Arrays.copyOf(longitude, capacity);
            mass0 = Arrays.copyOf(mass0, capacity);
            age = Arrays.copyOf(age, capacity);
            this.tag = Arrays.copyOf(this.tag, capacity);
        }
        latitude[size] = lat;
        longitude[size] = lon;
        mass0[size] = massGrams;
        age[size] = 0;
        this.tag[size] = tag;
        size++;
    }

    /** Anda {@code dt} segundos: cada puff com o vento do ponto médio, todos envelhecem e os velhos saem. */
    public void step(double dt) {
        double t = time;
        int n = size;
        // blocos de puffs, cada um com o seu vetor do vento: um array por puff e por passo seriam ~300 milhões por mês
        IntStream.range(0, (n + BLOCK - 1) / BLOCK).parallel().forEach(block -> {
            double[] w = new double[2];
            for (int i = block * BLOCK; i < Math.min(n, (block + 1) * BLOCK); i++) {
                wind.at(latitude[i], longitude[i], t, w);
                double midLat = latitude[i] + w[1] * dt / 2 / METERS_PER_DEGREE;
                double midLon = longitude[i] + w[0] * dt / 2 / metersPerDegreeLongitude(latitude[i]);
                wind.at(midLat, midLon, t + dt / 2, w);
                latitude[i] += w[1] * dt / METERS_PER_DEGREE;
                longitude[i] += w[0] * dt / metersPerDegreeLongitude(midLat);
                age[i] += dt;
            }
        });
        time += dt;
        int kept = 0;
        for (int i = 0; i < size; i++) {
            if (age[i] < parameters.maxAgeSeconds()) {
                latitude[kept] = latitude[i];
                longitude[kept] = longitude[i];
                mass0[kept] = mass0[i];
                age[kept] = age[i];
                tag[kept] = tag[i];
                kept++;
            }
        }
        size = kept;
    }

    private static double metersPerDegreeLongitude(double lat) {
        return METERS_PER_DEGREE * Math.cos(Math.toRadians(lat));
    }

    public double latitude(int i) {
        return latitude[i];
    }

    public double longitude(int i) {
        return longitude[i];
    }

    /** Massa atual do puff, em gramas. */
    public double mass(int i) {
        return mass0[i] * Math.exp(-age[i] / parameters.lifetimeSeconds());
    }

    /** Largura atual do puff, em metros. */
    public double sigma(int i) {
        return Math.sqrt(sigmaSquared(i));
    }

    private double sigmaSquared(int i) {
        double s0 = parameters.sigma0Meters();
        return s0 * s0 + 2 * parameters.diffusivity() * age[i];
    }

    /**
     * Soma em {@code out} ({@code y * longitudes.length + x}) a concentração de PM2.5, em g/m³, em cada ponto da grade
     * de {@code latitudes} × {@code longitudes}.
     * <p>
     * A gaussiana de cada puff se separa num fator por linha e outro por coluna: são 250 exponenciais por puff numa
     * grade de 125 × 125, no lugar de 15.625. Para separar, a distância em longitude usa o cosseno da latitude do
     * puff, e não a média dos cossenos do puff e do ponto como {@link #concentration(double, double)}: na linha do
     * puff as duas contas são iguais, e longe dela a diferença cresce com a distância. Os puffs vão em blocos fixos,
     * somados na ordem dos blocos: o resultado não depende do número de núcleos.
     * <p>
     * Fase 33: cada fator fica de fora além de 6σ no seu eixo (em {@link #concentration(double, double)}, o corte é pela
     * distância, e nos cantos os dois diferem por menos de e⁻¹⁸ do pico), e só as colunas e as
     * linhas dentro de 6σ somam. Sem o corte, a exponencial e o produto longe do puff caíam abaixo de 10⁻³⁰⁸, onde a CPU
     * faz cada conta por um caminho lento, e a soma em cada ponto era 83% do tempo da fumaça do mês. Com o corte, a grade
     * fica dentro de 10⁻⁶ do máximo da grade de {@link #addConcentrationGridPerPuff} (a tolerância da fase); dentro de 6σ
     * de um puff só, igual bit a bit. Os puffs vão em grupos de {@value #CHUNK}, e a grade em faixas de {@value #ROWS}
     * linhas, e cada ponto soma os puffs na mesma ordem da grade puff a puff.
     */
    public void addConcentrationGrid(double[] latitudes, double[] longitudes, double[] out) {
        int width = longitudes.length;
        int height = latitudes.length;
        checkGrid(width, height, out);
        int n = size;
        int blocks = (n + BLOCK - 1) / BLOCK;
        double[][] partial = new double[blocks][];
        IntStream.range(0, blocks).parallel().forEach(block -> {
            double[] sum = new double[out.length];
            double[] gx = new double[CHUNK * width];
            double[] gy = new double[CHUNK * height];
            // a primeira e a última coluna, e a primeira e a última linha, dentro de 6σ de cada puff do grupo
            int[] ranges = new int[CHUNK * 4];
            int to = Math.min(n, (block + 1) * BLOCK);
            for (int first = block * BLOCK; first < to; first += CHUNK) {
                int count = Math.min(CHUNK, to - first);
                for (int j = 0; j < count; j++) {
                    factors(first + j, latitudes, longitudes, gx, j * width, gy, j * height, ranges, j * 4);
                }
                for (int y0 = 0; y0 < height; y0 += ROWS) {
                    int y1 = Math.min(height, y0 + ROWS);
                    for (int j = 0; j < count; j++) {
                        int gxOffset = j * width;
                        int gyOffset = j * height;
                        int xFirst = ranges[j * 4];
                        int xLast = ranges[j * 4 + 1];
                        int yEnd = Math.min(y1, ranges[j * 4 + 3] + 1);
                        for (int y = Math.max(y0, ranges[j * 4 + 2]); y < yEnd; y++) {
                            double row = gy[gyOffset + y];
                            if (row <= 0) {
                                continue;
                            }
                            int offset = y * width;
                            for (int x = xFirst; x <= xLast; x++) {
                                sum[offset + x] += row * gx[gxOffset + x];
                            }
                        }
                    }
                }
            }
            partial[block] = sum;
        });
        for (double[] sum : partial) {
            for (int k = 0; k < out.length; k++) {
                out[k] += sum[k];
            }
        }
    }

    /**
     * O fator de cada coluna e o de cada linha (com a amplitude) da gaussiana do puff {@code i}, cortados além de 6σ, e
     * em {@code ranges} a primeira e a última coluna e a primeira e a última linha que ficaram dentro (sem nenhuma, a
     * última fica antes da primeira). Sem o corte, a exponencial e o produto longe do puff caem abaixo de 10⁻³⁰⁸, onde a
     * CPU faz cada conta por um caminho lento.
     */
    private void factors(int i, double[] latitudes, double[] longitudes, double[] gx, int gxOffset, double[] gy,
                         int gyOffset, int[] ranges, int rangeOffset) {
        double s2 = sigmaSquared(i);
        double cutoff = CUTOFF_SIGMAS_SQUARED * s2;
        double amplitude = mass(i) / (2 * Math.PI * s2 * parameters.mixingHeightMeters());
        double metersPerLon = METERS_PER_DEGREE * Math.cos(Math.toRadians(latitude[i]));
        int xFirst = longitudes.length;
        int xLast = -1;
        for (int x = 0; x < longitudes.length; x++) {
            double dx = (longitudes[x] - longitude[i]) * metersPerLon;
            if (dx * dx > cutoff) {
                gx[gxOffset + x] = 0;
            } else {
                gx[gxOffset + x] = Math.exp(-dx * dx / (2 * s2));
                xFirst = Math.min(xFirst, x);
                xLast = x;
            }
        }
        int yFirst = latitudes.length;
        int yLast = -1;
        for (int y = 0; y < latitudes.length; y++) {
            double dy = (latitudes[y] - latitude[i]) * METERS_PER_DEGREE;
            if (dy * dy > cutoff) {
                gy[gyOffset + y] = 0;
            } else {
                gy[gyOffset + y] = amplitude * Math.exp(-dy * dy / (2 * s2));
                yFirst = Math.min(yFirst, y);
                yLast = y;
            }
        }
        ranges[rangeOffset] = xFirst;
        ranges[rangeOffset + 1] = xLast;
        ranges[rangeOffset + 2] = yFirst;
        ranges[rangeOffset + 3] = yLast;
    }

    private static void checkGrid(int width, int height, double[] out) {
        if (out.length != width * height) {
            throw new IllegalArgumentException("a grade tem " + width + " x " + height + " pontos, não " + out.length);
        }
    }

    /**
     * A mesma soma do {@link #addConcentrationGrid}, puff a puff pela grade inteira, como antes da fase 33: a referência
     * dos testes e do {@code --smoke=exact} da janela.
     */
    public void addConcentrationGridPerPuff(double[] latitudes, double[] longitudes, double[] out) {
        int width = longitudes.length;
        int height = latitudes.length;
        checkGrid(width, height, out);
        int n = size;
        int blocks = (n + BLOCK - 1) / BLOCK;
        double[][] partial = new double[blocks][];
        IntStream.range(0, blocks).parallel().forEach(block -> {
            double[] sum = new double[out.length];
            double[] gx = new double[width];
            double[] gy = new double[height];
            for (int i = block * BLOCK; i < Math.min(n, (block + 1) * BLOCK); i++) {
                double s2 = sigmaSquared(i);
                double amplitude = mass(i) / (2 * Math.PI * s2 * parameters.mixingHeightMeters());
                double metersPerLon = METERS_PER_DEGREE * Math.cos(Math.toRadians(latitude[i]));
                for (int x = 0; x < width; x++) {
                    double dx = (longitudes[x] - longitude[i]) * metersPerLon;
                    gx[x] = Math.exp(-dx * dx / (2 * s2));
                }
                for (int y = 0; y < height; y++) {
                    double dy = (latitudes[y] - latitude[i]) * METERS_PER_DEGREE;
                    gy[y] = amplitude * Math.exp(-dy * dy / (2 * s2));
                }
                for (int y = 0; y < height; y++) {
                    double row = gy[y];
                    if (row <= 0) {
                        // longe do puff a exponencial vira zero: a linha não soma nada
                        continue;
                    }
                    int offset = y * width;
                    for (int x = 0; x < width; x++) {
                        sum[offset + x] += row * gx[x];
                    }
                }
            }
            partial[block] = sum;
        });
        for (double[] sum : partial) {
            for (int k = 0; k < out.length; k++) {
                out[k] += sum[k];
            }
        }
    }

    /** Concentração de PM2.5 no ponto, em g/m³. */
    public double concentration(double lat, double lon) {
        return concentration(lat, lon, null);
    }

    /**
     * O mesmo, somando também a contribuição de cada etiqueta em {@code byTag} (zerado antes), se não for nulo. A
     * soma é na ordem dos puffs, para o resultado não depender do número de núcleos.
     */
    public double concentration(double lat, double lon, double[] byTag) {
        if (byTag != null) {
            Arrays.fill(byTag, 0);
        }
        double cosine = Math.cos(Math.toRadians(lat));
        double total = 0;
        for (int i = 0; i < size; i++) {
            double s2 = sigmaSquared(i);
            double dy = (latitude[i] - lat) * METERS_PER_DEGREE;
            double dx = (longitude[i] - lon) * METERS_PER_DEGREE
                    * (cosine + Math.cos(Math.toRadians(latitude[i]))) / 2;
            double d2 = dx * dx + dy * dy;
            if (d2 > CUTOFF_SIGMAS_SQUARED * s2) {
                continue;
            }
            double c = mass(i) / (2 * Math.PI * s2 * parameters.mixingHeightMeters()) * Math.exp(-d2 / (2 * s2));
            total += c;
            if (byTag != null) {
                byTag[tag[i]] += c;
            }
        }
        return total;
    }
}
