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
    void areaForaDoArquivoEhRecusada() {
        assertThatThrownBy(() -> LandCoverRaster.read(tiff, -3.5, -3.4, -59.0, -58.9))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fora");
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
