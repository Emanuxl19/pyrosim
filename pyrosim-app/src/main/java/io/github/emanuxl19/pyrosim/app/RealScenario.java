package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.geo.CachedHttpTiles;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoWind;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.TerrariumElevation;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

/**
 * Cenário real: terreno, cobertura do solo, focos de calor e vento de um lugar e um mês.
 * <p>
 * Careiro (AM), outubro de 2023: a maior concentração de focos VIIRS a até 150 km de Manaus no mês da crise de
 * fumaça. Grade de 512 × 512 células de 30 m (15,4 km de lado).
 */
final class RealScenario {

    static final float CAREIRO_LATITUDE = -3.387f;
    static final float CAREIRO_LONGITUDE = -59.848f;
    /** Seca de 2023 (El Niño): umidade do combustível a 70% da tabela. Provisório, como a tabela. */
    static final float DROUGHT_MOISTURE_FACTOR = 0.7f;

    final String name;
    final GeoGrid grid;
    final Landscape landscape;
    final Weather weather;
    final List<FireDetection> detections;
    /** Classe do WorldCover de cada célula, para o mapa de cobertura. */
    final byte[] landCover;
    final LocalDate firstDay;
    final LocalDate lastDay;

    private RealScenario(String name, GeoGrid grid, Landscape landscape, Weather weather,
                         List<FireDetection> detections, byte[] landCover, LocalDate firstDay, LocalDate lastDay) {
        this.name = name;
        this.grid = grid;
        this.landscape = landscape;
        this.weather = weather;
        this.detections = detections;
        this.landCover = landCover;
        this.firstDay = firstDay;
        this.lastDay = lastDay;
    }

    /** Baixa (uma vez) e monta o cenário; o vento é a média vetorial ERA5 de 3 a 13/10, o período mais ativo. */
    static RealScenario careiro2023(float moistureFactor) throws IOException {
        GeoGrid grid = new GeoGrid(CAREIRO_LATITUDE, CAREIRO_LONGITUDE, 512, 512, 30f);
        byte[] classes = RealLandscape.classes(grid, WorldCover.forGrid(grid));
        Landscape landscape = RealLandscape.build(grid,
                new TerrariumElevation(CachedHttpTiles.terrarium(), 13),
                classes,
                FuelTable.worldCover().withMoistureFactor(moistureFactor));
        List<FireDetection> detections = InpeFocos.read(InpeFocos.monthlyBrazil(YearMonth.of(2023, 10)),
                        InpeFocos.inside(grid).and(InpeFocos.viirs())).stream()
                .sorted(Comparator.comparing(FireDetection::timeUtc))
                .toList();
        LocalDate first = LocalDate.of(2023, 10, 1);
        LocalDate last = LocalDate.of(2023, 10, 31);
        Weather wind = OpenMeteoWind.meanToward(
                OpenMeteoWind.hourly(CAREIRO_LATITUDE, CAREIRO_LONGITUDE, first, last),
                LocalDate.of(2023, 10, 3).atStartOfDay(), LocalDate.of(2023, 10, 14).atStartOfDay());
        return new RealScenario("Careiro (AM), outubro de 2023", grid, landscape, wind, detections, classes, first, last);
    }

    List<FireDetection> on(LocalDate day) {
        return detections.stream().filter(d -> d.timeUtc().toLocalDate().equals(day)).toList();
    }

    /** Acende as células dos focos do dia; devolve quantas acenderam (as já queimadas ou na água não acendem). */
    int igniteDay(FireSimulation engine, LocalDate day) {
        int lit = 0;
        for (FireDetection d : on(day)) {
            var cell = grid.cellOf(d.latitude(), d.longitude());
            if (cell.isPresent() && engine.ignite(cell.get().x(), cell.get().y())) {
                lit++;
            }
        }
        return lit;
    }
}
