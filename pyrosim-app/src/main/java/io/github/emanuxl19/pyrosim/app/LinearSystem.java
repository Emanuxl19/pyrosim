package io.github.emanuxl19.pyrosim.app;

/** Sistemas lineares pequenos (as equações normais das regressões), por eliminação de Gauss com pivô parcial. */
final class LinearSystem {

    private LinearSystem() {
    }

    /** Resolve {@code A b = c} dada a matriz aumentada {@code [A | c]}, que é alterada no caminho. */
    static double[] solve(double[][] augmented) {
        int p = augmented.length;
        for (int col = 0; col < p; col++) {
            int pivot = col;
            for (int r = col + 1; r < p; r++) {
                if (Math.abs(augmented[r][col]) > Math.abs(augmented[pivot][col])) {
                    pivot = r;
                }
            }
            double[] swap = augmented[col];
            augmented[col] = augmented[pivot];
            augmented[pivot] = swap;
            for (int r = col + 1; r < p; r++) {
                double factor = augmented[r][col] / augmented[col][col];
                for (int c = col; c <= p; c++) {
                    augmented[r][c] -= factor * augmented[col][c];
                }
            }
        }
        double[] solution = new double[p];
        for (int r = p - 1; r >= 0; r--) {
            double sum = augmented[r][p];
            for (int c = r + 1; c < p; c++) {
                sum -= augmented[r][c] * solution[c];
            }
            solution[r] = sum / augmented[r][r];
        }
        return solution;
    }
}
