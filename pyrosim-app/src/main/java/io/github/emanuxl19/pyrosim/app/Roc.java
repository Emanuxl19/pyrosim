package io.github.emanuxl19.pyrosim.app;

import java.util.Arrays;
import java.util.Comparator;

/** Área sob a curva ROC: a chance de um positivo ter nota maior que um negativo, com empate valendo meio. */
final class Roc {

    private Roc() {
    }

    /**
     * Pela soma de postos (Mann-Whitney): ordena as notas, dá a cada grupo empatado o posto médio e compara a soma
     * dos postos dos positivos com o mínimo possível, {@code n1 (n1 + 1) / 2}.
     */
    static double auc(double[] scores, boolean[] positive) {
        int n = scores.length;
        long positives = 0;
        for (boolean p : positive) {
            positives += p ? 1 : 0;
        }
        long negatives = n - positives;
        if (positives == 0 || negatives == 0) {
            throw new IllegalArgumentException("a AUC precisa de positivos e de negativos");
        }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble(i -> scores[i]));
        double rankSum = 0;
        for (int start = 0; start < n;) {
            int end = start;
            while (end < n && scores[order[end]] == scores[order[start]]) {
                end++;
            }
            double meanRank = (start + 1 + end) / 2.0; // postos start + 1 até end
            for (int k = start; k < end; k++) {
                rankSum += positive[order[k]] ? meanRank : 0;
            }
            start = end;
        }
        return (rankSum - positives * (positives + 1) / 2.0) / (positives * (double) negatives);
    }
}
