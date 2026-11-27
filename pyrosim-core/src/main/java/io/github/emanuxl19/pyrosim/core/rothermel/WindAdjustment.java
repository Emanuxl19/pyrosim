package io.github.emanuxl19.pyrosim.core.rothermel;

/**
 * O vento a meia chama, como na behave ({@code windAdjustmentFactor.cpp}): o vento a 10 m passa para 20 pés
 * dividindo por 1,15, e o fator de vento (Albini e Baughman, 1979) reduz o de 20 pés para a altura da chama. Sem
 * copa (ou com copa rala), o fator depende só da profundidade do leito; sob a copa, da fração de copa e da altura dela.
 */
public final class WindAdjustment {

    private static final double FEET = 0.3048;

    private WindAdjustment() {
    }

    public static double tenMeterToTwentyFoot(double windTenMeters) {
        return windTenMeters / 1.15;
    }

    /**
     * O fator de vento a meia chama.
     *
     * @param canopyCover        cobertura da copa, em fração
     * @param canopyHeightMeters altura da copa
     * @param crownRatio         fração da altura da árvore ocupada pela copa
     * @param fuelDepthMeters    profundidade do leito de combustível
     */
    public static double factor(double canopyCover, double canopyHeightMeters, double crownRatio,
                                double fuelDepthMeters) {
        double crownFraction = crownRatio * canopyCover / 3.0;
        double height = canopyHeightMeters / FEET;
        if (canopyCover < 1.0e-07 || crownFraction < 0.05 || height < 6.0) {
            double depth = fuelDepthMeters / FEET;
            // leito sem profundidade: ln(20 / 0) = ∞, e o fator dá 0 sem precisar de caso à parte
            return 1.83 / Math.log((20.0 + 0.36 * depth) / (0.13 * depth));
        }
        return 0.555 / (Math.sqrt(crownFraction * height) * Math.log((20.0 + 0.36 * height) / (0.13 * height)));
    }
}
