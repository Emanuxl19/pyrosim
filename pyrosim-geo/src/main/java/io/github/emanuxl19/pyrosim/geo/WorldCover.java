package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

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
        return Downloads.fetchIfMissing(URI.create(url(name)), tilePath(name));
    }

    private static Path tilePath(String name) {
        return Downloads.cacheRoot().resolve("worldcover").resolve("ESA_WorldCover_10m_2021_v200_" + name + "_Map.tif");
    }

    /**
     * A fonte de {@link #forGrid(GeoGrid, int)} para a chave do cache binário (fase 33): o passo e cada bloco que a
     * grade toca, com o tamanho e a data (sem baixar nada).
     */
    public static String sourceKey(GeoGrid grid, int step) throws IOException {
        Path[] files = tileNames(grid.south(), grid.north(), grid.west(), grid.east()).stream()
                .map(WorldCover::tilePath).toArray(Path[]::new);
        return "worldcover passo " + step + "|" + BinaryCache.stamp(files);
    }

    /** O mesmo para {@link #overviewForGrid(GeoGrid, int)}: o nível e o arquivo de nível de cada bloco. */
    public static String overviewSourceKey(GeoGrid grid, int level) throws IOException {
        Path levels = Downloads.cacheRoot().resolve("worldcover").resolve("nivel");
        Path[] files = tileNames(grid.south(), grid.north(), grid.west(), grid.east()).stream()
                .map(name -> levels.resolve(name + "_" + level + ".bin")).toArray(Path[]::new);
        return "worldcover nivel " + level + "|" + BinaryCache.stamp(files);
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
        // faixa e coluna de cada bloco como inteiros: formatar o nome a cada célula dava 4 GB de lixo no quadro de
        // Manaus (fase 18)
        int[] bands = new int[tiles.size()];
        int[] columns = new int[tiles.size()];
        LandCoverSource[] sources = new LandCoverSource[tiles.size()];
        int k = 0;
        for (var tile : tiles.entrySet()) {
            String name = tile.getKey();
            bands[k] = (name.charAt(0) == 'S' ? -1 : 1) * Integer.parseInt(name.substring(1, 3)) / TILE_DEGREES;
            columns[k] = (name.charAt(3) == 'W' ? -1 : 1) * Integer.parseInt(name.substring(4, 7)) / TILE_DEGREES;
            sources[k++] = tile.getValue();
        }
        return (south, north, west, east) -> {
            double latitude = (south + north) / 2;
            double longitude = (west + east) / 2;
            int band = (int) Math.floor(latitude / TILE_DEGREES);
            int column = (int) Math.floor(longitude / TILE_DEGREES);
            for (int i = 0; i < sources.length; i++) {
                if (bands[i] == band && columns[i] == column) {
                    return sources[i].dominantClass(south, north, west, east);
                }
            }
            throw new IllegalArgumentException("a caixa cai no bloco " + tileName(latitude, longitude)
                    + ", que não foi lido");
        };
    }

    /**
     * Recorte do WorldCover que cobre a grade. Se a grade atravessar a borda de um bloco, lê o pedaço de cada bloco
     * e monta um mosaico.
     */
    public static LandCoverSource forGrid(GeoGrid grid) throws IOException {
        return forGrid(grid, 1);
    }

    /** Abre o bloco no servidor, para ler aos pedaços. */
    interface Remote {
        ImageInputStream open(String tileName) throws IOException;
    }

    /**
     * Cobertura de uma grade de células de quilômetros pelo nível reduzido {@code level} dos blocos (o 6 tem pixel de
     * ~600 m): para o mapa de 2.000 km, que toca 49 blocos. Cada nível vem, nesta ordem, do cache de níveis, do bloco
     * inteiro já baixado ou do servidor aos pedaços (HTTP Range), e fica guardado no cache de níveis (uns 50 KB por
     * bloco). Os blocos inteiros não são baixados: seriam ~1 GB.
     */
    public static LandCoverSource overviewForGrid(GeoGrid grid, int level) throws IOException {
        return overviewForGrid(grid, level, Downloads.cacheRoot().resolve("worldcover"),
                name -> new RangeImageInputStream((offset, length) -> Downloads.range(URI.create(url(name)), offset,
                        length)));
    }

    static LandCoverSource overviewForGrid(GeoGrid grid, int level, Path directory, Remote remote)
            throws IOException {
        List<String> names = tileNames(grid.south(), grid.north(), grid.west(), grid.east());
        Map<String, LandCoverSource> tiles = new HashMap<>();
        for (String name : names) {
            Path cached = directory.resolve("nivel").resolve(name + "_" + level + ".bin");
            LandCoverRaster raster;
            if (Files.exists(cached)) {
                raster = LandCoverRaster.load(cached);
            } else {
                Path whole = directory.resolve("ESA_WorldCover_10m_2021_v200_" + name + "_Map.tif");
                try (ImageInputStream in = Files.exists(whole) ? ImageIO.createImageInputStream(whole.toFile())
                        : remote.open(name)) {
                    raster = LandCoverRaster.readLevel(in, name, level);
                }
                raster.save(cached);
            }
            tiles.put(name, raster);
        }
        return names.size() == 1 ? tiles.get(names.get(0)) : mosaic(tiles);
    }

    /** O mesmo, lendo um pixel a cada {@code step} (de 10 m): para grades de células bem maiores que o pixel. */
    public static LandCoverSource forGrid(GeoGrid grid, int step) throws IOException {
        List<String> names = tileNames(grid.south(), grid.north(), grid.west(), grid.east());
        Map<String, LandCoverSource> tiles = new HashMap<>();
        for (String name : names) {
            double tileSouth = (name.charAt(0) == 'S' ? -1 : 1) * Integer.parseInt(name.substring(1, 3));
            double tileWest = (name.charAt(3) == 'W' ? -1 : 1) * Integer.parseInt(name.substring(4, 7));
            tiles.put(name, LandCoverRaster.read(tileFile(name),
                    Math.max(grid.south(), tileSouth),
                    Math.min(grid.north(), tileSouth + TILE_DEGREES),
                    Math.max(grid.west(), tileWest),
                    Math.min(grid.east(), tileWest + TILE_DEGREES), step));
        }
        return names.size() == 1 ? tiles.get(names.get(0)) : mosaic(tiles);
    }
}
