package io.github.emanuxl19.pyrosim.app;

import java.util.List;

/**
 * Como medir uma previsão do PM2.5 diário de Manaus contra os sensores: as previsões de cada dia montadas a partir dos
 * galhos ({@link SmokeForecast}), as bases ingênuas e as medidas. Tudo dentro de um mês: a previsão do dia i com k dias
 * de antecedência é a emitida no fim do dia i − k do mesmo mês.
 */
final class SmokeSkill {

    /** Dia de fumaça: a mediana dos sensores a partir daqui (µg/m³); o começo de "insalubre para grupos sensíveis" no
     * índice de qualidade do ar da EPA para 24 h. */
    static final double SMOKY = 35.5;

    /** As medidas nos dias com previsão e medição: erro (raiz do erro quadrático), viés (previsto − medido), correlação
     * e os dias de fumaça medidos, acertados e os alarmes falsos. */
    record Scores(int days, double rmse, double bias, double r, int smokyDays, int hits, int falseAlarms) {
    }

    private SmokeSkill() {
    }

    /** "Amanhã igual a hoje": a previsão do dia i é o medido no dia i − k. */
    static double[] persistence(double[] observed, int lead) {
        double[] f = new double[observed.length];
        for (int i = 0; i < f.length; i++) {
            f[i] = i >= lead ? observed[i - lead] : Double.NaN;
        }
        return f;
    }

    /** A fumaça prevista para o dia i: a do galho emitido no fim do dia i − k ({@code byIssue[D][k − 1]}). */
    static double[] fromIssue(double[][] byIssue, int lead) {
        double[] f = new double[byIssue.length];
        for (int i = 0; i < f.length; i++) {
            f[i] = i >= lead ? byIssue[i - lead][lead - 1] : Double.NaN;
        }
        return f;
    }

    /** O PM2.5 de cada fumaça do modelo, com o fundo e a escala da fase 23 ({@link SmokeVeil#pm25}). */
    static double[] pm25(double[] smoke) {
        double[] p = new double[smoke.length];
        for (int i = 0; i < p.length; i++) {
            p[i] = SmokeVeil.pm25(smoke[i]);
        }
        return p;
    }

    /**
     * A híbrida: o medido no dia da emissão mais a mudança que o modelo prevê, com a escala da fase 23:
     * medido(i − k) + escala × (previsto(i) − agora(i − k)).
     */
    static double[] hybrid(double[] observed, double[] nowcast, double[][] byIssue, int lead) {
        double[] f = new double[observed.length];
        for (int i = 0; i < f.length; i++) {
            f[i] = i >= lead ? hybridValue(observed[i - lead], byIssue[i - lead][lead - 1], nowcast[i - lead])
                    : Double.NaN;
        }
        return f;
    }

    /** A híbrida de um dia: o medido mais a escala × (a fumaça prevista − a do modelo no dia da medição). */
    static double hybridValue(double measured, double forecastSmoke, double nowcastSmoke) {
        return measured + SmokeVeil.SENSOR_SCALE * (forecastSmoke - nowcastSmoke);
    }

    /** As medidas nos dias em que previsão e medição existem. */
    static Scores score(double[] forecast, double[] observed) {
        int n = 0;
        double squares = 0;
        double bias = 0;
        int smoky = 0;
        int hits = 0;
        int falseAlarms = 0;
        for (int i = 0; i < forecast.length; i++) {
            if (Double.isNaN(forecast[i]) || Double.isNaN(observed[i])) {
                continue;
            }
            double e = forecast[i] - observed[i];
            n++;
            squares += e * e;
            bias += e;
            boolean measured = observed[i] >= SMOKY;
            boolean predicted = forecast[i] >= SMOKY;
            smoky += measured ? 1 : 0;
            hits += measured && predicted ? 1 : 0;
            falseAlarms += !measured && predicted ? 1 : 0;
        }
        return new Scores(n, n == 0 ? Double.NaN : Math.sqrt(squares / n), n == 0 ? Double.NaN : bias / n,
                SmokeRun.pearson(forecast, observed), smoky, hits, falseAlarms);
    }

    /** Os meses em sequência, num só vetor. */
    static double[] concat(List<double[]> months) {
        int total = months.stream().mapToInt(m -> m.length).sum();
        double[] all = new double[total];
        int offset = 0;
        for (double[] m : months) {
            System.arraycopy(m, 0, all, offset, m.length);
            offset += m.length;
        }
        return all;
    }
}
