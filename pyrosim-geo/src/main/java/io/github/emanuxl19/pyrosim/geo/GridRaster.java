package io.github.emanuxl19.pyrosim.geo;

/**
 * Desenha feições vetoriais (linhas e polígonos em latitude e longitude) numa grade, um byte por célula. Um código
 * maior ganha de um menor: uma rua (3) por cima de uma zona industrial (1) fica rua, e a zona não apaga a rua.
 */
public final class GridRaster {

    private GridRaster() {
    }

    /**
     * Linha pelos pontos dados, com {@code width} células de largura (1 ou mais), sem buracos: o passo é de meia
     * célula ao longo do segmento.
     */
    public static void line(byte[] map, GeoGrid grid, double[] latitudes, double[] longitudes, byte code, int width) {
        for (int i = 1; i < latitudes.length; i++) {
            double x0 = cellX(grid, longitudes[i - 1]);
            double y0 = cellY(grid, latitudes[i - 1]);
            double x1 = cellX(grid, longitudes[i]);
            double y1 = cellY(grid, latitudes[i]);
            int steps = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) * 2) + 1;
            for (int s = 0; s <= steps; s++) {
                double t = s / (double) steps;
                stamp(map, grid, (int) Math.round(x0 + (x1 - x0) * t), (int) Math.round(y0 + (y1 - y0) * t), code,
                        width);
            }
        }
    }

    /** Preenche as células cujo centro cai dentro do polígono (regra par-ímpar); o último ponto pode repetir o 1º. */
    public static void polygon(byte[] map, GeoGrid grid, double[] latitudes, double[] longitudes, byte code) {
        int n = latitudes.length;
        if (n >= 2 && latitudes[0] == latitudes[n - 1] && longitudes[0] == longitudes[n - 1]) {
            n--;
        }
        if (n < 3) {
            return;
        }
        double[] xs = new double[n];
        double[] ys = new double[n];
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        double minX = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            xs[i] = cellX(grid, longitudes[i]);
            ys[i] = cellY(grid, latitudes[i]);
            minY = Math.min(minY, ys[i]);
            maxY = Math.max(maxY, ys[i]);
            minX = Math.min(minX, xs[i]);
            maxX = Math.max(maxX, xs[i]);
        }
        int y0 = Math.max(0, (int) Math.ceil(minY));
        int y1 = Math.min(grid.height() - 1, (int) Math.floor(maxY));
        int x0 = Math.max(0, (int) Math.ceil(minX));
        int x1 = Math.min(grid.width() - 1, (int) Math.floor(maxX));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (inside(xs, ys, n, x, y)) {
                    set(map, grid, x, y, code);
                }
            }
        }
    }

    private static boolean inside(double[] xs, double[] ys, int n, double x, double y) {
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** Coluna (com fração) do ponto: o centro da célula x está em x. */
    static double cellX(GeoGrid grid, double longitude) {
        return (longitude - grid.centerLongitude()) * grid.metersPerDegreeLongitude() / grid.cellSizeMeters()
                + (grid.width() - 1) / 2.0;
    }

    static double cellY(GeoGrid grid, double latitude) {
        return (latitude - grid.centerLatitude()) * grid.metersPerDegreeLatitude() / grid.cellSizeMeters()
                + (grid.height() - 1) / 2.0;
    }

    /** Marca a célula e, com largura maior que 1, as vizinhas num quadrado de lado {@code width}. */
    private static void stamp(byte[] map, GeoGrid grid, int x, int y, byte code, int width) {
        int from = -(width - 1) / 2;
        int to = width / 2;
        for (int dy = from; dy <= to; dy++) {
            for (int dx = from; dx <= to; dx++) {
                set(map, grid, x + dx, y + dy, code);
            }
        }
    }

    private static void set(byte[] map, GeoGrid grid, int x, int y, byte code) {
        if (x < 0 || y < 0 || x >= grid.width() || y >= grid.height()) {
            return;
        }
        int i = y * grid.width() + x;
        if (code > map[i]) {
            map[i] = code;
        }
    }
}
