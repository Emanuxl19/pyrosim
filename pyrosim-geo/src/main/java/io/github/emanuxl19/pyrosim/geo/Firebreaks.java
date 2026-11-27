package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.Optional;

/**
 * As vias do OpenStreetMap ({@link OsmMap}) como aceiro: as células de via viram barreira, e o fogo não passa por
 * elas.
 * <p>
 * O fogo da simulação passa para os 8 vizinhos, e uma via na diagonal, desenhada célula a célula, deixa passagens
 * entre os degraus: de (1, 0) para (0, 1) por cima da via (0, 0)–(1, 1). Cada passagem dessas, quando uma das duas
 * células da diagonal é via, ganha uma célula de aceiro. As passagens só de água ou de cidade ficam como estavam,
 * para o terreno sem estradas não mudar.
 * <p>
 * Um foco VIIRS que cai numa célula de aceiro acende a célula livre mais perto do ponto do foco: o pixel do VIIRS tem
 * 375 m, e o fogo de beira de estrada queima o mato do lado, não o asfalto.
 */
public final class Firebreaks {

    /** Quais vias viram aceiro. */
    public enum Roads {
        NONE("sem aceiro"),
        MAJOR("vias principais"),
        ALL("todas as ruas");

        public final String label;

        Roads(String label) {
            this.label = label;
        }

        boolean includes(byte osmCode) {
            return switch (this) {
                case NONE -> false;
                case MAJOR -> osmCode == OsmMap.MAJOR_ROAD;
                case ALL -> osmCode == OsmMap.ROAD || osmCode == OsmMap.MAJOR_ROAD;
            };
        }
    }

    /** Vizinhos na ordem de desempate: os 4 de lado antes das diagonais. */
    private static final int[][] NEIGHBORS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};

    private final GeoGrid grid;
    private final Roads roads;
    private final boolean[] mask;
    private final int cells;
    private final Landscape landscape;

    private Firebreaks(GeoGrid grid, Roads roads, boolean[] mask, int cells, Landscape landscape) {
        this.grid = grid;
        this.roads = roads;
        this.mask = mask;
        this.cells = cells;
        this.landscape = landscape;
    }

    /**
     * As vias do tipo pedido no mapa do OpenStreetMap ({@code osm}, um código por célula), por cima do terreno
     * {@code base}, que não muda. Via sobre a água (ponte) continua água.
     */
    public static Firebreaks of(GeoGrid grid, Landscape base, byte[] osm, Roads roads) {
        int width = base.width();
        int height = base.height();
        if (grid.width() != width || grid.height() != height) {
            throw new IllegalArgumentException("a grade " + grid.width() + "x" + grid.height()
                    + " não é a do terreno " + width + "x" + height);
        }
        if (osm.length != base.cellCount()) {
            throw new IllegalArgumentException("o mapa precisa de uma posição por célula (" + base.cellCount() + "): "
                    + osm.length);
        }
        boolean[] mask = new boolean[osm.length];
        for (int i = 0; i < osm.length; i++) {
            mask[i] = roads.includes(osm[i]) && !base.isBarrier(i);
        }
        closeDiagonalGaps(mask, base);
        int cells = 0;
        for (boolean m : mask) {
            if (m) {
                cells++;
            }
        }
        return new Firebreaks(grid, roads, mask, cells, base.withBarriers(mask));
    }

    /**
     * Em cada bloco de 2 x 2 com barreira só numa diagonal, uma delas de via, e as outras duas células livres, marca
     * uma das livres. Repete até não sobrar passagem: uma marca nova pode abrir outra no bloco do lado.
     */
    static void closeDiagonalGaps(boolean[] mask, Landscape base) {
        int width = base.width();
        int height = base.height();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int y = 0; y + 1 < height; y++) {
                for (int x = 0; x + 1 < width; x++) {
                    int a = y * width + x;
                    int b = a + 1;
                    int c = a + width;
                    int d = c + 1;
                    boolean ba = mask[a] || base.isBarrier(a);
                    boolean bb = mask[b] || base.isBarrier(b);
                    boolean bc = mask[c] || base.isBarrier(c);
                    boolean bd = mask[d] || base.isBarrier(d);
                    if (ba && bd && !bb && !bc && (mask[a] || mask[d])) {
                        mask[b] = true;
                        changed = true;
                    } else if (bb && bc && !ba && !bd && (mask[b] || mask[c])) {
                        mask[a] = true;
                        changed = true;
                    }
                }
            }
        }
    }

    /** O terreno com as vias de barreira. */
    public Landscape landscape() {
        return landscape;
    }

    public Roads roads() {
        return roads;
    }

    /** Quantas células viraram aceiro (sem contar as que já eram água ou cidade). */
    public int cells() {
        return cells;
    }

    /** Se a célula ({@code y * largura + x}) virou aceiro. */
    public boolean isFirebreak(int cell) {
        return mask[cell];
    }

    /** Se o ponto cai numa célula de aceiro. */
    public boolean onFirebreak(double latitude, double longitude) {
        Optional<GeoGrid.Cell> cell = grid.cellOf(latitude, longitude);
        return cell.isPresent() && mask[cell.get().y() * grid.width() + cell.get().x()];
    }

    /**
     * A célula a acender para um foco no ponto: a do ponto, ou, se ela for aceiro, a vizinha sem barreira com o centro
     * mais perto do ponto. {@code -1} se o ponto cair fora da grade. Se a célula for água ou cidade, ela mesma, como
     * antes do aceiro (o motor recusa acender barreira).
     */
    public int ignitionCell(double latitude, double longitude) {
        Optional<GeoGrid.Cell> found = grid.cellOf(latitude, longitude);
        if (found.isEmpty()) {
            return -1;
        }
        int width = grid.width();
        int x = found.get().x();
        int y = found.get().y();
        int cell = y * width + x;
        if (!mask[cell]) {
            return cell;
        }
        double px = GridRaster.cellX(grid, longitude);
        double py = GridRaster.cellY(grid, latitude);
        int best = cell;
        double bestDistance = Double.MAX_VALUE;
        for (int[] n : NEIGHBORS) {
            int nx = x + n[0];
            int ny = y + n[1];
            if (nx < 0 || ny < 0 || nx >= width || ny >= grid.height() || landscape.isBarrier(ny * width + nx)) {
                continue;
            }
            double distance = (nx - px) * (nx - px) + (ny - py) * (ny - py);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = ny * width + nx;
            }
        }
        return best;
    }
}
