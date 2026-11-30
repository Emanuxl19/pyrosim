package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.YearMonth;
import java.util.Locale;

/**
 * A área queimada do MapBiomas Fogo em 30 m (CC-BY-SA), pelo Earth Engine, numa {@link GeoGrid}: com a grade de 30 m,
 * cada célula é um pixel. Duas fontes: a Coleção 5.1 (uma banda por ano, de 1985 a 2025, com o mês da queima) e o
 * monitor (uma imagem por mês desde 2019, com 1 onde queimou).
 */
public final class MapBiomasFire {

    /** De onde vem a área queimada. */
    public enum Source {
        MONITOR("monitor"), COLLECTION("colecao");

        final String label;

        Source(String label) {
            this.label = label;
        }
    }

    static final String COLLECTION_ASSET = "projects/mapbiomas-public/assets/brazil/fire/collection5_1/"
            + "mapbiomas_fire_collection51_monthly_burned_v1";
    static final String MONITOR_COLLECTION = "projects/mapbiomas-public/assets/brazil/fire/monitor/"
            + "mapbiomas_fire_monthly_burned_v1";
    /** O último ano da Coleção 5.1. */
    static final int COLLECTION_LAST_YEAR = 2025;

    private MapBiomasFire() {
    }

    static String asset(Source source, YearMonth month) {
        if (source == Source.MONITOR) {
            return MONITOR_COLLECTION + "/brazil-" + month.getYear() + "-" + month.getMonthValue();
        }
        if (month.getYear() > COLLECTION_LAST_YEAR) {
            throw new IllegalArgumentException("a Coleção 5.1 vai até " + COLLECTION_LAST_YEAR + ", não " + month);
        }
        return COLLECTION_ASSET;
    }

    static String band(Source source, YearMonth month) {
        return source == Source.MONITOR ? "FireMonth" : "burned_monthly_" + month.getYear();
    }

    /** 1 onde queimou no mês, 0 no resto, na ordem dos valores. */
    static byte[] mask(Source source, YearMonth month, byte[] values) {
        int burned = source == Source.MONITOR ? 1 : month.getMonthValue();
        byte[] classes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            classes[i] = (byte) (values[i] == burned ? 1 : 0);
        }
        return classes;
    }

    /** O raster das classes com a primeira linha no norte, um pixel por célula da grade. */
    public static LandCoverRaster raster(GeoGrid grid, byte[] classes) {
        return LandCoverRaster.of(classes, grid.width(), grid.height(), grid.west(), grid.north(),
                grid.longitudeOf(1) - grid.longitudeOf(0), grid.latitudeOf(1) - grid.latitudeOf(0));
    }

    static Path cacheFile(GeoGrid grid, Source source, YearMonth month) {
        return Downloads.cacheRoot().resolve("mapbiomas").resolve(String.format(Locale.ROOT,
                "fogo_%s_%s_%.4f_%.4f_%dx%d_%.0fm.npy", source.label, month, grid.centerLatitude(),
                grid.centerLongitude(), grid.width(), grid.height(), grid.cellSizeMeters()));
    }

    /** A área queimada do mês na grade (classe 1), do cache ou do Earth Engine. */
    public static LandCoverRaster forGrid(GeoGrid grid, YearMonth month, Source source,
                                          EarthEngine.ServiceAccount account) throws IOException {
        Path file = cacheFile(grid, source, month);
        if (!Files.exists(file)) {
            byte[] npy = EarthEngine.pixels(account, asset(source, month), band(source, month), grid);
            // confere antes de guardar: uma resposta estragada não fica no cache
            EarthEngine.npyValues(npy, grid.width(), grid.height());
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temporary = file.resolveSibling(file.getFileName() + ".parcial");
            Files.write(temporary, npy);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] values = EarthEngine.npyValues(Files.readAllBytes(file), grid.width(), grid.height());
        return raster(grid, mask(source, month, values));
    }
}
