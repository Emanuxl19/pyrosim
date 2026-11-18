package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.Landscape;

/** Monta o terreno da simulação a partir de relevo e cobertura do solo reais. */
public final class RealLandscape {

    private RealLandscape() {
    }

    /**
     * Para cada célula: elevação no centro e a classe de cobertura predominante na área da célula, traduzida pela
     * tabela em combustível, umidade e barreira.
     */
    public static Landscape build(GeoGrid grid, ElevationSource elevation, LandCoverSource landCover, FuelTable fuels) {
        return build(grid, elevation, classes(grid, landCover), fuels);
    }

    /** Mesmo terreno, a partir das classes já calculadas (uma por célula, indexadas por {@code y * width + x}). */
    public static Landscape build(GeoGrid grid, ElevationSource elevation, byte[] classes, FuelTable fuels) {
        Landscape landscape = Landscape.flat(grid.width(), grid.height(), grid.cellSizeMeters(), 0f, 0f);
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                landscape.setElevation(x, y, (float) elevation.elevationAt(latitude, grid.longitudeOf(x)));
                FuelTable.Fuel fuel = fuels.of(classes[y * grid.width() + x]);
                landscape.setFuel(x, y, fuel.fuel());
                landscape.setMoisture(x, y, fuel.moisture());
                if (fuel.barrier()) {
                    landscape.setBarrier(x, y);
                }
            }
        }
        return landscape;
    }

    /** Classe de cobertura predominante na área de cada célula. */
    public static byte[] classes(GeoGrid grid, LandCoverSource landCover) {
        byte[] classes = new byte[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            double south = grid.latitudeOf(y - 0.5);
            double north = grid.latitudeOf(y + 0.5);
            for (int x = 0; x < grid.width(); x++) {
                classes[y * grid.width() + x] = (byte) landCover.dominantClass(south, north,
                        grid.longitudeOf(x - 0.5), grid.longitudeOf(x + 0.5));
            }
        }
        return classes;
    }
}
