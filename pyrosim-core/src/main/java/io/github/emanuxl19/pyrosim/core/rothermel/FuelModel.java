package io.github.emanuxl19.pyrosim.core.rothermel;

/**
 * Um modelo de combustível do Rothermel, nas unidades da biblioteca behave do Serviço Florestal dos Estados Unidos
 * (domínio público, {@code fuelModels.cpp}): cargas em lb/ft², superfície por volume em ft²/ft³, profundidade em pés,
 * calor em Btu/lb. Os de 10 e 100 horas têm superfície fixa (109 e 30 ft²/ft³).
 *
 * @param moistureOfExtinction umidade de extinção do morto, em fração
 * @param dynamic              se a cura transfere parte da carga herbácea viva para o morto (os modelos de Scott e
 *                             Burgan com capim); os de Anderson são estáticos
 */
public record FuelModel(int number, String code, double depthFeet, double moistureOfExtinction, double heatDead,
                        double heatLive, double load1h, double load10h, double load100h, double loadHerb,
                        double loadWoody, double sav1h, double savHerb, double savWoody, boolean dynamic) {

    /** Capim baixo (modelo 1 de Anderson, 1982). */
    public static final FuelModel ANDERSON_1 = new FuelModel(1, "FM1", 1.0, 0.12, 8000, 8000, 0.034, 0, 0, 0, 0,
            3500, 1500, 1500, false);
    /** Capim alto (3). */
    public static final FuelModel ANDERSON_3 = new FuelModel(3, "FM3", 2.5, 0.25, 8000, 8000, 0.138, 0, 0, 0, 0,
            1500, 1500, 1500, false);
    /** Chaparral (4): o do teste de referência da behave. */
    public static final FuelModel ANDERSON_4 = new FuelModel(4, "FM4", 6.0, 0.2, 8000, 8000, 0.230, 0.184, 0.092, 0,
            0.230, 2000, 1500, 1500, false);
    /** Arbusto seco e galhada (6). */
    public static final FuelModel ANDERSON_6 = new FuelModel(6, "FM6", 2.5, 0.25, 8000, 8000, 0.069, 0.115, 0.092, 0,
            0, 1750, 1500, 1500, false);
    /** Folhiço compacto de floresta fechada (8). */
    public static final FuelModel ANDERSON_8 = new FuelModel(8, "FM8", 0.2, 0.3, 8000, 8000, 0.069, 0.046, 0.115, 0,
            0, 2000, 1500, 1500, false);
    /** Folhiço de folhosas, mais solto (9). */
    public static final FuelModel ANDERSON_9 = new FuelModel(9, "FM9", 0.2, 0.25, 8000, 8000, 0.134, 0.019, 0.007, 0,
            0, 2500, 1500, 1500, false);
    /** Sem combustível: água, cidade, solo exposto e as vias de aceiro. */
    public static final FuelModel NONE = new FuelModel(91, "NB", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);

    /** Os modelos de Anderson usados aqui, pelo número. */
    public static FuelModel anderson(int number) {
        return switch (number) {
            case 1 -> ANDERSON_1;
            case 3 -> ANDERSON_3;
            case 4 -> ANDERSON_4;
            case 6 -> ANDERSON_6;
            case 8 -> ANDERSON_8;
            case 9 -> ANDERSON_9;
            default -> throw new IllegalArgumentException("modelo de Anderson não usado aqui: " + number);
        };
    }
}
