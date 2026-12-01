package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.Locale;

/**
 * Área queimada mensal do INPE (AQ1km, Coleção 2, a partir do MODIS): GeoTIFF de 0,01° (~1,1 km) sobre a América do
 * Sul, valor 1 onde queimou no mês. Lido pelo {@link LandCoverRaster}, como qualquer GeoTIFF de classes.
 */
public final class InpeBurnedArea {

    /** Lado de um pixel, em graus. */
    public static final double PIXEL_DEGREES = 0.01;

    private static final String URL =
            "https://dataserver-coids.inpe.br/queimadas/queimadas/area_queimada/colecao2/tif/%d_%02d_AQM_modis.tif";

    private InpeBurnedArea() {
    }

    public static String url(YearMonth month) {
        return String.format(Locale.ROOT, URL, month.getYear(), month.getMonthValue());
    }

    /** Uma leitura que pode não ter arquivo ainda. */
    interface Read {
        LandCoverRaster read() throws IOException;
    }

    /** O que {@code read} devolve, ou {@code null} se o servidor disser 404 (o mosaico ainda não saiu). */
    static LandCoverRaster ifPublished(Read read) throws IOException {
        try {
            return read.read();
        } catch (Downloads.NotFoundException e) {
            return null;
        }
    }

    /**
     * O mosaico do mês na grade, ou {@code null} se o INPE ainda não o publicou: ele sai semanas depois do mês, e na
     * virada a janela não pode cair por isso (fase 35).
     */
    public static LandCoverRaster forGridIfPublished(GeoGrid grid, YearMonth month) throws IOException {
        return ifPublished(() -> forGrid(grid, month));
    }

    /** Baixa (uma vez) o mosaico do mês e recorta a área da grade. */
    public static LandCoverRaster forGrid(GeoGrid grid, YearMonth month) throws IOException {
        Path file = Downloads.cacheRoot().resolve("aq1km")
                .resolve(String.format(Locale.ROOT, "%d_%02d_AQM_modis.tif", month.getYear(), month.getMonthValue()));
        Downloads.fetchIfMissing(URI.create(url(month)), file);
        return LandCoverRaster.read(file, grid.south(), grid.north(), grid.west(), grid.east());
    }
}
