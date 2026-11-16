package io.github.emanuxl19.pyrosim.core;

/**
 * Gerador aleatório sem estado: o valor depende só de (semente, passo, célula).
 * <p>
 * Usa apenas operações de inteiro de 32 bits, então produz os mesmos bits na CPU e na GPU e não
 * depende da ordem em que as células são processadas.
 */
public final class CounterRng {

    private CounterRng() {
    }

    /** Número uniforme em [0, 1), com 24 bits de resolução. */
    public static float uniform(long seed, int step, int cell) {
        int h = mix((int) seed + 0x9e3779b9);
        h = mix(h ^ (int) (seed >>> 32));
        h = mix(h ^ step);
        h = mix(h ^ cell);
        return (h >>> 8) * 0x1.0p-24f;
    }

    // lowbias32 (Chris Wellons, hash-prospector): bijeção de 32 bits com boa avalanche
    private static int mix(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }
}
