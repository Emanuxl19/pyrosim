package io.github.emanuxl19.pyrosim.app;

/**
 * Regressão linear por mínimos quadrados, com intercepto: {@code y = b0 + b1 x1 + ... + bp xp}. Resolve as equações
 * normais {@code (X' X) b = X' y}. Serve para o logaritmo do total de focos de um ano, em que um erro de +0,7 é
 * o dobro e um de −0,7 é a metade, e todos os anos pesam igual.
 */
final class LeastSquares {

    private final double[] coefficients;

    private LeastSquares(double[] coefficients) {
        this.coefficients = coefficients;
    }

    static LeastSquares fit(double[][] x, double[] y) {
        int p = x[0].length + 1;
        double[][] normal = new double[p][p + 1]; // [X' X | X' y]
        for (int i = 0; i < y.length; i++) {
            double[] row = row(x[i]);
            for (int j = 0; j < p; j++) {
                for (int k = 0; k < p; k++) {
                    normal[j][k] += row[j] * row[k];
                }
                normal[j][p] += row[j] * y[i];
            }
        }
        return new LeastSquares(LinearSystem.solve(normal));
    }

    /** A previsão de cada ponto com a reta ajustada sem ele: o erro de quem nunca viu aquele ano. */
    static double[] leaveOneOut(double[][] x, double[] y) {
        double[] predicted = new double[y.length];
        for (int out = 0; out < y.length; out++) {
            double[][] trainX = new double[y.length - 1][];
            double[] trainY = new double[y.length - 1];
            for (int i = 0, k = 0; i < y.length; i++) {
                if (i != out) {
                    trainX[k] = x[i];
                    trainY[k++] = y[i];
                }
            }
            predicted[out] = fit(trainX, trainY).predict(x[out]);
        }
        return predicted;
    }

    /** Intercepto primeiro, depois um coeficiente por variável. */
    double[] coefficients() {
        return coefficients.clone();
    }

    double predict(double[] features) {
        double[] row = row(features);
        double sum = 0;
        for (int j = 0; j < row.length; j++) {
            sum += coefficients[j] * row[j];
        }
        return sum;
    }

    private static double[] row(double[] features) {
        double[] row = new double[features.length + 1];
        row[0] = 1;
        System.arraycopy(features, 0, row, 1, features.length);
        return row;
    }
}
