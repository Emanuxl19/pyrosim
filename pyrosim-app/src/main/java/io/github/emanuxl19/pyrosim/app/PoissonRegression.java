package io.github.emanuxl19.pyrosim.app;

import java.util.Arrays;

/**
 * Regressão de Poisson com ligação logarítmica, para contagens: {@code log E[y] = b0 + b1 x1 + ... + bp xp}.
 * <p>
 * O ajuste é por mínimos quadrados reponderados (IRLS), o método de Newton da verossimilhança de Poisson. A cada
 * volta, com a média atual {@code mu}, resolve {@code (X' W X) b = X' W z}, com peso {@code W = mu} e resposta de
 * trabalho {@code z = log mu + (y - mu) / mu}.
 */
final class PoissonRegression {

    private final double[] coefficients;

    private PoissonRegression(double[] coefficients) {
        this.coefficients = coefficients;
    }

    /** Ajusta com intercepto; cada linha de {@code x} traz as variáveis de uma observação. */
    static PoissonRegression fit(double[][] x, double[] y) {
        int n = y.length;
        int p = x[0].length + 1;
        double[] b = new double[p];
        b[0] = Math.log(Arrays.stream(y).average().orElse(0) + 1e-12);
        for (int iteration = 0; iteration < 100; iteration++) {
            double[][] normal = new double[p][p + 1]; // [X' W X | X' W z]
            for (int i = 0; i < n; i++) {
                double[] row = row(x[i]);
                double eta = dot(b, row);
                double mu = Math.exp(eta);
                double z = eta + (y[i] - mu) / mu;
                for (int j = 0; j < p; j++) {
                    for (int k = 0; k < p; k++) {
                        normal[j][k] += row[j] * mu * row[k];
                    }
                    normal[j][p] += row[j] * mu * z;
                }
            }
            double[] next = solve(normal);
            double change = 0;
            for (int j = 0; j < p; j++) {
                change = Math.max(change, Math.abs(next[j] - b[j]));
            }
            b = next;
            if (change < 1e-12) {
                break;
            }
        }
        return new PoissonRegression(b);
    }

    /** Intercepto primeiro, depois um coeficiente por variável. */
    double[] coefficients() {
        return coefficients.clone();
    }

    double predict(double[] features) {
        return Math.exp(dot(coefficients, row(features)));
    }

    /** Desvio de Poisson: {@code 2 Σ [y ln(y / mu) − (y − mu)]}, com o termo do log valendo 0 quando y = 0. */
    static double deviance(double[] y, double[] mu) {
        double sum = 0;
        for (int i = 0; i < y.length; i++) {
            sum += (y[i] > 0 ? y[i] * Math.log(y[i] / mu[i]) : 0) - (y[i] - mu[i]);
        }
        return 2 * sum;
    }

    private static double[] row(double[] features) {
        double[] row = new double[features.length + 1];
        row[0] = 1;
        System.arraycopy(features, 0, row, 1, features.length);
        return row;
    }

    private static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    /** Eliminação de Gauss com pivô parcial numa matriz aumentada {@code [A | c]}. */
    private static double[] solve(double[][] augmented) {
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
