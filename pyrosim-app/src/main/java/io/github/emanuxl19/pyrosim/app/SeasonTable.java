package io.github.emanuxl19.pyrosim.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Focos de cada dia de uma estação em vários anos seguidos, com as variáveis de tempo de cada dia, para uma
 * regressão de Poisson validada deixando anos de fora.
 */
final class SeasonTable {

    private final int firstYear;
    private final double[][] counts;      // [ano - primeiro][dia]
    private final double[][][] features;  // [ano - primeiro][dia][variável]

    SeasonTable(int firstYear, double[][] counts, double[][][] features) {
        if (counts.length != features.length) {
            throw new IllegalArgumentException("contagens e variáveis com números de anos diferentes");
        }
        this.firstYear = firstYear;
        this.counts = counts;
        this.features = features;
    }

    int firstYear() {
        return firstYear;
    }

    int lastYear() {
        return firstYear + counts.length - 1;
    }

    double total(int year) {
        return total(year, 0, counts[year - firstYear].length);
    }

    /** Focos dos dias {@code from} (incluído) a {@code to} (excluído) da estação. */
    double total(int year, int from, int to) {
        double total = 0;
        for (int d = from; d < to; d++) {
            total += counts[year - firstYear][d];
        }
        return total;
    }

    /** Variáveis de um dia da estação. */
    double[] features(int year, int day) {
        return features[year - firstYear][day].clone();
    }

    /** Ajusta com os dias de todos os anos menos os de {@code excluded}. */
    PoissonRegression fit(int[] chosen, Collection<Integer> excluded) {
        List<double[]> x = new ArrayList<>();
        List<Double> y = new ArrayList<>();
        for (int year = firstYear; year <= lastYear(); year++) {
            if (!excluded.contains(year)) {
                for (int d = 0; d < counts[year - firstYear].length; d++) {
                    x.add(select(features[year - firstYear][d], chosen));
                    y.add(counts[year - firstYear][d]);
                }
            }
        }
        return PoissonRegression.fit(x.toArray(new double[0][]), y.stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** Média prevista de cada dia da estação do ano. */
    double[] predict(PoissonRegression fit, int year, int[] chosen) {
        double[][] yearFeatures = features[year - firstYear];
        double[] predicted = new double[yearFeatures.length];
        for (int d = 0; d < predicted.length; d++) {
            predicted[d] = fit.predict(select(yearFeatures[d], chosen));
        }
        return predicted;
    }

    static double[] select(double[] all, int[] chosen) {
        double[] result = new double[chosen.length];
        for (int k = 0; k < chosen.length; k++) {
            result[k] = all[chosen[k]];
        }
        return result;
    }

    /** Média dos {@code window} dias até cada dia, ele incluído; no começo da série, dos dias que existem. */
    static double[] trailingMean(double[] values, int window) {
        double[] mean = new double[values.length];
        double sum = 0;
        for (int d = 0; d < values.length; d++) {
            sum += values[d];
            if (d >= window) {
                sum -= values[d - window];
            }
            mean[d] = sum / Math.min(d + 1, window);
        }
        return mean;
    }
}
