package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Blocos do ESA WorldCover 2021 v200 (10 m, dados abertos na AWS). Cada bloco cobre 3° × 3° e é nomeado pelo canto
 * sudoeste: {@code S06W060} vai de 6° a 3° S e de 60° a 57° W.
 */
public final class WorldCover {

    private static final String URL =
            "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_%s_Map.tif";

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
        String name = tileName(latitude, longitude);
        Path file = Downloads.cacheRoot().resolve("worldcover").resolve("ESA_WorldCover_10m_2021_v200_" + name + "_Map.tif");
        return Downloads.fetchIfMissing(URI.create(url(name)), file);
    }

    /** Recorte do WorldCover que cobre a grade; a grade precisa caber num bloco só. */
    public static LandCoverRaster forGrid(GeoGrid grid) throws IOException {
        String southWest = tileName(grid.south(), grid.west());
        String northEast = tileName(grid.north(), grid.east());
        if (!southWest.equals(northEast)) {
            throw new IllegalArgumentException("a grade atravessa dois blocos do WorldCover (" + southWest + " e "
                    + northEast + "); ainda não há suporte a mosaico");
        }
        return LandCoverRaster.read(tileFor(grid.centerLatitude(), grid.centerLongitude()),
                grid.south(), grid.north(), grid.west(), grid.east());
    }
}
