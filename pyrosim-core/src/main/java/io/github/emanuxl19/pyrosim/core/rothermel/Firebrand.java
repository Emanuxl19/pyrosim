package io.github.emanuxl19.pyrosim.core.rothermel;

/**
 * As brasas do fogo de superfície, como na biblioteca behave do Serviço Florestal dos Estados Unidos (domínio
 * público): a distância máxima em terreno plano (Albini, 1979; {@code spot.cpp}) e a probabilidade de uma brasa acender
 * o combustível onde cai (Schroeder, 1969; {@code ignite.cpp}). As contas são nas unidades da behave (pés, milhas por
 * hora, Btu/ft/s, °F); a entrada e a saída são em metros, m/s e °C.
 */
public final class Firebrand {

    private static final double FEET = 0.3048;
    private static final double MPH = 0.44704;
    private static final double MILE = 1609.344;

    private Firebrand() {
    }

    /**
     * A distância máxima (m) das brasas de um fogo de superfície em terreno plano.
     *
     * @param flameLengthMeters  comprimento de chama na cabeça
     * @param windTwentyFootMs   vento a 20 pés (6,1 m), sem o fator de meia chama
     * @param coverHeightMeters  altura da cobertura a favor do vento
     * @param openCover          cobertura aberta: conta metade da altura
     */
    public static double surfaceFireMaxDistance(double flameLengthMeters, double windTwentyFootMs,
                                                double coverHeightMeters, boolean openCover) {
        double flame = flameLengthMeters / FEET;
        double wind = windTwentyFootMs / MPH;
        if (wind <= 1e-7 || flame <= 1e-7) {
            return 0;
        }
        // f relaciona a energia térmica com o vento; a intensidade de Byram volta do comprimento de chama
        double f = 322. * Math.pow(0.474 * wind, -1.01);
        double byram = Math.pow(flame / 0.45, 1. / 0.46);
        double firebrandHeight = 1.055 * Math.sqrt(f * byram);
        double critical = 2.2 * Math.pow(firebrandHeight, 0.337) - 4.0;
        double cover = Math.max(coverHeightMeters / FEET * (openCover ? 0.5 : 1), critical);
        if (cover <= 1e-7) {
            return 0;
        }
        double drift = 0.000278 * wind * Math.pow(firebrandHeight, 0.643);
        double flat = 0.000718 * wind * Math.sqrt(cover)
                * (0.362 + Math.sqrt(firebrandHeight / cover) / 2.0 * Math.log(firebrandHeight / cover));
        return (flat + drift) * MILE;
    }

    /**
     * A probabilidade de uma brasa acender o combustível fino onde cai.
     *
     * @param airTemperatureCelsius temperatura do ar
     * @param sunShade              fração de sombra sobre o combustível (a temperatura dele fica 25 °F acima da do ar,
     *                              menos 20 °F × sombra)
     * @param oneHourMoisture       umidade do morto de 1 hora, em fração
     */
    public static double ignitionProbability(double airTemperatureCelsius, double sunShade, double oneHourMoisture) {
        double fuelFahrenheit = airTemperatureCelsius * 9 / 5 + 32 + 25.0 - 20.0 * sunShade;
        double t = (fuelFahrenheit - 32) * 5 / 9;
        double m = oneHourMoisture;
        double heatOfIgnition = Math.min(400.0, 144.51 - 0.26600 * t - 0.00058 * t * t - t * m
                + 18.5400 * (1.0 - Math.exp(-15.1 * m)) + 640.000 * m);
        double x = 0.1 * (400.0 - heatOfIgnition);
        return Math.min(1.0, 0.000048 * Math.pow(x, 4.3) / 50.0);
    }
}
