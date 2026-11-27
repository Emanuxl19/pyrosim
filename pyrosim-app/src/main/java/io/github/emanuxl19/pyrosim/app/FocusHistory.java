package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import java.io.IOException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Os focos VIIRS de vários meses em volta da grade de Careiro, lidos do CSV do INPE uma vez por mês, e as notas que
 * saem deles: a densidade (persistência, fase 6) e a taxa por classe de cobertura (fase 5).
 * <p>
 * Os focos ficam numa grade com margem de {@value #MARGIN} células (14,4 km) de cada lado, com o mesmo centro e a
 * mesma célula: a célula (x, y) da grade é a (x + MARGIN, y + MARGIN) da grade com margem. Assim, a densidade perto
 * da borda conta os focos que caem logo fora.
 */
final class FocusHistory {

    static final int MARGIN = 480;

    final GeoGrid grid;
    private final GeoGrid wide;
    private final Map<YearMonth, List<Integer>> wideCells = new HashMap<>();

    FocusHistory(GeoGrid grid) {
        this.grid = grid;
        wide = new GeoGrid(grid.centerLatitude(), grid.centerLongitude(), grid.width() + 2 * MARGIN,
                grid.height() + 2 * MARGIN, grid.cellSizeMeters());
    }

    /** Agosto a novembro do ano: a estação de fogo na Amazônia central. */
    static List<YearMonth> season(int year) {
        return List.of(YearMonth.of(year, 8), YearMonth.of(year, 9), YearMonth.of(year, 10), YearMonth.of(year, 11));
    }

    /** Os focos dos meses que caem na grade, com os índices dela ({@code y * largura + x}). */
    List<Integer> inner(List<YearMonth> months) throws IOException {
        List<Integer> cells = new ArrayList<>();
        for (YearMonth m : months) {
            for (int cell : wide(m)) {
                int x = cell % wide.width() - MARGIN;
                int y = cell / wide.width() - MARGIN;
                if (x >= 0 && y >= 0 && x < grid.width() && y < grid.height()) {
                    cells.add(y * grid.width() + x);
                }
            }
        }
        return cells;
    }

    /** Densidade dos focos dos meses, calculada na grade com margem e recortada para a grade. */
    double[] density(List<YearMonth> months, double sigmaMeters) throws IOException {
        List<Integer> cells = new ArrayList<>();
        for (YearMonth m : months) {
            cells.addAll(wide(m));
        }
        double[] big = FirePersistence.density(wide.width(), wide.height(), cells, sigmaMeters / grid.cellSizeMeters());
        return FirePersistence.crop(big, wide.width(), MARGIN, grid.width(), grid.height());
    }

    /** Nota por classe de cobertura (sem borda), com a taxa de focos de cada classe nos meses de treino. */
    double[] classScores(List<YearMonth> trainMonths) throws IOException {
        byte[] classes = RealLandscape.classes(grid, WorldCover.forGrid(grid));
        int[] classOnly = IgnitionModel.categories(classes, grid.width(), grid.height(), 0);
        for (int i = 0; i < classOnly.length; i++) {
            classOnly[i] %= IgnitionModel.GROUPS;
        }
        return IgnitionModel.train(classOnly, inner(trainMonths)).scores();
    }

    private List<Integer> wide(YearMonth month) throws IOException {
        List<Integer> cells = wideCells.get(month);
        if (cells == null) {
            cells = new ArrayList<>();
            for (FireDetection f : InpeFocos.read(InpeFocos.monthlyBrazil(month),
                    InpeFocos.inside(wide).and(InpeFocos.viirs()))) {
                GeoGrid.Cell c = wide.cellOf(f.latitude(), f.longitude()).orElseThrow();
                cells.add(c.y() * wide.width() + c.x());
            }
            wideCells.put(month, cells);
        }
        return cells;
    }
}
