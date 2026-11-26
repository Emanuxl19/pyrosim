package io.github.emanuxl19.pyrosim.geo;

import java.awt.Rectangle;
import java.awt.image.Raster;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.plugins.tiff.GeoTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.stream.ImageInputStream;

/**
 * Recorte de um GeoTIFF de classes (como o ESA WorldCover) em latitude e longitude.
 * <p>
 * A georreferência vem das tags do próprio arquivo: escala do pixel (33550) e ponto de amarração (33922), com o
 * canto superior esquerdo do pixel (0, 0) em (longitude, latitude). O arquivo do WorldCover tem 36.000 × 36.000
 * pixels; o leitor TIFF do Java só descomprime os blocos de 1024 × 1024 que tocam a área pedida.
 */
public final class LandCoverRaster implements LandCoverSource {

    private static final double EDGE_TOLERANCE = 1e-6;

    private final byte[] classes;
    private final int width;
    private final int height;
    private final double west;
    private final double north;
    private final double degreesPerPixelX;
    private final double degreesPerPixelY;

    private LandCoverRaster(byte[] classes, int width, int height, double west, double north,
                            double degreesPerPixelX, double degreesPerPixelY) {
        this.classes = classes;
        this.width = width;
        this.height = height;
        this.west = west;
        this.north = north;
        this.degreesPerPixelX = degreesPerPixelX;
        this.degreesPerPixelY = degreesPerPixelY;
    }

    /** Lê do arquivo só o retângulo que cobre a área pedida, com um pixel de folga em cada lado que não for borda. */
    public static LandCoverRaster read(Path tiff, double south, double north, double west, double east)
            throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(tiff.toFile())) {
            if (in == null) {
                throw new IOException("não foi possível abrir " + tiff);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("formato não reconhecido: " + tiff);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                TIFFDirectory tags = TIFFDirectory.createFromMetadata(reader.getImageMetadata(0));
                double[] scale = doubles(tags, GeoTIFFTagSet.TAG_MODEL_PIXEL_SCALE, tiff);
                double[] tiePoint = doubles(tags, GeoTIFFTagSet.TAG_MODEL_TIE_POINT, tiff);
                // o ponto de amarração liga o pixel (i, j) à coordenada (x, y): aqui, pixel → longitude, latitude
                double fileWest = tiePoint[3] - tiePoint[0] * scale[0];
                double fileNorth = tiePoint[4] + tiePoint[1] * scale[1];

                // tolerância de um milionésimo de pixel: a borda de um bloco não vira um pixel a mais por arredondamento
                int x0 = (int) Math.floor((west - fileWest) / scale[0] + EDGE_TOLERANCE);
                int x1 = (int) Math.ceil((east - fileWest) / scale[0] - EDGE_TOLERANCE);
                int y0 = (int) Math.floor((fileNorth - north) / scale[1] + EDGE_TOLERANCE);
                int y1 = (int) Math.ceil((fileNorth - south) / scale[1] - EDGE_TOLERANCE);
                int fileWidth = reader.getWidth(0);
                int fileHeight = reader.getHeight(0);
                if (x0 < 0 || y0 < 0 || x1 > fileWidth || y1 > fileHeight) {
                    throw new IllegalArgumentException(String.format(
                            "área fora do arquivo %s: pedida %.4f a %.4f de latitude, %.4f a %.4f de longitude",
                            tiff.getFileName(), south, north, west, east));
                }
                // a folga não passa da borda do arquivo: na borda de um bloco, o vizinho é outro arquivo
                x0 = Math.max(x0 - 1, 0);
                x1 = Math.min(x1 + 1, fileWidth);
                y0 = Math.max(y0 - 1, 0);
                y1 = Math.min(y1 + 1, fileHeight);

                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceRegion(new Rectangle(x0, y0, x1 - x0, y1 - y0));
                Raster raster = reader.read(0, param).getRaster();
                byte[] classes = new byte[raster.getWidth() * raster.getHeight()];
                for (int y = 0; y < raster.getHeight(); y++) {
                    for (int x = 0; x < raster.getWidth(); x++) {
                        classes[y * raster.getWidth() + x] = (byte) raster.getSample(x, y, 0);
                    }
                }
                return new LandCoverRaster(classes, raster.getWidth(), raster.getHeight(),
                        fileWest + x0 * scale[0], fileNorth - y0 * scale[1], scale[0], scale[1]);
            } finally {
                reader.dispose();
            }
        }
    }

    private static double[] doubles(TIFFDirectory tags, int tag, Path tiff) throws IOException {
        TIFFField field = tags.getTIFFField(tag);
        if (field == null) {
            throw new IOException("o arquivo não tem a tag GeoTIFF " + tag + ": " + tiff);
        }
        return field.getAsDoubles();
    }

    /** Índice do pixel que contém o ponto, dentro do recorte ({@code linha * largura + coluna}); −1 fora dele. */
    public int pixelAt(double latitude, double longitude) {
        int x = (int) Math.floor((longitude - west) / degreesPerPixelX);
        int y = (int) Math.floor((north - latitude) / degreesPerPixelY);
        return x < 0 || y < 0 || x >= width || y >= height ? -1 : y * width + x;
    }

    /** Classe do pixel que contém o ponto; 0 fora do recorte. */
    public int classAt(double latitude, double longitude) {
        int x = (int) Math.floor((longitude - west) / degreesPerPixelX);
        int y = (int) Math.floor((north - latitude) / degreesPerPixelY);
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return 0;
        }
        return classes[y * width + x] & 0xFF;
    }

    /** Quantos pixels de cada classe (0 a 255) têm o centro dentro da caixa. */
    public int[] histogram(double south, double north, double west, double east) {
        int[] counts = new int[256];
        int x0 = (int) Math.ceil((west - this.west) / degreesPerPixelX - 0.5);
        int x1 = (int) Math.floor((east - this.west) / degreesPerPixelX - 0.5);
        int y0 = (int) Math.ceil((this.north - north) / degreesPerPixelY - 0.5);
        int y1 = (int) Math.floor((this.north - south) / degreesPerPixelY - 0.5);
        for (int y = Math.max(y0, 0); y <= Math.min(y1, height - 1); y++) {
            for (int x = Math.max(x0, 0); x <= Math.min(x1, width - 1); x++) {
                counts[classes[y * width + x] & 0xFF]++;
            }
        }
        return counts;
    }

    /** Área de um pixel em hectares na latitude dada, com os metros por grau do WGS84 da {@link GeoGrid}. */
    public double pixelHectares(double latitude) {
        GeoGrid here = new GeoGrid(latitude, 0, 1, 1, 1f);
        return degreesPerPixelX * here.metersPerDegreeLongitude() * degreesPerPixelY * here.metersPerDegreeLatitude()
                / 10_000;
    }

    /** Classe mais frequente entre os pixels cujo centro cai na caixa; na falta de pixel, a do centro da caixa. */
    @Override
    public int dominantClass(double south, double north, double west, double east) {
        int[] counts = new int[256];
        int x0 = (int) Math.ceil((west - this.west) / degreesPerPixelX - 0.5);
        int x1 = (int) Math.floor((east - this.west) / degreesPerPixelX - 0.5);
        int y0 = (int) Math.ceil((this.north - north) / degreesPerPixelY - 0.5);
        int y1 = (int) Math.floor((this.north - south) / degreesPerPixelY - 0.5);
        int best = -1;
        for (int y = Math.max(y0, 0); y <= Math.min(y1, height - 1); y++) {
            for (int x = Math.max(x0, 0); x <= Math.min(x1, width - 1); x++) {
                int c = classes[y * width + x] & 0xFF;
                counts[c]++;
                if (best < 0 || counts[c] > counts[best]) {
                    best = c;
                }
            }
        }
        return best >= 0 ? best : classAt((south + north) / 2, (west + east) / 2);
    }
}
