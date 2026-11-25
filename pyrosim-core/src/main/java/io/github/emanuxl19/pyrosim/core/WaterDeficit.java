package io.github.emanuxl19.pyrosim.core;

/**
 * Déficit hídrico acumulado, em mm: quanto a evapotranspiração passou da chuva desde a última vez que o solo estava
 * cheio. É a versão diária do MCWD de Aragão et al. (2007), usado para medir seca na Amazônia, com evapotranspiração
 * fixa de 100 mm por mês, o valor típico da floresta.
 * <p>
 * Ao contrário da umidade do ar, o déficit tem memória: semanas sem chuva o fazem crescer dia a dia, e só uma chuva
 * maior que ele o zera. Na estação chuvosa ele fica em zero.
 */
public final class WaterDeficit {

    /** 100 mm por mês: 1.200 mm por ano. */
    public static final double EVAPOTRANSPIRATION_MM_PER_DAY = 1200 / 365.25;

    private WaterDeficit() {
    }

    /** {@code D[d] = max(0, D[d - 1] + E - chuva[d])}, a partir de {@code initial}. */
    public static double[] daily(double[] rainMillimeters, double initial) {
        double[] deficit = new double[rainMillimeters.length];
        double previous = initial;
        for (int d = 0; d < deficit.length; d++) {
            previous = Math.max(0, previous + EVAPOTRANSPIRATION_MM_PER_DAY - rainMillimeters[d]);
            deficit[d] = previous;
        }
        return deficit;
    }
}
