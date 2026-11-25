package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Perda anual de cobertura florestal do Global Forest Change (Hansen et al., Universidade de Maryland), em pixels de
 * 1 segundo de arco (~30 m). A camada {@code lossyear} guarda, em cada pixel, o ano da perda menos 2000 (1 = 2001,
 * 25 = 2025) ou 0 se não houve perda. Os arquivos são peças de 10 × 10 graus, nomeadas pelo canto noroeste.
 * <p>
 * Perda de floresta inclui desmatamento e também a floresta morta por fogo. Por isso, a perda de um ano só serve de
 * preditor para o fogo dos anos seguintes.
 */
public final class HansenLoss {

    public static final String VERSION = "GFC-2025-v1.13";
    /** Último ano com perda mapeada nesta versão. */
    public static final int LAST_YEAR = 2025;
    private static final String URL =
            "https://storage.googleapis.com/earthenginepartners-hansen/%1$s/Hansen_%1$s_lossyear_%2$s.tif";

    private HansenLoss() {
    }

    /** Nome da peça que contém o ponto, como {@code 00N_060W}; um ponto na borda fica na peça ao norte e a leste. */
    public static String tileName(double latitude, double longitude) {
        int north = (int) Math.floor(latitude / 10) * 10 + 10;
        int west = (int) Math.floor(longitude / 10) * 10;
        return String.format(Locale.ROOT, "%02d%s_%03d%s", Math.abs(north), north >= 0 ? "N" : "S",
                Math.abs(west), west >= 0 ? "E" : "W");
    }

    public static String url(String tile) {
        return String.format(Locale.ROOT, URL, VERSION, tile);
    }

    /** Baixa a peça uma vez (cerca de 120 MB) e devolve o caminho no cache. */
    public static Path tile(String tile) throws IOException {
        return Downloads.fetchIfMissing(URI.create(url(tile)),
                Downloads.cacheRoot().resolve("hansen").resolve("Hansen_" + VERSION + "_lossyear_" + tile + ".tif"));
    }

    /**
     * Hectares por valor de {@code lossyear} dentro da caixa: o índice k é a perda do ano 2000 + k, e o índice 0 é a
     * área sem perda. A área do pixel é a da latitude do centro da caixa.
     */
    public static double[] hectaresByYear(LandCoverRaster lossyear, double south, double north, double west,
                                          double east) {
        int[] counts = lossyear.histogram(south, north, west, east);
        double pixel = lossyear.pixelHectares((south + north) / 2);
        double[] hectares = new double[LAST_YEAR - 2000 + 1];
        for (int k = 0; k < hectares.length; k++) {
            hectares[k] = counts[k] * pixel;
        }
        return hectares;
    }
}
