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
     * puff as duas contas são iguais, e longe dela a diferença cresce com a distância. Sem o corte em 6σ. Os puffs vão
     * em blocos fixos, somados na ordem dos blocos: o resultado não depende do número de núcleos.
     */
    public void addConcentrationGrid(double[] latitudes, double[] longitudes, double[] out) {
        int width = longitudes.length;
        int height = latitudes.length;
        if (out.length != width * height) {
            throw new IllegalArgumentException("a grade tem " + width + " x " + height + " pontos, não " + out.length);
        }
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
