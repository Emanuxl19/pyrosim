package io.github.emanuxl19.pyrosim.app;

/** Área sob a curva ROC: a chance de um positivo ter nota maior que um negativo, com empate valendo meio. */
final class Roc {

    private Roc() {
    }

    /**
     * Pela soma de postos (Mann-Whitney): dá a cada nota o seu posto, com os empatados no posto médio, e compara a
     * soma dos postos dos positivos com o mínimo possível, {@code n1 (n1 + 1) / 2}.
     */
    static double auc(double[] scores, boolean[] positive) {
        long positives = 0;
        for (boolean p : positive) {
            positives += p ? 1 : 0;
        }
        long negatives = scores.length - positives;
        if (positives == 0 || negatives == 0) {
            throw new IllegalArgumentException("a AUC precisa de positivos e de negativos");
        }
        double[] ranks = Ranks.average(scores);
        double rankSum = 0;
        for (int i = 0; i < ranks.length; i++) {
            rankSum += positive[i] ? ranks[i] : 0;
        }
        return (rankSum - positives * (positives + 1) / 2.0) / (positives * (double) negatives);
    }
}
