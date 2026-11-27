package io.github.emanuxl19.pyrosim.core.rothermel;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;

/**
 * Umidade do combustível morto do dia, em fração: o de 1 hora segue a umidade de equilíbrio de Simard (1968) da tarde
 * (temperatura máxima e umidade mínima), e os de 10 e 100 horas, mais lentos, ficam 1 e 2 pontos acima (a regra rápida
 * do Rothermel, 1983). Num dia de chuva forte, o morto fica encharcado e nada propaga.
 *
 * @param oneHour     fração de água do combustível de 1 hora (0,07 = 7%)
 * @param tenHour     fração do de 10 horas
 * @param hundredHour fração do de 100 horas
 */
public record DeadMoisture(double oneHour, double tenHour, double hundredHour) {

    /** A partir desta chuva no dia, o morto fica encharcado. */
    public static final double SOAKING_RAIN_MM = 5;
    /** O morto encharcado: acima da umidade de extinção dos modelos usados (o maior é 30%, do modelo 8). */
    public static final double SOAKED = 0.35;

    /** A umidade do dia pela tarde (°C, %) e pela chuva do dia (mm). */
    public static DeadMoisture afternoon(double maxTemperatureCelsius, double minHumidityPercent, double rainMillimeters) {
        if (rainMillimeters >= SOAKING_RAIN_MM) {
            return new DeadMoisture(SOAKED, SOAKED, SOAKED);
        }
        double emc = FuelMoistureModel.equilibriumMoisturePercent(maxTemperatureCelsius, minHumidityPercent);
        return new DeadMoisture(emc / 100, (emc + 1) / 100, (emc + 2) / 100);
    }
}
