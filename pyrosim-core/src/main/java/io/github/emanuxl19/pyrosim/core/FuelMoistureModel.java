package io.github.emanuxl19.pyrosim.core;

/**
 * Fator de umidade do combustível dia a dia, a partir do tempo, para o {@link Weather#moistureFactor()}.
 * <p>
 * A base é a umidade de equilíbrio (EMC) de Simard (1968), usada no sistema americano de perigo de incêndio
 * (NFDRS): a umidade para a qual um combustível morto tende, dadas a temperatura e a umidade do ar. O fator do dia é
 * a EMC da tarde (temperatura máxima, umidade mínima) dividida por uma EMC de referência. Duas correções:
 * <ul>
 *   <li>a chuva molha na hora: o fator do dia é pelo menos {@code 1 + chuva / escala};</li>
 *   <li>secar leva tempo: quando o alvo é mais seco que ontem, o fator se aproxima dele com atraso de
 *   {@code lagDays} dias ({@code f = alvo + (ontem − alvo)·e^(−1/lag)}).</li>
 * </ul>
 */
public final class FuelMoistureModel {

    private final double referenceEmcPercent;
    private final double rainScaleMillimeters;
    private final double lagDays;
    private final double droughtScaleMillimeters;

    /**
     * @param referenceEmcPercent  EMC do dia "neutro", que dá fator 1
     * @param rainScaleMillimeters chuva que soma 1 ao fator no mesmo dia
     * @param lagDays              tempo característico para o combustível secar depois de molhado
     */
    public FuelMoistureModel(double referenceEmcPercent, double rainScaleMillimeters, double lagDays) {
        this(referenceEmcPercent, rainScaleMillimeters, lagDays, Double.POSITIVE_INFINITY);
    }

    /**
     * @param droughtScaleMillimeters déficit hídrico ({@link WaterDeficit}) que divide o fator por e; infinito desliga
     *                                a seca acumulada
     */
    public FuelMoistureModel(double referenceEmcPercent, double rainScaleMillimeters, double lagDays,
                             double droughtScaleMillimeters) {
        if (!(referenceEmcPercent > 0 && rainScaleMillimeters > 0 && lagDays > 0 && droughtScaleMillimeters > 0)) {
            throw new IllegalArgumentException("parâmetros devem ser positivos: " + referenceEmcPercent + ", "
                    + rainScaleMillimeters + ", " + lagDays + ", " + droughtScaleMillimeters);
        }
        this.referenceEmcPercent = referenceEmcPercent;
        this.rainScaleMillimeters = rainScaleMillimeters;
        this.lagDays = lagDays;
        this.droughtScaleMillimeters = droughtScaleMillimeters;
    }

    /** EMC de Simard em %, com a temperatura em °C (as fórmulas originais usam °F) e a umidade relativa em %. */
    public static double equilibriumMoisturePercent(double temperatureCelsius, double relativeHumidity) {
        double t = temperatureCelsius * 9 / 5 + 32;
        double h = relativeHumidity;
        if (h < 10) {
            return 0.03229 + 0.281073 * h - 0.000578 * h * t;
        }
        if (h < 50) {
            return 2.22749 + 0.160107 * h - 0.01478 * t;
        }
        return 21.0606 + 0.005565 * h * h - 0.00035 * h * t - 0.483199 * h;
    }

    /**
     * Chuva efetiva: a de cada dia menos o que a copa intercepta, sem ficar negativa. No FFMC do sistema canadense
     * (Van Wagner, 1987), a interceptação é de 0,5 mm. A fase 11 mostrou por que isso importa: o ERA5 espalha chuva
     * fraca por muitos dias, e sem o desconto ela molha o combustível em quase todo dia.
     */
    public static double[] effectiveRain(double[] rainMillimeters, double interceptionMillimeters) {
        double[] effective = new double[rainMillimeters.length];
        for (int d = 0; d < effective.length; d++) {
            effective[d] = Math.max(0, rainMillimeters[d] - interceptionMillimeters);
        }
        return effective;
    }

    /** Um fator por dia, na ordem dos dias, sem seca acumulada; os três vetores têm o mesmo tamanho. */
    public float[] dailyFactors(double[] maxTemperature, double[] minHumidity, double[] rainMillimeters) {
        return dailyFactors(maxTemperature, minHumidity, rainMillimeters, new double[maxTemperature.length]);
    }

    /**
     * Fator de uma área: o fator de cada ponto ({@code [ponto][dia]}), com a chuva e o atraso dele, e a média dos
     * pontos em cada dia. Uma chuva convectiva que cai num ponto só molha a área pela fração dela.
     */
    public float[] meanDailyFactors(double[][] maxTemperature, double[][] minHumidity, double[][] rainMillimeters) {
        int points = maxTemperature.length;
        float[] mean = new float[maxTemperature[0].length];
        for (int p = 0; p < points; p++) {
            float[] factors = dailyFactors(maxTemperature[p], minHumidity[p], rainMillimeters[p]);
            for (int d = 0; d < mean.length; d++) {
                mean[d] += factors[d] / points;
            }
        }
        return mean;
    }

    /**
     * Um fator por dia vezes {@code exp(-déficit / escala)}: com o solo seco há semanas, o combustível morto também
     * está mais seco do que a umidade do ar do dia indica.
     */
    public float[] dailyFactors(double[] maxTemperature, double[] minHumidity, double[] rainMillimeters,
                                double[] waterDeficit) {
        int days = maxTemperature.length;
        if (minHumidity.length != days || rainMillimeters.length != days || waterDeficit.length != days) {
            throw new IllegalArgumentException("os vetores de tempo têm tamanhos diferentes");
        }
        float[] factors = new float[days];
        double decay = Math.exp(-1 / lagDays);
        double previous = Double.NaN;
        for (int d = 0; d < days; d++) {
            double air = equilibriumMoisturePercent(maxTemperature[d], minHumidity[d]) / referenceEmcPercent;
            double target = rainMillimeters[d] > 0 ? Math.max(air, 1 + rainMillimeters[d] / rainScaleMillimeters) : air;
            double factor = Double.isNaN(previous) || target >= previous
                    ? target
                    : target + (previous - target) * decay;
            factors[d] = (float) (Math.max(0, factor) * Math.exp(-waterDeficit[d] / droughtScaleMillimeters));
            previous = factor;
        }
        return factors;
    }
}
