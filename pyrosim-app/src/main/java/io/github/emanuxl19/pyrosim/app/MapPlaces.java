package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.util.ArrayList;
import java.util.List;

/**
 * Nomes do mapa em volta de Manaus. As coordenadas são aproximadas: cada cidade vai para a célula de área urbana do
 * WorldCover mais próxima, e cada rio para a de água, para o rótulo cair em cima do que ele nomeia.
 */
final class MapPlaces {

    /** Até onde procurar a célula de cidade ou de água. */
    private static final double SNAP_KM = 4;
    private static final int URBAN = 50;
    private static final int WATER = 80;

    enum Kind {
        /** Vai para a área urbana mais próxima. */
        CITY,
        /** Vai para a água mais próxima. */
        RIVER,
        /** Fica onde está. */
        LANDMARK
    }

    record Place(String name, double latitude, double longitude, Kind kind) {
    }

    /** Um lugar já posto numa célula da grade. */
    record Placed(Place place, int cellX, int cellY) {
    }

    static final Place MANAUS = new Place("Manaus", -3.119, -60.022, Kind.CITY);

    static final List<Place> ALL = List.of(
            MANAUS,
            new Place("Iranduba", -3.285, -60.186, Kind.CITY),
            new Place("Careiro da Várzea", -3.199, -59.826, Kind.CITY),
            new Place("Encontro das Águas", -3.137, -59.898, Kind.RIVER),
            new Place("Aeroporto Eduardo Gomes", -3.039, -60.050, Kind.LANDMARK),
            new Place("Rio Negro", -3.080, -60.150, Kind.RIVER),
            new Place("Rio Solimões", -3.220, -60.050, Kind.RIVER),
            new Place("Rio Amazonas", -3.130, -59.720, Kind.RIVER));

    private MapPlaces() {
    }

    /** Os lugares que caem na grade, cada um na célula certa. */
    static List<Placed> inside(GeoGrid grid, byte[] landCover) {
        List<Placed> placed = new ArrayList<>();
        for (Place p : ALL) {
            if (grid.cellOf(p.latitude(), p.longitude()).isPresent()) {
                placed.add(place(p, grid, landCover));
            }
        }
        return placed;
    }

    /** A célula do lugar: a de cidade ou de água mais próxima a até {@value #SNAP_KM} km, ou a do próprio ponto. */
    static Placed place(Place p, GeoGrid grid, byte[] landCover) {
        var cell = grid.cellOf(p.latitude(), p.longitude()).orElseThrow(
                () -> new IllegalArgumentException(p.name() + " fica fora da grade"));
        int wanted = switch (p.kind()) {
            case CITY -> URBAN;
            case RIVER -> WATER;
            case LANDMARK -> -1;
        };
        if (wanted < 0 || (landCover[cell.y() * grid.width() + cell.x()] & 0xFF) == wanted) {
            return new Placed(p, cell.x(), cell.y());
        }
        int radius = (int) Math.ceil(SNAP_KM * 1000 / grid.cellSizeMeters());
        int bestX = cell.x();
        int bestY = cell.y();
        long bestDistance = Long.MAX_VALUE;
        for (int dy = -radius; dy <= radius; dy++) {
            int y = cell.y() + dy;
            if (y < 0 || y >= grid.height()) {
                continue;
            }
            for (int dx = -radius; dx <= radius; dx++) {
                int x = cell.x() + dx;
                long distance = (long) dx * dx + (long) dy * dy;
                if (x >= 0 && x < grid.width() && distance < bestDistance && distance <= (long) radius * radius
                        && (landCover[y * grid.width() + x] & 0xFF) == wanted) {
                    bestDistance = distance;
                    bestX = x;
                    bestY = y;
                }
            }
        }
        return new Placed(p, bestX, bestY);
    }

    /** Distância entre dois pontos em km, com os metros por grau do WGS84 na latitude média (bom até ~100 km). */
    static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        GeoGrid here = new GeoGrid((lat1 + lat2) / 2, (lon1 + lon2) / 2, 1, 1, 1f);
        double dy = (lat2 - lat1) * here.metersPerDegreeLatitude();
        double dx = (lon2 - lon1) * here.metersPerDegreeLongitude();
        return Math.hypot(dx, dy) / 1000;
    }
}
