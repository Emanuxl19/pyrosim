package io.github.emanuxl19.pyrosim.app;

import java.util.Arrays;
import java.util.Comparator;

/** Postos com empate pelo posto médio, e a correlação de Spearman, que é a de Pearson calculada sobre os postos. */
final class Ranks {

    private Ranks() {
    }

    /** Posto de cada valor (1 para o menor); valores iguais recebem a média dos postos que ocupam. */
    static double[] average(double[] values) {
        int n = values.length;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble(i -> values[i]));
        double[] ranks = new double[n];
        for (int start = 0; start < n;) {
            int end = start;
            while (end < n && values[order[end]] == values[order[start]]) {
                end++;
            }
            double mean = (start + 1 + end) / 2.0; // postos start + 1 até end
            for (int k = start; k < end; k++) {
                ranks[order[k]] = mean;
            }
            start = end;
        }
        return ranks;
    }

    static double spearman(double[] a, double[] b) {
        double[] ra = average(a);
        double[] rb = average(b);
        double meanA = Arrays.stream(ra).average().orElse(0);
        double meanB = Arrays.stream(rb).average().orElse(0);
        double covariance = 0;
        double varianceA = 0;
        double varianceB = 0;
        for (int i = 0; i < ra.length; i++) {
            covariance += (ra[i] - meanA) * (rb[i] - meanB);
            varianceA += (ra[i] - meanA) * (ra[i] - meanA);
            varianceB += (rb[i] - meanB) * (rb[i] - meanB);
        }
        return covariance / Math.sqrt(varianceA * varianceB);
    }
}
