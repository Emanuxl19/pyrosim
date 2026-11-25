package io.github.emanuxl19.pyrosim.app;

import java.util.SplittableRandom;

/**
 * Sorteia células de ignição na proporção de um peso por célula: a nota de um mapa de focos, zerada onde não há o
 * que queimar. Guarda a distribuição acumulada e acha a célula por busca binária, então cada sorteio custa
 * O(log n) mesmo numa grade de 262 mil células.
 */
final class IgnitionSampler {

    private final double[] cumulative;

    IgnitionSampler(double[] weights) {
        cumulative = new double[weights.length];
        double total = 0;
        for (int i = 0; i < weights.length; i++) {
            if (!(weights[i] >= 0) || Double.isInfinite(weights[i])) {
                throw new IllegalArgumentException("peso inválido na célula " + i + ": " + weights[i]);
            }
            total += weights[i];
            cumulative[i] = total;
        }
        if (!(total > 0)) {
            throw new IllegalArgumentException("o mapa não tem nenhuma célula com peso positivo");
        }
    }

    /** Uma célula sorteada. As de peso zero repetem o acumulado da anterior e por isso nunca são a primeira acima. */
    int sample(SplittableRandom rng) {
        double u = rng.nextDouble() * cumulative[cumulative.length - 1];
        int low = 0;
        int high = cumulative.length - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (cumulative[middle] > u) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return low;
    }

    /** Quantas ignições no dia: {@code expected} arredondado para cima com probabilidade igual à parte fracionária. */
    static int count(double expected, SplittableRandom rng) {
        if (!(expected >= 0) || Double.isInfinite(expected)) {
            throw new IllegalArgumentException("quantidade esperada inválida: " + expected);
        }
        int whole = (int) Math.floor(expected);
        return whole + (rng.nextDouble() < expected - whole ? 1 : 0);
    }
}
