package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;

/**
 * O véu de fumaça da janela: a concentração do modelo em µg/m³ e em opacidade, e onde cada célula de uma camada da
 * janela cai na grade da fumaça.
 * <p>
 * O modelo é o da fase 23 com a queima pelo ciclo do dia (fase 30, {@link SmokeSources#diurnal}); a escala e o fundo
 * são os dos mínimos quadrados contra os sensores PurpleAir de Manaus em 2023–2025 (relatório da rodada
 * {@code :pyrosim-app:episodes}). A escala é um fator efetivo, não horas de queima de verdade.
 */
final class SmokeVeil {

    /** Escala da fase 30 contra os sensores: µg/m³ de fumaça por µg/m³ do modelo (na fase 23, 15,04). */
    static final double SENSOR_SCALE = 0.699;
    /** Fundo da fase 30 contra os sensores, em µg/m³: o PM2.5 sem a fumaça dos focos (na fase 23, 15,6). */
    static final double SENSOR_BACKGROUND = 16.87;
    /** Abaixo disso, nada aparece. */
    static final double FAINT_MICROGRAMS = 1;
    /** Daí em diante, a opacidade para no máximo. */
    static final double THICK_MICROGRAMS = 300;
    /** O véu mais denso ainda deixa ver o terreno. */
    static final double MAX_OPACITY = 0.85;

    private SmokeVeil() {
    }

    /** µg/m³ de fumaça de uma concentração do modelo. */
    static double micrograms(double model) {
        return SENSOR_SCALE * model;
    }

    /** PM2.5 previsto, em µg/m³: o fundo mais a fumaça. */
    static double pm25(double model) {
        return SENSOR_BACKGROUND + micrograms(model);
    }

    /** A opacidade do véu, de 0 a 255: zero até 1 µg/m³, logarítmica até 300 µg/m³, e daí 0,85 × 255. */
    static int opacity(double smokeMicrograms) {
        if (!(smokeMicrograms > FAINT_MICROGRAMS)) {
            return 0;
        }
        double t = Math.min(1, Math.log(smokeMicrograms / FAINT_MICROGRAMS)
                / Math.log(THICK_MICROGRAMS / FAINT_MICROGRAMS));
        return (int) Math.round(255 * MAX_OPACITY * t);
    }

    /** A opacidade de cada célula de um campo do modelo, um byte por célula, na mesma ordem. */
    static byte[] encode(float[] field) {
        byte[] veil = new byte[field.length];
        for (int i = 0; i < field.length; i++) {
            veil[i] = (byte) opacity(micrograms(field[i]));
        }
        return veil;
    }

    /**
     * Onde as células de {@code layer} caem na grade {@code smoke}: {ax, bx, ay, by}, com x da fumaça = ax · x + bx e
     * y da fumaça = ay · y + by. As grades são lineares em latitude e longitude, então a conta é exata.
     */
    static float[] transform(GeoGrid layer, GeoGrid smoke) {
        double x0 = smokeX(smoke, layer.longitudeOf(0));
        double x1 = smokeX(smoke, layer.longitudeOf(1));
        double y0 = smokeY(smoke, layer.latitudeOf(0));
        double y1 = smokeY(smoke, layer.latitudeOf(1));
        return new float[] {(float) (x1 - x0), (float) x0, (float) (y1 - y0), (float) y0};
    }

    private static double smokeX(GeoGrid smoke, double longitude) {
        return (longitude - smoke.longitudeOf(0)) / (smoke.longitudeOf(1) - smoke.longitudeOf(0));
    }

    private static double smokeY(GeoGrid smoke, double latitude) {
        return (latitude - smoke.latitudeOf(0)) / (smoke.latitudeOf(1) - smoke.latitudeOf(0));
    }
}
