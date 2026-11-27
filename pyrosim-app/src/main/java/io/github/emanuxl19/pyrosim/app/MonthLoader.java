package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
import java.io.IOException;
import java.time.YearMonth;
import java.util.function.IntPredicate;

/**
 * Carrega outro mês no mesmo quadro, para a janela trocar de mês sem fechar: o relevo, a cobertura e as ruas do
 * OpenStreetMap ficam, e o aceiro também; os focos, o tempo, o AQ1km e os focos do mapa regional mudam. Só lê os objetos que recebe,
 * então pode rodar fora da linha de desenho.
 */
final class MonthLoader {

    /** Tudo o que o mês novo troca na janela. */
    record Loaded(MonthScenario scenario, float[] factors, byte[] surface, RegionalMap regional) {
    }

    private final MapArea area;
    private final Landscape landscape;
    private final byte[] landCover;
    private final byte[] osm;
    private final Firebreaks firebreaks;
    private final RegionalMap regional;
    private final SpreadMode mode;

    /**
     * @param landscape  o terreno do motor da janela (com o aceiro, se houver)
     * @param osm        ruas e zonas do OpenStreetMap na grade ({@code OsmMap.city}); {@code null} sem elas
     * @param firebreaks as vias que viraram aceiro em {@code landscape}; {@code null} sem aceiro
     * @param regional   mapa regional (o relevo e a cobertura dele ficam); {@code null} sem ele
     */
    MonthLoader(MapArea area, Landscape landscape, byte[] landCover, byte[] osm, Firebreaks firebreaks,
                RegionalMap regional, SpreadMode mode) {
        this.area = area;
        this.landscape = landscape;
        this.landCover = landCover;
        this.osm = osm;
        this.firebreaks = firebreaks;
        this.regional = regional;
        this.mode = mode;
    }

    Loaded load(YearMonth month) throws IOException {
        MonthScenario s = MonthScenario.load(area, month, landscape, landCover);
        if (firebreaks != null) {
            s = s.withFirebreaks(firebreaks);
        }
        return new Loaded(s, mode.factors(s), surface(s), regional == null ? null : regional.withMonth(s.grid, month));
    }

    /** A superfície do mês: cobertura, queimado observado (se o AQ1km já saiu) e as ruas por cima. */
    byte[] surface(MonthScenario s) {
        byte[] surface = TerrainSurface.encodeWithObserved(landscape, landCover,
                s.burned == null ? null : observedBurned(s));
        if (osm != null) {
            TerrainSurface.overlayOsm(surface, osm);
        }
        return surface;
    }

    /** Se a célula ({@code y * largura + x}) cai num pixel do AQ1km marcado como queimado no mês. */
    static IntPredicate observedBurned(MonthScenario s) {
        int width = s.grid.width();
        return i -> s.burned.classAt(s.grid.latitudeOf(i / width), s.grid.longitudeOf(i % width)) == 1;
    }
}
