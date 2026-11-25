package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.util.List;

/**
 * Quanto a propagação simulada antecipou os focos de calor que vieram depois.
 * <p>
 * Acerto é um foco numa célula que o modelo queimou (ou está queimando). Ao acaso, um foco cairia na área queimada
 * com probabilidade igual à fração queimada da área queimável; a razão entre as duas taxas mede o ganho sobre o
 * acaso: 1 é igual ao acaso, abaixo de 1 é pior.
 */
record ForecastSkill(int hits, int detections, int burnedCells, int burnableCells) {

    static ForecastSkill evaluate(byte[] state, GeoGrid grid, List<FireDetection> later) {
        int burnable = 0;
        int burned = 0;
        for (byte b : state) {
            if (b != CellState.NON_BURNABLE) {
                burnable++;
                if (b == CellState.BURNED || b == CellState.BURNING) {
                    burned++;
                }
            }
        }
        int hits = 0;
        for (FireDetection d : later) {
            var cell = grid.cellOf(d.latitude(), d.longitude());
            if (cell.isPresent() && burnedOrBurning(state[cell.get().y() * grid.width() + cell.get().x()])) {
                hits++;
            }
        }
        return new ForecastSkill(hits, later.size(), burned, burnable);
    }

    static boolean burnedOrBurning(byte state) {
        return state == CellState.BURNED || state == CellState.BURNING;
    }

    double hitRate() {
        return detections == 0 ? 0 : (double) hits / detections;
    }

    double burnedFraction() {
        return burnableCells == 0 ? 0 : (double) burnedCells / burnableCells;
    }

    double ratio() {
        return burnedFraction() == 0 ? 0 : hitRate() / burnedFraction();
    }
}
