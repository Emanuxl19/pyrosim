package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.DetectionColumns;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Os focos de um anel como calor no próprio terreno. Um marcador por foco não cabe no anel de 2.000 km (150 mil em
 * novembro de 2026; a camada de texto tem 120 mil vértices): cada célula de 4 km com foco nos dias do filtro acende no
 * estado da camada, com a contagem e o brilho do dia, e o shader pinta a cor do calor.
 * <p>
 * O byte do estado: {@value #HEAT} (tem foco) + {@value #GLOW} (foco de hoje) + a contagem até {@value #MAX_COUNT}.
 * As células sem foco ficam com o estado de base (a água e a cidade).
 */
final class FociHeat {

    static final int HEAT = 128;
    static final int GLOW = 64;
    static final int MAX_COUNT = 63;

    private final DetectionColumns detections;
    /** Dia de cada foco (0 = o primeiro do mês). */
    private final int[] day;
    /** Células com foco e, para cada uma, os focos dela em {@code byCell[start[k]..start[k + 1])}. */
    private final int[] cells;
    private final int[] start;
    private final int[] byCell;
    private final int lastDay;
    /** Os dias do último estado entregue pelo {@link #stateIfChanged}. */
    private boolean[] lastShows;
    private boolean[] lastGlows;

    /** Só os focos do mês, dentro da grade. */
    FociHeat(GeoGrid grid, List<FireDetection> all, YearMonth month) {
        // em colunas (fase 36): os focos do anel de 2.000 km não viram objetos para o mapa de calor
        DetectionColumns columns = DetectionColumns.of(all);
        long monthStart = month.atDay(1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        long monthEnd = month.plusMonths(1).atDay(1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        List<Integer> kept = new ArrayList<>();
        List<Integer> cellOf = new ArrayList<>();
        List<Integer> days = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            long second = columns.epochSecond(i);
            if (second < monthStart || second >= monthEnd) {
                continue;
            }
            var cell = grid.cellOf(columns.latitude(i), columns.longitude(i));
            if (cell.isPresent()) {
                kept.add(i);
                cellOf.add(cell.get().y() * grid.width() + cell.get().x());
                days.add((int) ((second - monthStart) / 86_400));
            }
        }
        // uma vista das colunas do anel, sem copiá-las: o anel já as guarda
        this.detections = columns.view(kept.stream().mapToInt(Integer::intValue).toArray());
        this.day = days.stream().mapToInt(Integer::intValue).toArray();
        this.lastDay = Arrays.stream(day).max().orElse(0);
        // ordena os índices dos focos pela célula, mantendo a ordem de hora dentro dela
        Integer[] order = new Integer[kept.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(cellOf.get(a), cellOf.get(b)));
        this.byCell = new int[order.length];
        List<Integer> distinct = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        for (int i = 0; i < order.length; i++) {
            byCell[i] = order[i];
            int c = cellOf.get(order[i]);
            if (distinct.isEmpty() || distinct.get(distinct.size() - 1) != c) {
                distinct.add(c);
                starts.add(i);
            }
        }
        starts.add(order.length);
        this.cells = distinct.stream().mapToInt(Integer::intValue).toArray();
        this.start = starts.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Os focos do anel no mês. */
    DetectionColumns detections() {
        return detections;
    }

    /** O último dia do mês com foco (0 = o primeiro). */
    int lastDay() {
        return lastDay;
    }

    /** Os dias que o filtro mostra ({@code [0]}) e os que brilham ({@code [1]}), de 0 a {@code days} − 1. */
    static boolean[][] days(ViewFilter filter, int days, int simulationDay, boolean finished, int lastDay) {
        boolean[][] d = new boolean[2][days];
        for (int i = 0; i < days; i++) {
            d[0][i] = filter.shows(i, simulationDay, finished, lastDay);
            d[1][i] = filter.glows(i, simulationDay, finished, lastDay);
        }
        return d;
    }

    /** O estado da camada: {@code base} copiada, com as células de foco marcadas. */
    byte[] state(byte[] base, boolean[] shows, boolean[] glows) {
        byte[] state = base.clone();
        for (int k = 0; k < cells.length; k++) {
            int count = 0;
            boolean glow = false;
            for (int i = start[k]; i < start[k + 1]; i++) {
                int d = day[byCell[i]];
                if (d < shows.length && shows[d]) {
                    count++;
                    glow |= d < glows.length && glows[d];
                }
            }
            if (count > 0) {
                state[cells[k]] = (byte) (HEAT | (glow ? GLOW : 0) | Math.min(count, MAX_COUNT));
            }
        }
        return state;
    }

    /** O mesmo, só quando os dias mudaram desde a última chamada; {@code null} se não mudaram. */
    byte[] stateIfChanged(byte[] base, boolean[] shows, boolean[] glows) {
        if (Arrays.equals(shows, lastShows) && Arrays.equals(glows, lastGlows)) {
            return null;
        }
        lastShows = shows.clone();
        lastGlows = glows.clone();
        return state(base, shows, glows);
    }

    /** Quantos focos a célula ({@code y * largura + x}) tem nos dias. */
    int count(int cell, boolean[] shows) {
        int k = Arrays.binarySearch(cells, cell);
        if (k < 0) {
            return 0;
        }
        int count = 0;
        for (int i = start[k]; i < start[k + 1]; i++) {
            int d = day[byCell[i]];
            count += d < shows.length && shows[d] ? 1 : 0;
        }
        return count;
    }

    /** O foco de maior FRP da célula nos dias (sem FRP conta como o menor); {@code null} se não houver foco. */
    FireDetection strongest(int cell, boolean[] shows) {
        int k = Arrays.binarySearch(cells, cell);
        if (k < 0) {
            return null;
        }
        FireDetection best = null;
        for (int i = start[k]; i < start[k + 1]; i++) {
            FireDetection f = detections.get(byCell[i]);
            int d = day[byCell[i]];
            if (d >= shows.length || !shows[d]) {
                continue;
            }
            float frp = f.frp() == null ? -1 : f.frp();
            if (best == null || frp > (best.frp() == null ? -1 : best.frp())) {
                best = f;
            }
        }
        return best;
    }
}
