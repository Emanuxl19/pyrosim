package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.CellState;
import java.util.HashMap;
import java.util.Map;

/**
 * Compara a área queimada simulada (células de 30 m) com a observada num raster mais grosso (o AQ1km, ~1,1 km).
 * <p>
 * A comparação espacial é por pixel observado: na simulação, o pixel conta como queimado se pelo menos uma fração
 * das suas células queimou. As áreas, em hectares, usam as células: a simulada conta as células queimadas, e a
 * observada conta as células dentro dos pixels marcados como queimados.
 */
public record BurnedAreaComparison(int simulatedPixels, int observedPixels, int bothPixels,
                                   double simulatedHectares, double observedHectares) {

    /**
     * @param state          estado final da simulação; conta como queimada a célula BURNED ou BURNING
     * @param observed       raster com 1 onde queimou
     * @param pixelThreshold fração mínima de células queimadas para o pixel contar como queimado na simulação
     */
    public static BurnedAreaComparison compare(GeoGrid grid, byte[] state, LandCoverRaster observed,
                                               double pixelThreshold) {
        Map<Integer, int[]> pixels = new HashMap<>(); // pixel → {células, queimadas na simulação, observado}
        double cellHectares = grid.cellSizeMeters() * (double) grid.cellSizeMeters() / 10_000;
        int simulatedCells = 0;
        int observedCells = 0;
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                double longitude = grid.longitudeOf(x);
                byte s = state[y * grid.width() + x];
                boolean burned = s == CellState.BURNED || s == CellState.BURNING;
                boolean seen = observed.classAt(latitude, longitude) == 1;
                simulatedCells += burned ? 1 : 0;
                observedCells += seen ? 1 : 0;
                int pixel = observed.pixelAt(latitude, longitude);
                if (pixel >= 0) {
                    int[] p = pixels.computeIfAbsent(pixel, k -> new int[3]);
                    p[0]++;
                    p[1] += burned ? 1 : 0;
                    p[2] = seen ? 1 : 0;
                }
            }
        }
        int simulated = 0;
        int observedCount = 0;
        int both = 0;
        for (int[] p : pixels.values()) {
            boolean sim = p[1] >= pixelThreshold * p[0];
            boolean obs = p[2] == 1;
            simulated += sim ? 1 : 0;
            observedCount += obs ? 1 : 0;
            both += sim && obs ? 1 : 0;
        }
        return new BurnedAreaComparison(simulated, observedCount, both,
                simulatedCells * cellHectares, observedCells * cellHectares);
    }

    /** Interseção sobre união dos pixels queimados: 1 é coincidência perfeita. */
    public double iou() {
        int union = simulatedPixels + observedPixels - bothPixels;
        return union == 0 ? 1 : (double) bothPixels / union;
    }

    /** Dos pixels que a simulação queimou, a fração que queimou de verdade. */
    public double precision() {
        return simulatedPixels == 0 ? 0 : (double) bothPixels / simulatedPixels;
    }

    /** Dos pixels que queimaram de verdade, a fração que a simulação queimou. */
    public double recall() {
        return observedPixels == 0 ? 0 : (double) bothPixels / observedPixels;
    }

    public double areaRatio() {
        return observedHectares == 0 ? 0 : simulatedHectares / observedHectares;
    }
}
