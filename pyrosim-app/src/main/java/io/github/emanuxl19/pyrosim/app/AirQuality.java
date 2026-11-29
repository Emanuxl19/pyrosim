package io.github.emanuxl19.pyrosim.app;

/**
 * As faixas de qualidade do ar do PM2.5 em 24 h, as do índice da EPA revisto em 2024 (até 9,0 µg/m³ boa, até 35,4
 * moderada, até 55,4 ruim para grupos sensíveis), e a marca do padrão brasileiro de 24 h em vigor desde 2025 (PI-2 da
 * Resolução CONAMA 506/2024, 50 µg/m³). As faixas acima de 55,5 µg/m³ ficam juntas: não foram conferidas na fonte.
 */
enum AirQuality {
    GOOD("Boa", "#0ca30c", 0),
    MODERATE("Moderada", "#fab219", 9.1),
    SENSITIVE("Ruim para grupos sensíveis", "#ec835a", 35.5),
    UNHEALTHY("Insalubre ou pior", "#d03b3b", 55.5),
    NO_DATA("Sem dado", "#898781", Double.NaN);

    /** O padrão brasileiro de 24 h para o MP2,5 em vigor desde 2025 (µg/m³). */
    static final double BRAZIL_STANDARD = 50;

    final String label;
    final String color;
    /** Daqui em diante, a faixa. */
    private final double from;

    AirQuality(String label, String color, double from) {
        this.label = label;
        this.color = color;
        this.from = from;
    }

    /**
     * A faixa de um PM2.5 diário em µg/m³; {@link #NO_DATA} sem valor. Os limites têm uma casa decimal, então truncar o
     * valor nela, como no índice da EPA, não muda a faixa (9,06 fica abaixo de 9,1 dos dois jeitos).
     */
    static AirQuality of(double pm25) {
        if (Double.isNaN(pm25)) {
            return NO_DATA;
        }
        AirQuality band = GOOD;
        for (AirQuality q : values()) {
            if (q != NO_DATA && pm25 >= q.from) {
                band = q;
            }
        }
        return band;
    }

    /** Se o PM2.5 diário passa do padrão brasileiro de 24 h. */
    static boolean aboveBrazilStandard(double pm25) {
        return pm25 > BRAZIL_STANDARD;
    }
}
