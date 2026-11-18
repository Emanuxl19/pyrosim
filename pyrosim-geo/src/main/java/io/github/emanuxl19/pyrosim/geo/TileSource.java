package io.github.emanuxl19.pyrosim.geo;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** De onde vêm os tiles de 256×256 pixels de um mapa Web Mercator. */
@FunctionalInterface
public interface TileSource {

    BufferedImage tile(int zoom, int tileX, int tileY) throws IOException;
}
