package io.github.emanuxl19.pyrosim.core.smoke;

/**
 * Vento de uma grade regular de pontos, hora a hora (ou outro passo fixo): interpolação bilinear entre os quatro
 * pontos em volta e linear entre os dois instantes. Fora da grade ou antes do primeiro e depois do último instante,
 * vale a borda.
 */
public final class LatticeWind implements WindField {

    private final double south;
    private final double west;
    private final double step;
    private final int rows;
    private final int columns;
    private final double stepSeconds;
    private final float[][] east;
    private final float[][] north;

    /**
     * @param south       latitude da linha 0
     * @param west        longitude da coluna 0
     * @param stepDegrees distância entre pontos vizinhos, a mesma nas duas direções
     * @param stepSeconds intervalo entre instantes
     * @param east        componente para leste em m/s, {@code [instante][linha * colunas + coluna]}, com a linha 0 no sul
     * @param north       componente para norte, no mesmo formato
     */
    public LatticeWind(double south, double west, double stepDegrees, int rows, int columns, double stepSeconds,
                       float[][] east, float[][] north) {
        if (east.length == 0 || east.length != north.length) {
            throw new IllegalArgumentException("as duas componentes precisam do mesmo número de instantes: "
                    + east.length + " e " + north.length);
        }
        for (int t = 0; t < east.length; t++) {
            if (east[t].length != rows * columns || north[t].length != rows * columns) {
                throw new IllegalArgumentException("o instante " + t + " precisa de " + rows * columns + " pontos");
            }
        }
        this.south = south;
        this.west = west;
        this.step = stepDegrees;
        this.rows = rows;
        this.columns = columns;
        this.stepSeconds = stepSeconds;
        // cópia: um mês de 100 pontos tem uns 600 KB, e quem montou a grade não muda o vento depois
        this.east = copy(east);
        this.north = copy(north);
    }

    private static float[][] copy(float[][] values) {
        float[][] copy = new float[values.length][];
        for (int t = 0; t < values.length; t++) {
            copy[t] = values[t].clone();
        }
        return copy;
    }

    /** Quantos instantes a grade tem. */
    public int instants() {
        return east.length;
    }

    @Override
    public void at(double latitude, double longitude, double seconds, double[] eastNorth) {
        double fr = clamp((latitude - south) / step, rows - 1);
        double fc = clamp((longitude - west) / step, columns - 1);
        double ft = clamp(seconds / stepSeconds, east.length - 1);
        int r0 = Math.min((int) fr, Math.max(rows - 2, 0));
        int c0 = Math.min((int) fc, Math.max(columns - 2, 0));
        int t0 = Math.min((int) ft, Math.max(east.length - 2, 0));
        double wr = fr - r0;
        double wc = fc - c0;
        double wt = ft - t0;
        int r1 = Math.min(r0 + 1, rows - 1);
        int c1 = Math.min(c0 + 1, columns - 1);
        int t1 = Math.min(t0 + 1, east.length - 1);
        eastNorth[0] = (1 - wt) * bilinear(east[t0], r0, r1, c0, c1, wr, wc)
                + wt * bilinear(east[t1], r0, r1, c0, c1, wr, wc);
        eastNorth[1] = (1 - wt) * bilinear(north[t0], r0, r1, c0, c1, wr, wc)
                + wt * bilinear(north[t1], r0, r1, c0, c1, wr, wc);
    }

    private double bilinear(float[] v, int r0, int r1, int c0, int c1, double wr, double wc) {
        double bottom = v[r0 * columns + c0] * (1 - wc) + v[r0 * columns + c1] * wc;
        double top = v[r1 * columns + c0] * (1 - wc) + v[r1 * columns + c1] * wc;
        return bottom * (1 - wr) + top * wr;
    }

    private static double clamp(double value, int max) {
        return Math.max(0, Math.min(max, value));
    }
}
