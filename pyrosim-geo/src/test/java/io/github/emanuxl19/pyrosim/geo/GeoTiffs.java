package io.github.emanuxl19.pyrosim.geo;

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

/** Grava GeoTIFFs de classes sintéticos, com as mesmas tags de georreferência do WorldCover e do AQ1km. */
final class GeoTiffs {

    private GeoTiffs() {
    }

    /** @param classes classe de cada pixel, {@code [linha][coluna]}, com a linha 0 no norte */
    static Path write(Path file, int[][] classes, double west, double north, double degreesX, double degreesY)
            throws IOException {
        int height = classes.length;
        int width = classes[0].length;
        var img = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                img.getRaster().setSample(x, y, 0, classes[y][x]);
            }
        }
        TIFFDirectory dir = new TIFFDirectory(
                new TIFFTagSet[] {BaselineTIFFTagSet.getInstance(), GeoTIFFTagSet.getInstance()}, null);
        GeoTIFFTagSet geo = GeoTIFFTagSet.getInstance();
        dir.addTIFFField(new TIFFField(geo.getTag(GeoTIFFTagSet.TAG_MODEL_PIXEL_SCALE), TIFFTag.TIFF_DOUBLE, 3,
                new double[] {degreesX, degreesY, 0}));
        dir.addTIFFField(new TIFFField(geo.getTag(GeoTIFFTagSet.TAG_MODEL_TIE_POINT), TIFFTag.TIFF_DOUBLE, 6,
                new double[] {0, 0, 0, west, north, 0}));
        ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(img, null, dir.getAsMetadata()), null);
        } finally {
            writer.dispose();
        }
        return file;
    }
}
