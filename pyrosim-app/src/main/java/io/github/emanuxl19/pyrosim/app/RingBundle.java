package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import io.github.emanuxl19.pyrosim.geo.OsmXml;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
import java.io.IOException;
import java.time.YearMonth;
import java.util.List;

/**
 * Tudo o que os anéis de 300 e 2.000 km precisam antes de ir para a GPU: o relevo, a cobertura e os focos
 * ({@link Surroundings}), a superfície com as estradas, os lugares do OpenStreetMap e as malhas com o buraco. Na
 * fase 32, isso sai da abertura e é montado em segundo plano, com a janela já aberta no quadro simulado.
 *
 * @param farSurface {@code null} sem o anel de 2.000 km, como {@code farMesh}
 * @param nearPlaces lugares do OpenStreetMap no anel de 300 km; {@code null} sem as estradas
 */
record RingBundle(Surroundings rings, byte[] nearSurface, byte[] farSurface, List<OsmXml.Place> nearPlaces,
                  List<OsmXml.Place> farPlaces, TerrainMesh nearMesh, TerrainMesh farMesh) {

    /** As estradas e os lugares de uma grade (o Overpass, ou um de mentira nos testes). */
    @FunctionalInterface
    interface Roads {
        OsmMap.Regional regional(GeoGrid grid) throws IOException;
    }

    /** Lê os anéis do mês e monta o resto; {@code roads} nulo deixa os anéis sem estradas. */
    static RingBundle load(GeoGrid detail, YearMonth month, boolean withFar, Roads roads, float exaggeration)
            throws IOException {
        return of(Surroundings.load(detail, month, withFar), detail, roads, exaggeration);
    }

    /** A superfície, as estradas e as malhas dos anéis já lidos; uma estrada que falha só fica de fora. */
    static RingBundle of(Surroundings rings, GeoGrid detail, Roads roads, float exaggeration) {
        RegionalMap near = rings.near();
        Layer nearLayer = layer(near, roads, "sem as estradas do mapa regional: ");
        RegionalMap far = rings.far();
        Layer farLayer = far == null ? null : layer(far, roads, "sem as estradas do mapa de 2.000 km: ");
        return new RingBundle(rings, nearLayer.surface(), farLayer == null ? null : farLayer.surface(),
                nearLayer.places(), farLayer == null ? null : farLayer.places(), near.mesh(detail, exaggeration),
                far == null ? null : far.mesh(near.grid, exaggeration));
    }

    private record Layer(byte[] surface, List<OsmXml.Place> places) {
    }

    private static Layer layer(RegionalMap ring, Roads roads, String failure) {
        byte[] surface = TerrainSurface.encode(ring.landscape, ring.landCover, null);
        if (roads == null) {
            return new Layer(surface, null);
        }
        try {
            OsmMap.Regional regional = roads.regional(ring.grid);
            TerrainSurface.overlayOsm(surface, regional.roads());
            return new Layer(surface, regional.places());
        } catch (IOException e) {
            System.out.println(failure + e.getMessage());
            return new Layer(surface, null);
        }
    }
}
