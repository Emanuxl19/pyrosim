package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.geo.CachedHttpTiles;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.TerrariumElevation;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import java.io.IOException;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

/**
 * O mapa em volta do quadro simulado, só para ver: 300 km de lado com células de 600 m, com relevo, cobertura do solo
 * e os focos VIIRS do mês, de onde vem a fumaça que chega a Manaus. Não há propagação nele. Tem o mesmo centro do
 * quadro de Manaus, então as coordenadas do mundo das duas malhas coincidem.
 */
final class RegionalMap {

    static final GeoGrid GRID = new GeoGrid(MapArea.MANAUS.grid.centerLatitude(),
            MapArea.MANAUS.grid.centerLongitude(), 500, 500, 600f);
    /** Um pixel a cada 20 do WorldCover (200 m): 3 × 3 amostras por célula, e uns 2 MB de leitura. */
    private static final int WORLD_COVER_STEP = 20;
    /** Zoom 9 do Terrarium: ~300 m por pixel no equador. */
    private static final int TERRARIUM_ZOOM = 9;
    /** A camada regional fica um pouco abaixo, para o quadro simulado ficar por cima onde os dois se sobrepõem. */
    private static final float BELOW_METERS = 4f;

    final GeoGrid grid;
    final Landscape landscape;
    final byte[] landCover;
    /** Focos VIIRS do mês no mapa regional, fora do quadro simulado (os de dentro já são do quadro). */
    final List<FireDetection> detections;

    private RegionalMap(GeoGrid grid, Landscape landscape, byte[] landCover, List<FireDetection> detections) {
        this.grid = grid;
        this.landscape = landscape;
        this.landCover = landCover;
        this.detections = detections;
    }

    /** Monta o mapa; {@code detail} é o quadro simulado, cujos focos ficam de fora. */
    static RegionalMap load(GeoGrid detail, YearMonth month) throws IOException {
        byte[] classes = RealLandscape.classes(GRID, WorldCover.forGrid(GRID, WORLD_COVER_STEP));
        Landscape landscape = RealLandscape.build(GRID, new TerrariumElevation(CachedHttpTiles.terrarium(),
                TERRARIUM_ZOOM), classes, FuelTable.worldCover());
        for (int y = 0; y < GRID.height(); y++) {
            for (int x = 0; x < GRID.width(); x++) {
                landscape.setElevation(x, y, landscape.elevation()[y * GRID.width() + x] - BELOW_METERS);
            }
        }
        List<FireDetection> detections = month == null ? List.of() : detectionsOutside(detail, month);
        return new RegionalMap(GRID, landscape, classes, detections);
    }

    /** O mesmo mapa com os focos de outro mês: o relevo e a cobertura não mudam. */
    RegionalMap withMonth(GeoGrid detail, YearMonth month) throws IOException {
        return new RegionalMap(grid, landscape, landCover, detectionsOutside(detail, month));
    }

    private static List<FireDetection> detectionsOutside(GeoGrid detail, YearMonth month) throws IOException {
        return InpeFocos.read(InpeFocos.monthlyBrazil(month), GRID, InpeFocos.viirs()
                        .and(f -> detail.cellOf(f.latitude(), f.longitude()).isEmpty())).stream()
                .sorted(Comparator.comparing(FireDetection::timeUtc))
                .toList();
    }

    /**
     * A malha regional sem os quadrados que ficam dentro do quadro simulado, deixando uma célula de sobreposição na
     * borda para não abrir fresta entre as duas malhas.
     */
    TerrainMesh mesh(GeoGrid detail, float exaggeration) {
        double halfCells = detail.width() * (double) detail.cellSizeMeters() / 2 / grid.cellSizeMeters();
        double center = (grid.width() - 1) / 2.0;
        double low = center - halfCells + 1;
        double high = center + halfCells - 1;
        return TerrainMesh.build(landscape, exaggeration, 1,
                (cx, cy) -> cx > low && cx < high && cy > low && cy < high);
    }
}
