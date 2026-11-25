package io.github.emanuxl19.pyrosim.app;

import java.util.Arrays;
import java.util.List;

/**
 * Persistência espacial dos focos: onde já houve fogo tende a haver de novo, porque o desmatamento avança em frentes
 * e o pasto é queimado todo ano. A nota de cada célula é a densidade dos focos de um período passado, suavizada por
 * um núcleo gaussiano de desvio {@code sigma} células. A suavização também absorve a imprecisão do pixel de 375 m
 * do VIIRS, mais de dez vezes maior que a célula de 30 m.
 */
final class FirePersistence {

    /** O núcleo vai até 8 desvios; além disso o peso fica abaixo de 1e-13 do centro. */
    private static final double KERNEL_SIGMAS = 8;

    private FirePersistence() {
    }

    /**
     * Densidade de focos por célula: cada foco soma uma gaussiana 2D que, numa grade sem bordas, soma 1. Feita em
     * duas passadas de uma dimensão (linhas e depois colunas), porque a gaussiana 2D é o produto de duas 1D.
     */
    static double[] density(int width, int height, List<Integer> cells, double sigma) {
        if (!(sigma > 0) || Double.isInfinite(sigma)) {
            throw new IllegalArgumentException("sigma deve ser positivo: " + sigma);
        }
        int full = (int) Math.ceil(KERNEL_SIGMAS * sigma);
        // nenhum par de células está mais longe que max(width, height) - 1 num eixo; o resto do núcleo só normaliza
        int radius = Math.min(full, Math.max(width, height) - 1);
        double total = 0;
        for (int d = -full; d <= full; d++) {
            total += Math.exp(-d * (double) d / (2 * sigma * sigma));
        }
        double[] kernel = new double[2 * radius + 1];
        for (int d = -radius; d <= radius; d++) {
            kernel[d + radius] = Math.exp(-d * (double) d / (2 * sigma * sigma)) / total;
        }

        double[] counts = new double[width * height];
        for (int cell : cells) {
            counts[cell]++;
        }
        double[] rows = new double[counts.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double value = counts[y * width + x];
                if (value != 0) {
                    for (int xx = Math.max(0, x - radius); xx <= Math.min(width - 1, x + radius); xx++) {
                        rows[y * width + xx] += value * kernel[xx - x + radius];
                    }
                }
            }
        }
        double[] result = new double[counts.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double value = rows[y * width + x];
                if (value != 0) {
                    for (int yy = Math.max(0, y - radius); yy <= Math.min(height - 1, y + radius); yy++) {
                        result[yy * width + x] += value * kernel[yy - y + radius];
                    }
                }
            }
        }
        return result;
    }

    /** As {@code fraction} das células de nota mais alta; num empate no corte, entra a de índice menor. */
    static boolean[] top(double[] scores, double fraction) {
        Integer[] order = new Integer[scores.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Double.compare(scores[b], scores[a]));
        boolean[] top = new boolean[scores.length];
        for (int k = 0; k < Math.round(fraction * scores.length); k++) {
            top[order[k]] = true;
        }
        return top;
    }

    /** Fração do peso total que cai nas células marcadas. */
    static double topShare(double[] weights, boolean[] top) {
        double inside = 0;
        double total = 0;
        for (int i = 0; i < weights.length; i++) {
            total += weights[i];
            inside += top[i] ? weights[i] : 0;
        }
        return inside / total;
    }

    /**
     * Peso de sorteio concentrado: a densidade relativa à máxima elevada a {@code gamma}, vezes a máscara de quem
     * pode queimar. Com gamma 1 é a própria densidade; acima de 1, o peso se junta onde a densidade é maior.
     */
    static double[] sharpen(double[] density, double[] mask, double gamma) {
        double max = Arrays.stream(density).max().orElse(0);
        double[] weights = new double[density.length];
        for (int i = 0; i < weights.length; i++) {
            weights[i] = Math.pow(density[i] / max, gamma) * mask[i];
        }
        return weights;
    }

    /**
     * O expoente que leva a fração do peso no topo a {@code target}. A fração cresce com o expoente, então basta uma
     * bisseção (geométrica, entre 1/16 e 64).
     */
    static double exponentFor(double[] density, double[] mask, boolean[] top, double target) {
        double low = 1.0 / 16;
        double high = 64;
        if (!(topShare(sharpen(density, mask, low), top) <= target && target <= topShare(sharpen(density, mask, high),
                top))) {
            throw new IllegalArgumentException("nenhum expoente entre 1/16 e 64 leva a fração no topo a " + target);
        }
        for (int i = 0; i < 60; i++) {
            double middle = Math.sqrt(low * high);
            if (topShare(sharpen(density, mask, middle), top) < target) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return Math.sqrt(low * high);
    }

    /** Tira uma margem de {@code margin} células de cada lado de uma grade de largura {@code bigWidth}. */
    static double[] crop(double[] big, int bigWidth, int margin, int width, int height) {
        double[] result = new double[width * height];
        for (int y = 0; y < height; y++) {
            System.arraycopy(big, (y + margin) * bigWidth + margin, result, y * width, width);
        }
        return result;
    }
}
