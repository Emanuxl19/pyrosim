package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.GeoTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.plugins.tiff.TIFFTagSet;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LandCoverRasterTest {

    // como no WorldCover: pixel de 1/12000 grau, canto superior esquerdo em 60° W, 3° S
    private static final double PIXEL = 1.0 / 12000;
    private static final double OESTE = -60.0;
    private static final double NORTE = -3.0;
    private static final int LADO = 240;

    @TempDir
    Path pasta;

    private Path tiff;

    /** Metade oeste floresta (10), metade leste pasto (30), e uma faixa de água (80) nas linhas 100 a 109. */
    @BeforeEach
    void gravarGeoTiff() throws IOException {
        var img = new BufferedImage(LADO, LADO, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < LADO; y++) {
            for (int x = 0; x < LADO; x++) {
                int classe = y >= 100 && y < 110 ? 80 : x < LADO / 2 ? 10 : 30;
                img.getRaster().setSample(x, y, 0, classe);
            }
        }
        TIFFDirectory dir = new TIFFDirectory(
                new TIFFTagSet[] {BaselineTIFFTagSet.getInstance(), GeoTIFFTagSet.getInstance()}, null);
        GeoTIFFTagSet geo = GeoTIFFTagSet.getInstance();
        dir.addTIFFField(new TIFFField(geo.getTag(GeoTIFFTagSet.TAG_MODEL_PIXEL_SCALE), TIFFTag.TIFF_DOUBLE, 3,
                new double[] {PIXEL, PIXEL, 0}));
        dir.addTIFFField(new TIFFField(geo.getTag(GeoTIFFTagSet.TAG_MODEL_TIE_POINT), TIFFTag.TIFF_DOUBLE, 6,
                new double[] {0, 0, 0, OESTE, NORTE, 0}));

        tiff = pasta.resolve("cobertura.tif");
        ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(tiff.toFile())) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(img, null, dir.getAsMetadata()), null);
        } finally {
            writer.dispose();
        }
    }

    private static double lonDoPixel(double px) {
        return OESTE + (px + 0.5) * PIXEL;
    }

    private static double latDoPixel(double py) {
        return NORTE - (py + 0.5) * PIXEL;
    }

    @Test
    void leAGeorreferenciaDasTagsEAClassePorCoordenada() throws IOException {
        var raster = LandCoverRaster.read(tiff, latDoPixel(200), latDoPixel(10), lonDoPixel(10), lonDoPixel(230));

        assertThat(raster.classAt(latDoPixel(50), lonDoPixel(30))).isEqualTo(10);
        assertThat(raster.classAt(latDoPixel(50), lonDoPixel(200))).isEqualTo(30);
        assertThat(raster.classAt(latDoPixel(105), lonDoPixel(30))).isEqualTo(80);
    }

    @Test
    void classeMajoritariaDaAreaDeUmaCelula() throws IOException {
        var raster = LandCoverRaster.read(tiff, latDoPixel(200), latDoPixel(10), lonDoPixel(10), lonDoPixel(230));

        // caixa de 9 x 9 pixels com 6 colunas de floresta e 3 de pasto: ganha a floresta
        double sul = latDoPixel(54) - PIXEL / 2;
        double norte = latDoPixel(46) + PIXEL / 2;
        assertThat(raster.dominantClass(sul, norte, lonDoPixel(114) - PIXEL / 2, lonDoPixel(122) + PIXEL / 2))
                .isEqualTo(10);
        // a caixa só com pixels de pasto
        assertThat(raster.dominantClass(sul, norte, lonDoPixel(150), lonDoPixel(160))).isEqualTo(30);
    }

    @Test
    void areaColadaNaBordaDoArquivoEhLidaSemAFolga() throws IOException {
        // o mosaico de blocos pede áreas que terminam exatamente na borda do bloco
        var raster = LandCoverRaster.read(tiff, NORTE - LADO * PIXEL, NORTE, OESTE, OESTE + LADO * PIXEL);

        assertThat(raster.classAt(latDoPixel(0), lonDoPixel(0))).isEqualTo(10);
        assertThat(raster.classAt(latDoPixel(LADO - 1), lonDoPixel(LADO - 1))).isEqualTo(30);
    }

    @Test
    void rasterDeUmBytePorPixelEhUsadoSemCopia() {
        var img = new BufferedImage(4, 3, BufferedImage.TYPE_BYTE_GRAY);
        img.getRaster().setSample(2, 1, 0, 80);
        byte[] dados = ((java.awt.image.DataBufferByte) img.getRaster().getDataBuffer()).getData();

        byte[] classes = LandCoverRaster.samples(img.getRaster());

        assertThat(classes).isSameAs(dados);
        assertThat(classes[1 * 4 + 2] & 0xFF).isEqualTo(80);
    }

    @Test
    void recorteComMargemNoArrayEhCopiadoPixelAPixel() {
        var img = new BufferedImage(6, 5, BufferedImage.TYPE_BYTE_GRAY);
        img.getRaster().setSample(3, 2, 0, 30);
        // recorte de 3 x 2 a partir de (2, 1): o array do leitor tem a linha inteira de 6 pixels
        var recorte = img.getRaster().createChild(2, 1, 3, 2, 0, 0, null);

        byte[] classes = LandCoverRaster.samples(recorte);

        assertThat(classes).hasSize(6);
        assertThat(classes[1 * 3 + 1] & 0xFF).isEqualTo(30);
        assertThat(classes[0]).isZero();
    }

    @Test
    void leituraComUmPixelACadaNMantemAGeorreferencia() throws IOException {
        // o arquivo inteiro, um pixel a cada 4: 60 x 60, cada um com o lado de 4 pixels do original
        var raster = LandCoverRaster.read(tiff, NORTE - LADO * PIXEL, NORTE, OESTE, OESTE + LADO * PIXEL, 4);

        assertThat(raster.classAt(latDoPixel(50), lonDoPixel(30))).isEqualTo(10);
        assertThat(raster.classAt(latDoPixel(50), lonDoPixel(200))).isEqualTo(30);
        // a faixa de água das linhas 100 a 109 cai nas amostras das linhas 100, 104 e 108
        assertThat(raster.classAt(latDoPixel(105), lonDoPixel(30))).isEqualTo(80);
        assertThat(raster.pixelHectares(-3.0)).isCloseTo(16 * LandCoverRaster.read(tiff, latDoPixel(20),
                latDoPixel(10), lonDoPixel(10), lonDoPixel(20)).pixelHectares(-3.0), org.assertj.core.api.Assertions.within(1e-9));
    }

    @Test
    void contagemDeUmaCelulaNaoVazaParaAProxima() throws IOException {
        var raster = LandCoverRaster.read(tiff, latDoPixel(200), latDoPixel(10), lonDoPixel(10), lonDoPixel(230));
        double sul = latDoPixel(54) - PIXEL / 2;
        double norte = latDoPixel(46) + PIXEL / 2;

        // primeiro uma caixa só de floresta, com 81 pixels
        assertThat(raster.dominantClass(sul, norte, lonDoPixel(20) - PIXEL / 2, lonDoPixel(28) + PIXEL / 2))
                .isEqualTo(10);
        // depois 3 colunas de floresta e 6 de pasto: ganha o pasto, sem a contagem da caixa anterior
        assertThat(raster.dominantClass(sul, norte, lonDoPixel(117) - PIXEL / 2, lonDoPixel(125) + PIXEL / 2))
                .isEqualTo(30);
    }

    @Test
    void areaForaDoArquivoEhRecusada() {
        assertThatThrownBy(() -> LandCoverRaster.read(tiff, -3.5, -3.4, -59.0, -58.9))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fora");
    }

    /** O mesmo desenho do {@link #gravarGeoTiff}, com dois níveis reduzidos (120 e 60 pixels de lado). */
    private Path comNiveis() throws IOException {
        int[][] classes = new int[LADO][LADO];
        for (int y = 0; y < LADO; y++) {
            for (int x = 0; x < LADO; x++) {
                classes[y][x] = y >= 100 && y < 110 ? 80 : x < LADO / 2 ? 10 : 30;
            }
        }
        return GeoTiffs.writeWithOverviews(pasta.resolve("cog.tif"), classes, OESTE, NORTE, PIXEL, PIXEL, 2);
    }

    @Test
    void nivelReduzidoCobreOArquivoInteiroComAGeorreferenciaDoPrimeiro() throws IOException {
        LandCoverRaster nivel;
        try (var in = javax.imageio.ImageIO.createImageInputStream(comNiveis().toFile())) {
            nivel = LandCoverRaster.readLevel(in, "cog.tif", 2);
        }

        // 60 x 60 pixels de 4 pixels do original; o nível 2 guarda as linhas 100, 104 e 108 do original
        assertThat(nivel.pixelCount()).isEqualTo(60 * 60);
        assertThat(nivel.classAt(latDoPixel(50), lonDoPixel(30))).isEqualTo(10);
        assertThat(nivel.classAt(latDoPixel(50), lonDoPixel(200))).isEqualTo(30);
        assertThat(nivel.classAt(latDoPixel(105), lonDoPixel(30))).isEqualTo(80);
        assertThat(nivel.classAt(latDoPixel(113), lonDoPixel(30))).as("a linha 112 já é floresta").isEqualTo(10);
        assertThat(nivel.classAt(latDoPixel(LADO + 2), lonDoPixel(30))).as("fora do arquivo").isZero();
        assertThat(nivel.pixelHectares(-3.0)).isCloseTo(16 * LandCoverRaster.read(tiff, latDoPixel(20),
                latDoPixel(10), lonDoPixel(10), lonDoPixel(20)).pixelHectares(-3.0), org.assertj.core.api.Assertions.within(1e-9));
    }

    @Test
    void nivelLidoPorPedacosDaOMesmoQueOArquivo() throws IOException {
        Path cog = comNiveis();
        var remoto = new RangeImageInputStreamTest.FakeRemote(java.nio.file.Files.readAllBytes(cog));
        LandCoverRaster local;
        LandCoverRaster porPedacos;
        try (var in = javax.imageio.ImageIO.createImageInputStream(cog.toFile());
             var range = new RangeImageInputStream(remoto, 1024)) {
            local = LandCoverRaster.readLevel(in, "cog.tif", 1);
            porPedacos = LandCoverRaster.readLevel(range, "cog.tif", 1);
        }

        assertThat(porPedacos.histogram(NORTE - 1, NORTE, OESTE, OESTE + 1))
                .isEqualTo(local.histogram(NORTE - 1, NORTE, OESTE, OESTE + 1));
        assertThat(porPedacos.classAt(latDoPixel(105), lonDoPixel(200))).isEqualTo(80);
        assertThat(remoto.requests).as("o nível 1 não pede o arquivo inteiro de novo").isNotEmpty();
    }

    @Test
    void nivelGuardadoNoCacheVoltaIgual() throws IOException {
        LandCoverRaster nivel;
        try (var in = javax.imageio.ImageIO.createImageInputStream(comNiveis().toFile())) {
            nivel = LandCoverRaster.readLevel(in, "cog.tif", 2);
        }
        Path guardado = pasta.resolve("cache").resolve("nivel2.bin");

        nivel.save(guardado);
        LandCoverRaster lido = LandCoverRaster.load(guardado);

        assertThat(lido.pixelCount()).isEqualTo(nivel.pixelCount());
        assertThat(lido.histogram(NORTE - 1, NORTE, OESTE, OESTE + 1))
                .isEqualTo(nivel.histogram(NORTE - 1, NORTE, OESTE, OESTE + 1));
        assertThat(lido.classAt(latDoPixel(105), lonDoPixel(30))).isEqualTo(80);
        assertThat(lido.pixelHectares(-3.0)).isEqualTo(nivel.pixelHectares(-3.0));
        java.nio.file.Files.writeString(guardado, "outra coisa");
        assertThatThrownBy(() -> LandCoverRaster.load(guardado)).isInstanceOf(IOException.class);
    }

    @Test
    void nivelQueOArquivoNaoTemEhRecusado() throws IOException {
        try (var in = javax.imageio.ImageIO.createImageInputStream(comNiveis().toFile())) {
            assertThatThrownBy(() -> LandCoverRaster.readLevel(in, "cog.tif", 3))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("cog.tif").hasMessageContaining("3");
        }
    }

    @Test
    void cadaPixelDoRecorteTemUmIndiceProprio() throws IOException {
        var raster = LandCoverRaster.read(tiff, latDoPixel(200), latDoPixel(10), lonDoPixel(10), lonDoPixel(230));

        int a = raster.pixelAt(latDoPixel(50), lonDoPixel(30));
        int mesmoPixel = raster.pixelAt(latDoPixel(50) + PIXEL / 4, lonDoPixel(30) - PIXEL / 4);
        int vizinhoLeste = raster.pixelAt(latDoPixel(50), lonDoPixel(31));

        assertThat(a).isNotNegative().isEqualTo(mesmoPixel);
        assertThat(vizinhoLeste).isEqualTo(a + 1);
        assertThat(raster.pixelAt(-10, -70)).isEqualTo(-1);
    }
}
