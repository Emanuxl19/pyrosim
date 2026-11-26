package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.util.function.IntPredicate;

/**
 * Os quadros do mapa, todos com células de 30 m. O tempo do ERA5 vem sempre do ponto de Careiro, onde a propagação
 * foi calibrada.
 */
enum MapArea {

    /** O quadro das fases 4 a 15: 512 × 512 células (15,4 km de lado), a uns 35 km a sudeste do centro de Manaus. */
    CAREIRO("Careiro (AM)", new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f)),
    /**
     * 2048 × 2048 células (61,4 km de lado): a cidade de Manaus, o Encontro das Águas, Iranduba a oeste e o quadro
     * de Careiro inteiro, com 2 km de folga ao sul.
     */
    MANAUS("Manaus e Careiro (AM)", new GeoGrid(-3.20, -59.94, 2048, 2048, 30f));

    final String label;
    final GeoGrid grid;

    MapArea(String label, GeoGrid grid) {
        this.label = label;
        this.grid = grid;
    }

    /** Células deste quadro ({@code y * largura + x}) com o centro dentro da caixa da outra grade. */
    IntPredicate cellsInside(GeoGrid other) {
        return cell -> {
            double latitude = grid.latitudeOf(cell / grid.width());
            double longitude = grid.longitudeOf(cell % grid.width());
            return latitude >= other.south() && latitude < other.north()
                    && longitude >= other.west() && longitude < other.east();
        };
    }
}
