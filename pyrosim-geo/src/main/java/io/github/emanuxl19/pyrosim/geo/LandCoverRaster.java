package io.github.emanuxl19.pyrosim.geo;

import java.awt.Rectangle;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBufferByte;
import java.awt.image.Raster;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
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
    /** Contagem por classe do {@link #dominantClass}, reaproveitada; {@code touched} lista as classes a zerar. */
    private final int[] counts = new int[256];
    private final int[] touched = new int[256];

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

    /**
     * Um raster já pronto: {@code classes} com a primeira linha no norte, o canto noroeste em ({@code west},
     * {@code north}) e o tamanho do pixel em graus.
     */
    static LandCoverRaster of(byte[] classes, int width, int height, double west, double north, double degreesX,
                              double degreesY) {
        if (classes.length != width * height) {
            throw new IllegalArgumentException(classes.length + " classes para " + width + " x " + height + " pixels");
        }
        return new LandCoverRaster(classes.clone(), width, height, west, north, degreesX, degreesY);
    }

    /** Lê do arquivo só o retângulo que cobre a área pedida, com um pixel de folga em cada lado que não for borda. */
    public static LandCoverRaster read(Path tiff, double south, double north, double west, double east)
            throws IOException {
        return read(tiff, south, north, west, east, 1);
    }

    /**
     * O mesmo recorte, lendo só um pixel a cada {@code step} em cada direção: cada pixel do resultado vale pelo bloco
     * de {@code step} × {@code step} que começa nele. Para o mapa regional de 300 km, um pixel a cada 20 do WorldCover
     * (200 m) cabe em uns 2 MB em vez de uns 900 MB.
     */
    public static LandCoverRaster read(Path tiff, double south, double north, double west, double east, int step)
            throws IOException {
        if (step < 1) {
            throw new IllegalArgumentException("o passo da leitura precisa ser pelo menos 1: " + step);
        }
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
                param.setSourceSubsampling(step, step, 0, 0);
                Raster raster = reader.read(0, param).getRaster();
                byte[] classes = samples(raster);
                return new LandCoverRaster(classes, raster.getWidth(), raster.getHeight(),
                        fileWest + x0 * scale[0], fileNorth - y0 * scale[1], scale[0] * step, scale[1] * step);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * Um nível reduzido inteiro do arquivo: o nível {@code k} de um COG como o WorldCover tem cerca de 1/2^k dos
     * pixels de cada lado (no WorldCover, o nível 6 tem 562 × 562 pixels de ~600 m). As tags de georreferência estão
     * só no nível 0; o pixel do nível reduzido cobre a mesma extensão dividida pela largura dele, como no GDAL.
     *
     * @param in   o arquivo, local ou remoto ({@link RangeImageInputStream})
     * @param name nome do arquivo, para as mensagens
     */
    public static LandCoverRaster readLevel(ImageInputStream in, String name, int level) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
        if (!readers.hasNext()) {
            throw new IOException("formato não reconhecido: " + name);
        }
        ImageReader reader = readers.next();
        try {
            reader.setInput(in);
            int levels = reader.getNumImages(true);
            if (level < 0 || level >= levels) {
                throw new IOException(name + " não tem o nível " + level + " (tem " + levels + ")");
            }
            TIFFDirectory tags = TIFFDirectory.createFromMetadata(reader.getImageMetadata(0));
            double[] scale = doubles(tags, GeoTIFFTagSet.TAG_MODEL_PIXEL_SCALE, name);
            double[] tiePoint = doubles(tags, GeoTIFFTagSet.TAG_MODEL_TIE_POINT, name);
            double fileWest = tiePoint[3] - tiePoint[0] * scale[0];
            double fileNorth = tiePoint[4] + tiePoint[1] * scale[1];
            double degreesX = scale[0] * reader.getWidth(0) / reader.getWidth(level);
            double degreesY = scale[1] * reader.getHeight(0) / reader.getHeight(level);
            Raster raster = reader.read(level).getRaster();
            return new LandCoverRaster(samples(raster), raster.getWidth(), raster.getHeight(), fileWest, fileNorth,
                    degreesX, degreesY);
        } finally {
            reader.dispose();
        }
    }

    /** Formato do {@link #save}: "PYLC", versão, tamanho, georreferência e as classes, comprimido. */
    private static final int MAGIC = 0x50594C43;
    private static final int VERSION = 1;

    /** Guarda o recorte no cache (uns 50 KB por nível 6 de um bloco do WorldCover); o arquivo só aparece completo. */
    public void save(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path partial = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName().toString(), ".part");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(
                    Files.newOutputStream(partial))))) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeInt(width);
                out.writeInt(height);
                out.writeDouble(west);
                out.writeDouble(north);
                out.writeDouble(degreesPerPixelX);
                out.writeDouble(degreesPerPixelY);
                out.write(classes, 0, width * height);
            }
            Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    /** Lê o que o {@link #save} guardou. */
    public static LandCoverRaster load(Path file) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                throw new IOException("não é um recorte de cobertura guardado pelo PyroSim: " + file);
            }
            int width = in.readInt();
            int height = in.readInt();
            double west = in.readDouble();
            double north = in.readDouble();
            double degreesX = in.readDouble();
            double degreesY = in.readDouble();
            byte[] classes = new byte[width * height];
            in.readFully(classes);
            return new LandCoverRaster(classes, width, height, west, north, degreesX, degreesY);
        } catch (java.util.zip.ZipException | java.io.EOFException e) {
            throw new IOException("recorte de cobertura corrompido: " + file, e);
        }
    }

    /**
     * As classes do recorte, linha a linha. Quando o leitor já entrega um byte por pixel, sem margem nem deslocamento
     * (o caso do WorldCover e do AQ1km), usa o próprio array dele em vez de copiar pixel a pixel: no quadro de
     * Manaus, são 38 MB a menos no pico da leitura. Com um byte por pixel e o array do tamanho exato, a linha tem a
     * largura do recorte.
     */
    static byte[] samples(Raster raster) {
        int width = raster.getWidth();
        int height = raster.getHeight();
        if (raster.getDataBuffer() instanceof DataBufferByte bytes && bytes.getNumBanks() == 1
                && bytes.getOffset() == 0 && raster.getNumBands() == 1
                && raster.getSampleModelTranslateX() == 0 && raster.getSampleModelTranslateY() == 0
                && raster.getSampleModel() instanceof ComponentSampleModel model
                && model.getPixelStride() == 1
                && model.getBandOffsets()[0] == 0 && bytes.getData().length == width * height) {
            return bytes.getData();
        }
        byte[] classes = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                classes[y * width + x] = (byte) raster.getSample(raster.getMinX() + x, raster.getMinY() + y, 0);
            }
        }
        return classes;
    }

    private static double[] doubles(TIFFDirectory tags, int tag, Object tiff) throws IOException {
        TIFFField field = tags.getTIFFField(tag);
        if (field == null) {
            throw new IOException("o arquivo não tem a tag GeoTIFF " + tag + ": " + tiff);
        }
        return field.getAsDoubles();
    }

    /** Quantos pixels o recorte tem: os índices de {@link #pixelAt} vão de 0 a este valor menos 1. */
    public int pixelCount() {
        return width * height;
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

    /**
     * Classe mais frequente entre os pixels cujo centro cai na caixa; na falta de pixel, a do centro da caixa. A
     * contagem por classe é reaproveitada entre chamadas e zerada só nas classes usadas: alocar 1 KB por célula dava
     * 4 GB de lixo por quadro de Manaus (fase 18).
     */
    @Override
    public synchronized int dominantClass(double south, double north, double west, double east) {
        int touchedCount = 0;
        int x0 = (int) Math.ceil((west - this.west) / degreesPerPixelX - 0.5);
        int x1 = (int) Math.floor((east - this.west) / degreesPerPixelX - 0.5);
        int y0 = (int) Math.ceil((this.north - north) / degreesPerPixelY - 0.5);
        int y1 = (int) Math.floor((this.north - south) / degreesPerPixelY - 0.5);
        int best = -1;
        for (int y = Math.max(y0, 0); y <= Math.min(y1, height - 1); y++) {
            for (int x = Math.max(x0, 0); x <= Math.min(x1, width - 1); x++) {
                int c = classes[y * width + x] & 0xFF;
                if (counts[c]++ == 0) {
                    touched[touchedCount++] = c;
                }
                if (best < 0 || counts[c] > counts[best]) {
                    best = c;
                }
            }
        }
        for (int i = 0; i < touchedCount; i++) {
            counts[touched[i]] = 0;
        }
        return best >= 0 ? best : classAt((south + north) / 2, (west + east) / 2);
    }
}
