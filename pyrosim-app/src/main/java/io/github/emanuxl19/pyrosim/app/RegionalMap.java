package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.geo.BinaryCache;
import io.github.emanuxl19.pyrosim.geo.CachedHttpTiles;
import io.github.emanuxl19.pyrosim.geo.DetectionColumns;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.LandCoverSource;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.TerrariumElevation;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Um anel do mapa em volta do quadro simulado, só para ver: relevo, cobertura do solo e os focos VIIRS do mês, de
 * onde vem a fumaça que chega a Manaus. Não há propagação nele. Os anéis têm o mesmo centro do quadro de Manaus, então
 * as coordenadas do mundo das malhas coincidem; cada malha tem um buraco onde fica a de dentro.
 */
final class RegionalMap {

    /** Os anéis, de dentro para fora. */
    enum Ring {
        /** 300 km de lado, células de 600 m (fase 18): um pixel a cada 20 do WorldCover, Terrarium no zoom 9. */
        NEAR("300 km", 600f, 20, -1, 9, 4f, null),
        /**
         * Até 1.000 km de Manaus (2.000 km de lado), células de 4 km (fase 22): o nível 6 do WorldCover (~600 m),
         * lido aos pedaços, e o Terrarium no zoom 6 (~2,4 km). Em novembro de 2026 (até o dia 25), só 9% dos focos
         * VIIRS do quadrado estavam a menos de 500 km de Manaus, e metade a mais de 754 km: 70% a leste, no Pará.
         */
        FAR("2.000 km", 4000f, 0, 6, 6, 20f, NEAR);

        final String label;
        final GeoGrid grid;
        private final int worldCoverStep;
        private final int worldCoverLevel;
        private final int terrariumZoom;
        /** O anel fica um pouco abaixo do de dentro, para o de dentro ficar por cima na faixa em que se sobrepõem. */
        private final float belowMeters;
        private final Ring inner;

        Ring(String label, float cellMeters, int worldCoverStep, int worldCoverLevel, int terrariumZoom,
             float belowMeters, Ring inner) {
            this.label = label;
            this.grid = new GeoGrid(MapArea.MANAUS.grid.centerLatitude(), MapArea.MANAUS.grid.centerLongitude(), 500,
                    500, cellMeters);
            this.worldCoverStep = worldCoverStep;
            this.worldCoverLevel = worldCoverLevel;
            this.terrariumZoom = terrariumZoom;
            this.belowMeters = belowMeters;
            this.inner = inner;
        }

        /** O anel de dentro, onde fica o buraco da malha; {@code null} no de perto (o buraco é o quadro simulado). */
        Ring inner() {
            return inner;
        }

        LandCoverSource landCover() throws IOException {
            return worldCoverLevel >= 0 ? WorldCover.overviewForGrid(grid, worldCoverLevel)
                    : WorldCover.forGrid(grid, worldCoverStep);
        }

        /** A fonte da cobertura, para a chave do cache binário (fase 33). */
        String landCoverKey() throws IOException {
            return worldCoverLevel >= 0 ? WorldCover.overviewSourceKey(grid, worldCoverLevel)
                    : WorldCover.sourceKey(grid, worldCoverStep);
        }
    }

    /** Os focos de fora do quadro simulado, cada um no anel mais de dentro que o contém. */
    record Split(List<FireDetection> near, List<FireDetection> far) {
    }

    final Ring ring;
    final GeoGrid grid;
    final Landscape landscape;
    final byte[] landCover;
    /** Focos VIIRS do mês neste anel, fora do anel de dentro e do quadro simulado. */
    final List<FireDetection> detections;

    private RegionalMap(Ring ring, Landscape landscape, byte[] landCover, List<FireDetection> detections) {
        this.ring = ring;
        this.grid = ring.grid;
        this.landscape = landscape;
        this.landCover = landCover;
        this.detections = detections;
    }

    /** Um anel com o relevo e a cobertura já prontos (nos testes, sem baixar nada). */
    static RegionalMap of(Ring ring, Landscape landscape, byte[] landCover, List<FireDetection> detections) {
        return new RegionalMap(ring, landscape, landCover, detections);
    }

    /** Monta o relevo e a cobertura do anel, com os focos dados. */
    static RegionalMap load(Ring ring, List<FireDetection> detections) throws IOException {
        GeoGrid grid = ring.grid;
        // as classes e o relevo prontos no cache binário (fase 33): sem os 4 blocos do WorldCover a 1/20 nem os PNGs
        java.nio.file.Path cache = BinaryCache.dir("camadas");
        String name = "anel-" + ring.name().toLowerCase(java.util.Locale.ROOT);
        byte[] classes = RealLandscape.classes(grid, name, ring.landCoverKey(), cache, ring::landCover);
        float[] elevations = RealLandscape.elevations(grid, name, "terrarium z" + ring.terrariumZoom, cache,
                () -> new TerrariumElevation(CachedHttpTiles.terrarium(), ring.terrariumZoom));
        Landscape landscape = RealLandscape.build(grid, elevations, classes, FuelTable.worldCover());
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                landscape.setElevation(x, y, landscape.elevation(y * grid.width() + x) - ring.belowMeters);
            }
        }
        return new RegionalMap(ring, landscape, classes, detections);
    }

    /** A elevação da célula ({@code y * largura + x}) em metros, sem o rebaixo da camada. */
    double elevationMeters(int index) {
        return landscape.elevation(index) + ring.belowMeters;
    }

    /** O mesmo anel com os focos de outro mês: o relevo e a cobertura não mudam. */
    RegionalMap withDetections(List<FireDetection> other) {
        return new RegionalMap(ring, landscape, landCover, other);
    }

    /** Separa os focos entre os anéis; os do quadro simulado e os de fora do anel de longe ficam de fora. */
    static Split split(List<FireDetection> all, GeoGrid detail) {
        // em colunas (fase 36): os 176 mil focos do anel de longe ocupavam uns 30 MB como objetos; pelos índices, sem
        // montar nenhum
        DetectionColumns columns = DetectionColumns.of(all);
        int[] near = new int[columns.size()];
        int[] far = new int[columns.size()];
        int nearCount = 0;
        int farCount = 0;
        for (int i = 0; i < columns.size(); i++) {
            double latitude = columns.latitude(i);
            double longitude = columns.longitude(i);
            if (detail.cellOf(latitude, longitude).isPresent()) {
                continue;
            }
            if (Ring.NEAR.grid.cellOf(latitude, longitude).isPresent()) {
                near[nearCount++] = i;
            } else if (Ring.FAR.grid.cellOf(latitude, longitude).isPresent()) {
                far[farCount++] = i;
            }
        }
        return new Split(columns.subset(java.util.Arrays.copyOf(near, nearCount)),
                columns.subset(java.util.Arrays.copyOf(far, farCount)));
    }

    /**
     * Os quadrados da malha de {@code outer} que ficam dentro de {@code inner} (o mesmo centro), menos um de cada lado:
     * a sobreposição de uma célula na borda não deixa abrir fresta entre as duas malhas.
     */
    static TerrainMesh.QuadFilter hole(GeoGrid outer, GeoGrid inner) {
        double halfCells = inner.width() * (double) inner.cellSizeMeters() / 2 / outer.cellSizeMeters();
        double center = (outer.width() - 1) / 2.0;
        double low = center - halfCells + 1;
        double high = center + halfCells - 1;
        return (cx, cy) -> cx > low && cx < high && cy > low && cy < high;
    }

    /** A malha do anel, com o buraco onde fica {@code inner} (o quadro simulado, no anel de perto). */
    TerrainMesh mesh(GeoGrid inner, float exaggeration) {
        return TerrainMesh.build(landscape, exaggeration, 1, hole(grid, inner));
    }
}
