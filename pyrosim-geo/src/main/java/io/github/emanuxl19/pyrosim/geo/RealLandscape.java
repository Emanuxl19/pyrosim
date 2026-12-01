package io.github.emanuxl19.pyrosim.geo;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/** Monta o terreno da simulação a partir de relevo e cobertura do solo reais. */
public final class RealLandscape {

    private RealLandscape() {
    }

    /**
     * Para cada célula: elevação no centro e a classe de cobertura predominante na área da célula, traduzida pela
     * tabela em combustível, umidade e barreira.
     */
    public static Landscape build(GeoGrid grid, ElevationSource elevation, LandCoverSource landCover, FuelTable fuels) {
        return build(grid, elevation, classes(grid, landCover), fuels);
    }

    /** Mesmo terreno, a partir das classes já calculadas (uma por célula, indexadas por {@code y * width + x}). */
    public static Landscape build(GeoGrid grid, ElevationSource elevation, byte[] classes, FuelTable fuels) {
        return build(grid, elevations(grid, elevation), classes, fuels);
    }

    /** A elevação no centro de cada célula ({@code y * width + x}), em metros. */
    public static float[] elevations(GeoGrid grid, ElevationSource elevation) {
        float[] elevations = new float[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            double latitude = grid.latitudeOf(y);
            for (int x = 0; x < grid.width(); x++) {
                elevations[y * grid.width() + x] = (float) elevation.elevationAt(latitude, grid.longitudeOf(x));
            }
        }
        return elevations;
    }

    /** O mesmo terreno, a partir das elevações e das classes já prontas. */
    public static Landscape build(GeoGrid grid, float[] elevations, byte[] classes, FuelTable fuels) {
        Landscape landscape = Landscape.flat(grid.width(), grid.height(), grid.cellSizeMeters(), 0f, 0f);
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                landscape.setElevation(x, y, elevations[y * grid.width() + x]);
                FuelTable.Fuel fuel = fuels.of(classes[y * grid.width() + x]);
                landscape.setFuel(x, y, fuel.fuel());
                landscape.setMoisture(x, y, fuel.moisture());
                if (fuel.barrier()) {
                    landscape.setBarrier(x, y);
                }
            }
        }
        return landscape;
    }

    /** Uma fonte que só é aberta se o cache não servir: abrir o WorldCover já descomprime o TIFF. */
    @FunctionalInterface
    public interface Source<T> {
        T open() throws IOException;
    }

    private static final String CACHE_KIND = "camadas";
    private static final int CACHE_VERSION = 1;

    /**
     * As classes da grade pelo cache binário em {@code cacheDir} (fase 33): prontas, se a chave bater (a grade e
     * {@code sourceKey}, que descreve a fonte e os arquivos dela); senão, a fonte é aberta, as classes calculadas e
     * guardadas. Sem pasta, sempre calcula.
     *
     * @param name o começo do nome do arquivo ("manaus", "anel-300km"...)
     */
    public static byte[] classes(GeoGrid grid, String name, String sourceKey, Path cacheDir,
                                 Source<LandCoverSource> landCover) throws IOException {
        if (cacheDir == null) {
            return classes(grid, landCover.open());
        }
        Path file = cacheDir.resolve(cacheName(name, grid, "classes"));
        String key = cacheKey(grid, sourceKey);
        return PathLocks.withLock(file, () -> {
            BinaryCache.Sections cached = BinaryCache.read(file, CACHE_KIND, key);
            if (cached != null && cached.bytes("classes").length == grid.width() * grid.height()) {
                return cached.bytes("classes");
            }
            byte[] classes = classes(grid, landCover.open());
            store(file, key, new BinaryCache.Sections().put("classes", classes));
            return classes;
        });
    }

    /** O mesmo para as elevações ({@link #elevations(GeoGrid, ElevationSource)}). */
    public static float[] elevations(GeoGrid grid, String name, String sourceKey, Path cacheDir,
                                     Source<ElevationSource> elevation) throws IOException {
        if (cacheDir == null) {
            return elevations(grid, elevation.open());
        }
        Path file = cacheDir.resolve(cacheName(name, grid, "relevo"));
        String key = cacheKey(grid, sourceKey);
        return PathLocks.withLock(file, () -> {
            BinaryCache.Sections cached = BinaryCache.read(file, CACHE_KIND, key);
            if (cached != null && cached.floats("relevo").length == grid.width() * grid.height()) {
                return cached.floats("relevo");
            }
            float[] elevations = elevations(grid, elevation.open());
            store(file, key, new BinaryCache.Sections().put("relevo", elevations));
            return elevations;
        });
    }

    private static String cacheName(String name, GeoGrid grid, String layer) {
        return String.format(Locale.ROOT, "%s_%.5f_%.5f_%dx%d_%.0fm_%s.bin", name, grid.centerLatitude(),
                grid.centerLongitude(), grid.width(), grid.height(), grid.cellSizeMeters(), layer);
    }

    private static String cacheKey(GeoGrid grid, String sourceKey) {
        return "v" + CACHE_VERSION + "|" + grid + "|" + sourceKey;
    }

    private static void store(Path file, String key, BinaryCache.Sections sections) {
        try {
            BinaryCache.write(file, CACHE_KIND, key, sections);
        } catch (IOException e) {
            // o cache é só um atalho: sem ele, a próxima abertura calcula de novo
            System.out.println("sem o cache binario das camadas: " + e.getMessage());
        }
    }

    /** Classe de cobertura predominante na área de cada célula. */
    public static byte[] classes(GeoGrid grid, LandCoverSource landCover) {
        byte[] classes = new byte[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            double south = grid.latitudeOf(y - 0.5);
            double north = grid.latitudeOf(y + 0.5);
            for (int x = 0; x < grid.width(); x++) {
                classes[y * grid.width() + x] = (byte) landCover.dominantClass(south, north,
                        grid.longitudeOf(x - 0.5), grid.longitudeOf(x + 0.5));
            }
        }
        return classes;
    }
}
