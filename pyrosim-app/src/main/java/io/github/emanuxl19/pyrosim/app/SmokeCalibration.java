package io.github.emanuxl19.pyrosim.app;

/**
 * Como a fumaça do modelo vira PM2.5: o fundo mais a escala vezes a fumaça, com dois ajustes (fase 30). Os mínimos
 * quadrados (os da fase 23) puxam os dias extremos para a média quando a correlação é baixa; o eixo maior reduzido não
 * encolhe: a escala é a razão dos desvios-padrão, com o sinal da correlação, e o fundo põe as médias iguais.
 */
final class SmokeCalibration {

    /** PM2.5 = fundo + escala × fumaça do modelo. */
    record Fit(double background, double scale) {

        double[] apply(double[] model) {
            double[] p = new double[model.length];
            for (int i = 0; i < p.length; i++) {
                p[i] = background + scale * model[i];
            }
            return p;
        }
    }

    private SmokeCalibration() {
    }

    /** Mínimos quadrados nos pares com valor ({@link SmokeRun#fit}). */
    static Fit leastSquares(double[] model, double[] measured) {
        double[] f = SmokeRun.fit(model, measured);
        return new Fit(f[0], f[1]);
    }

    /** Eixo maior reduzido nos pares com valor. */
    static Fit reducedMajorAxis(double[] model, double[] measured) {
        double sx = 0;
        double sy = 0;
        int n = 0;
        for (int i = 0; i < model.length; i++) {
            if (!Double.isNaN(model[i]) && !Double.isNaN(measured[i])) {
                sx += model[i];
                sy += measured[i];
                n++;
            }
        }
        double mx = sx / n;
        double my = sy / n;
        double vx = 0;
        double vy = 0;
        for (int i = 0; i < model.length; i++) {
            if (!Double.isNaN(model[i]) && !Double.isNaN(measured[i])) {
                vx += (model[i] - mx) * (model[i] - mx);
                vy += (measured[i] - my) * (measured[i] - my);
            }
        }
        double scale = Math.signum(SmokeRun.pearson(model, measured)) * Math.sqrt(vy / vx);
        return new Fit(my - scale * mx, scale);
    }
}
