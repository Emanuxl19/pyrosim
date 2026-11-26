package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Blocos do ESA WorldCover 2021 v200 (10 m, dados abertos na AWS). Cada bloco cobre 3° × 3° e é nomeado pelo canto
 * sudoeste: {@code S06W060} vai de 6° a 3° S e de 60° a 57° W.
 */
public final class WorldCover {

    private static final String URL =
            "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_%s_Map.tif";

    private static final int TILE_DEGREES = 3;

    private WorldCover() {
    }

    public static String tileName(double latitude, double longitude) {
        int south = (int) Math.floor(latitude / 3) * 3;
        int west = (int) Math.floor(longitude / 3) * 3;
        return String.format(Locale.ROOT, "%s%02d%s%03d",
                south < 0 ? "S" : "N", Math.abs(south), west < 0 ? "W" : "E", Math.abs(west));
    }

    public static String url(String tileName) {
        return String.format(URL, tileName);
    }

    /** Baixa (uma vez) o bloco que contém o ponto e devolve o caminho no cache. */
    public static Path tileFor(double latitude, double longitude) throws IOException {
        return tileFile(tileName(latitude, longitude));
    }

    private static Path tileFile(String name) throws IOException {
        Path file = Downloads.cacheRoot().resolve("worldcover").resolve("ESA_WorldCover_10m_2021_v200_" + name + "_Map.tif");
        return Downloads.fetchIfMissing(URI.create(url(name)), file);
    }

    /**
     * Blocos que a caixa toca. Uma borda da caixa exatamente na borda de um bloco não puxa o vizinho: a caixa de
     * 3,5° a 3° S fica só nos blocos S06.
     */
    public static List<String> tileNames(double south, double north, double west, double east) {
        List<String> names = new ArrayList<>();
        for (int band = (int) Math.ceil(north / TILE_DEGREES) - 1; band >= (int) Math.floor(south / TILE_DEGREES); band--) {
            for (int column = (int) Math.floor(west / TILE_DEGREES);
                 column <= (int) Math.ceil(east / TILE_DEGREES) - 1; column++) {
                names.add(tileName((band + 0.5) * TILE_DEGREES, (column + 0.5) * TILE_DEGREES));
            }
        }
        return names;
    }

    /** Cobertura de vários blocos: cada caixa vai para o bloco que contém o centro dela. */
    static LandCoverSource mosaic(Map<String, LandCoverSource> tiles) {
        return (south, north, west, east) -> {
            String name = tileName((south + north) / 2, (west + east) / 2);
            LandCoverSource tile = tiles.get(name);
            if (tile == null) {
                throw new IllegalArgumentException("a caixa cai no bloco " + name + ", que não foi lido");
            }
            return tile.dominantClass(south, north, west, east);
        };
    }

    /**
     * Recorte do WorldCover que cobre a grade. Se a grade atravessar a borda de um bloco, lê o pedaço de cada bloco
     * e monta um mosaico.
     */
    public static LandCoverSource forGrid(GeoGrid grid) throws IOException {
        List<String> names = tileNames(grid.south(), grid.north(), grid.west(), grid.east());
        Map<String, LandCoverSource> tiles = new HashMap<>();
        for (String name : names) {
            double tileSouth = (name.charAt(0) == 'S' ? -1 : 1) * Integer.parseInt(name.substring(1, 3));
            double tileWest = (name.charAt(3) == 'W' ? -1 : 1) * Integer.parseInt(name.substring(4, 7));
            tiles.put(name, LandCoverRaster.read(tileFile(name),
                    Math.max(grid.south(), tileSouth),
                    Math.min(grid.north(), tileSouth + TILE_DEGREES),
                    Math.max(grid.west(), tileWest),
                    Math.min(grid.east(), tileWest + TILE_DEGREES)));
        }
        return names.size() == 1 ? tiles.get(names.get(0)) : mosaic(tiles);
    }
}
