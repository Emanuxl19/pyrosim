package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import java.util.Arrays;
import java.util.Locale;

/**
 * A propagação calibrada: EMC de referência 12%, 6 passos por dia e atraso de secagem de 0,5 dia (fase 5), com o
 * fator de umidade de um dos três modos e o p0 escolhido em 2023 para ele (fase 11).
 */
enum SpreadMode {

    DAILY(0.6f, "tempo diario do ERA5 e p0 0,6 (fase 5)"),
    CONSTANT(0.7f, "umidade constante e p0 0,7 (fase 12)"),
    EFFECTIVE(0.6f, "tempo diario com chuva efetiva do FFMC (-0,5 mm) e p0 0,6 (fase 13)");

    static final double REFERENCE_EMC = 12;
    static final int STEPS_PER_DAY = 6;
    static final double LAG_DAYS = 0.5;
    /** Chuva que a copa intercepta no FFMC do sistema canadense (Van Wagner, 1987). */
    static final double FFMC_INTERCEPTION_MM = 0.5;
    static final FuelMoistureModel MOISTURE =
            new FuelMoistureModel(REFERENCE_EMC, CalibrationRun.RAIN_SCALE_MILLIMETERS, LAG_DAYS);

    final float p0;
    final String description;

    SpreadMode(float p0, String description) {
        this.p0 = p0;
        this.description = description;
    }

    SpreadParameters params() {
        return CalibrationRun.params(p0);
    }

    /** Fator de umidade de cada dia do mês neste modo. */
    float[] factors(MonthScenario s) {
        return switch (this) {
            case DAILY -> s.moistureFactors(MOISTURE);
            case EFFECTIVE -> s.effectiveRainFactors(MOISTURE, FFMC_INTERCEPTION_MM);
            case CONSTANT -> {
                float[] constant = new float[s.days()];
                Arrays.fill(constant, 1f);
                yield constant;
            }
        };
    }

    /** {@code daily}, {@code constant} ou {@code effective}. */
    static SpreadMode parse(String name) {
        return valueOf(name.toUpperCase(Locale.ROOT));
    }
}
