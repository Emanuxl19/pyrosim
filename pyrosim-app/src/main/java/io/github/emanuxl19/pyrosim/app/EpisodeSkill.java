package io.github.emanuxl19.pyrosim.app;

import java.util.List;

/**
 * As medidas do PM2.5 diário nos dias de fumaça e a regra de escolha da fase 30, fixada antes de rodar: fica de fora a
 * linha com erro mais de 10% acima do da base ou correlação mais de 0,05 abaixo; entre as outras, ganha a de menor viés
 * em valor absoluto nos dias de fumaça (no empate a 0,1 µg/m³, a que vem antes na lista, a mais simples); se ela não
 * tiver viés menor que o da base, fica a base.
 */
final class EpisodeSkill {

    /** Quanto o erro pode subir sobre o da base. */
    static final double RMSE_TOLERANCE = 1.10;
    /** Quanto a correlação pode cair abaixo da da base. */
    static final double R_TOLERANCE = 0.05;
    /** Diferença de viés que conta como empate (µg/m³). */
    static final double TIE = 0.1;
    private static final double EPS = 1e-9;

    /**
     * Medidas nos dias com previsão e medição: erro, viés e correlação em todos; nos dias de fumaça (medido de
     * {@link SmokeSkill#SMOKY} ou mais), quantos, o viés e os acertos; e os alarmes falsos nos outros dias.
     */
    record Scores(int days, double rmse, double bias, double r, int smokyDays, double smokyBias, int hits,
                  int falseAlarms) {
    }

    private EpisodeSkill() {
    }

    static Scores score(double[] predicted, double[] measured) {
        int n = 0;
        double squares = 0;
        double bias = 0;
        int smoky = 0;
        double smokyBias = 0;
        int hits = 0;
        int falseAlarms = 0;
        for (int i = 0; i < predicted.length; i++) {
            if (Double.isNaN(predicted[i]) || Double.isNaN(measured[i])) {
                continue;
            }
            double e = predicted[i] - measured[i];
            n++;
            squares += e * e;
            bias += e;
            boolean smokyDay = measured[i] >= SmokeSkill.SMOKY;
            boolean alarm = predicted[i] >= SmokeSkill.SMOKY;
            if (smokyDay) {
                smoky++;
                smokyBias += e;
                hits += alarm ? 1 : 0;
            } else {
                falseAlarms += alarm ? 1 : 0;
            }
        }
        return new Scores(n, n == 0 ? Double.NaN : Math.sqrt(squares / n), n == 0 ? Double.NaN : bias / n,
                SmokeRun.pearson(predicted, measured), smoky, smoky == 0 ? Double.NaN : smokyBias / smoky, hits,
                falseAlarms);
    }

    /** A linha que a regra escolhe, com as medidas do teste na ordem da mais simples para a mais complexa. */
    static int choose(List<Scores> rows, int baseline) {
        Scores base = rows.get(baseline);
        boolean[] eligible = new boolean[rows.size()];
        double smallest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < rows.size(); i++) {
            Scores s = rows.get(i);
            eligible[i] = s.rmse() <= RMSE_TOLERANCE * base.rmse() + EPS && s.r() >= base.r() - R_TOLERANCE - EPS
                    && !Double.isNaN(s.smokyBias());
            if (eligible[i]) {
                smallest = Math.min(smallest, Math.abs(s.smokyBias()));
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            if (eligible[i] && Math.abs(rows.get(i).smokyBias()) <= smallest + TIE + EPS) {
                return Math.abs(rows.get(i).smokyBias()) < Math.abs(base.smokyBias()) ? i : baseline;
            }
        }
        return baseline;
    }
}
