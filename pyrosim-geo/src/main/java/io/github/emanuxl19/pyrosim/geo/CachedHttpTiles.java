package io.github.emanuxl19.pyrosim.geo;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Tiles baixados por HTTP e guardados em {@code cache/z/x/y.png}; da segunda vez em diante, lidos do disco. */
public final class CachedHttpTiles implements TileSource {

    /** AWS Terrain Tiles, formato terrarium (dados abertos, sem chave de acesso). */
    public static final String TERRARIUM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/%d/%d/%d.png";

    private final String urlTemplate;
    private final Path cacheDirectory;

    /** @param urlTemplate URL com três {@code %d}: zoom, x e y */
    public CachedHttpTiles(String urlTemplate, Path cacheDirectory) {
        this.urlTemplate = urlTemplate;
        this.cacheDirectory = cacheDirectory;
    }

    public static CachedHttpTiles terrarium() {
        return new CachedHttpTiles(TERRARIUM, Downloads.cacheRoot().resolve("terrarium"));
    }

    @Override
    public BufferedImage tile(int zoom, int tileX, int tileY) throws IOException {
        Path file = cacheDirectory.resolve(zoom + "/" + tileX + "/" + tileY + ".png");
        Downloads.fetchIfMissing(URI.create(String.format(urlTemplate, zoom, tileX, tileY)), file);
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException("o arquivo não é uma imagem: " + file);
        }
        return image;
    }
}
