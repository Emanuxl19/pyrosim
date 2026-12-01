package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.CellState;
import java.util.function.IntPredicate;

/**
 * Compara a área queimada simulada (células de 30 m) com a observada num raster mais grosso (o AQ1km, ~1,1 km).
 * <p>
 * A comparação espacial é por pixel observado: na simulação, o pixel conta como queimado se pelo menos uma fração
 * das suas células queimou. As áreas, em hectares, usam as células: a simulada conta as células queimadas, e a
 * observada conta as células dentro dos pixels marcados como queimados.
 */
public record BurnedAreaComparison(int simulatedPixels, int observedPixels, int bothPixels,
                                   double simulatedHectares, double observedHectares) {

    /** Os pixels do raster que a grade toca, em ordem crescente de índice: se a simulação e o observado queimaram. */
    public record Pixels(int[] ids, boolean[] simulated, boolean[] observed) {
    }

    /**
     * @param state          estado final da simulação; conta como queimada a célula BURNED ou BURNING
     * @param observed       raster com 1 onde queimou
     * @param pixelThreshold fração mínima de células queimadas para o pixel contar como queimado na simulação
     */
    public static BurnedAreaComparison compare(GeoGrid grid, byte[] state, LandCoverRaster observed,
                                               double pixelThreshold) {
        return compare(grid, state, observed, pixelThreshold, cell -> true);
    }

    /**
     * A mesma comparação só nas células que passam no filtro (índice {@code y * width + x}): um pixel que o filtro
     * corta conta só com as células de dentro.
     */
    public static BurnedAreaComparison compare(GeoGrid grid, byte[] state, LandCoverRaster observed,
                                               double pixelThreshold, IntPredicate cells) {
        requireObserved(observed);
        double cellHectares = grid.cellSizeMeters() * (double) grid.cellSizeMeters() / 10_000;
        int simulatedCells = 0;
        int observedCells = 0;
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                if (!cells.test(y * grid.width() + x)) {
                    continue;
                }
                simulatedCells += burned(state[y * grid.width() + x]) ? 1 : 0;
                observedCells += observed.classAt(latitude, grid.longitudeOf(x)) == 1 ? 1 : 0;
            }
        }
        Pixels p = pixels(grid, state, observed, pixelThreshold, cells);
        int simulated = 0;
        int observedCount = 0;
        int both = 0;
        for (int i = 0; i < p.ids().length; i++) {
            simulated += p.simulated()[i] ? 1 : 0;
            observedCount += p.observed()[i] ? 1 : 0;
            both += p.simulated()[i] && p.observed()[i] ? 1 : 0;
        }
        return new BurnedAreaComparison(simulated, observedCount, both,
                simulatedCells * cellHectares, observedCells * cellHectares);
    }

    /** Sem o AQ1km (nulo desde a fase 35, quando ainda não saiu), a comparação para com uma mensagem, não um NPE. */
    private static void requireObserved(LandCoverRaster observed) {
        if (observed == null) {
            throw new IllegalStateException("sem o AQ1km do mês: ele ainda não saiu (o INPE publica semanas depois do "
                    + "mês), e a comparação com o observado precisa dele");
        }
    }

    /** A comparação pixel a pixel, com o mesmo limiar de {@link #compare}. */
    public static Pixels pixels(GeoGrid grid, byte[] state, LandCoverRaster observed, double pixelThreshold) {
        return pixels(grid, state, observed, pixelThreshold, cell -> true);
    }

    /** A comparação pixel a pixel só com as células que passam no filtro. */
    public static Pixels pixels(GeoGrid grid, byte[] state, LandCoverRaster observed, double pixelThreshold,
                                IntPredicate cells) {
        requireObserved(observed);
        // por pixel do raster: células, queimadas na simulação e se o observado queimou (arrays, sem um Integer por
        // célula: no quadro de 2048², eram 4 milhões de objetos por comparação)
        int[] cellsPerPixel = new int[observed.pixelCount()];
        int[] burnedPerPixel = new int[cellsPerPixel.length];
        boolean[] observedPixel = new boolean[cellsPerPixel.length];
        int used = 0;
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                double longitude = grid.longitudeOf(x);
                int pixel = observed.pixelAt(latitude, longitude);
                if (pixel >= 0 && cells.test(y * grid.width() + x)) {
                    if (cellsPerPixel[pixel]++ == 0) {
                        used++;
                    }
                    burnedPerPixel[pixel] += burned(state[y * grid.width() + x]) ? 1 : 0;
                    observedPixel[pixel] = observed.classAt(latitude, longitude) == 1;
                }
            }
        }
        int[] ids = new int[used];
        boolean[] simulated = new boolean[used];
        boolean[] seen = new boolean[used];
        int i = 0;
        for (int pixel = 0; pixel < cellsPerPixel.length; pixel++) {
            if (cellsPerPixel[pixel] > 0) {
                ids[i] = pixel;
                simulated[i] = burnedPerPixel[pixel] >= pixelThreshold * cellsPerPixel[pixel];
                seen[i] = observedPixel[pixel];
                i++;
            }
        }
        return new Pixels(ids, simulated, seen);
    }

    private static boolean burned(byte state) {
        return state == CellState.BURNED || state == CellState.BURNING;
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
