package io.github.emanuxl19.pyrosim.geo;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Elevação a partir de tiles no formato <i>terrarium</i> (AWS Terrain Tiles): cada pixel guarda metros em ponto
 * fixo de 24 bits, {@code R·256 + G + B/256 − 32768}. O valor de um pixel vale no centro dele, e entre centros a
 * elevação é interpolada de forma bilinear.
 */
public final class TerrariumElevation implements ElevationSource {

    private final TileSource tiles;
    private final int zoom;
    private final Map<Long, BufferedImage> loaded = new HashMap<>();

    public TerrariumElevation(TileSource tiles, int zoom) {
        this.tiles = tiles;
        this.zoom = zoom;
    }

    public static double decode(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return r * 256 + g + b / 256.0 - 32768;
    }

    @Override
    public double elevationAt(double latitude, double longitude) {
        // coordenadas em pixels com a origem no centro do pixel (0, 0)
        double x = WebMercator.pixelX(longitude, zoom) - 0.5;
        double y = WebMercator.pixelY(latitude, zoom) - 0.5;
        long x0 = (long) Math.floor(x);
        long y0 = (long) Math.floor(y);
        double fx = x - x0;
        double fy = y - y0;
        double top = sample(x0, y0) * (1 - fx) + sample(x0 + 1, y0) * fx;
        double bottom = sample(x0, y0 + 1) * (1 - fx) + sample(x0 + 1, y0 + 1) * fx;
        return top * (1 - fy) + bottom * fy;
    }

    private double sample(long globalX, long globalY) {
        int tileX = (int) Math.floorDiv(globalX, WebMercator.TILE_SIZE);
        int tileY = (int) Math.floorDiv(globalY, WebMercator.TILE_SIZE);
        BufferedImage tile = loaded.computeIfAbsent(((long) tileX << 32) | (tileY & 0xFFFFFFFFL), key -> load(tileX, tileY));
        return decode(tile.getRGB(Math.floorMod(globalX, WebMercator.TILE_SIZE),
                Math.floorMod(globalY, WebMercator.TILE_SIZE)));
    }

    private BufferedImage load(int tileX, int tileY) {
        try {
            return tiles.tile(zoom, tileX, tileY);
        } catch (IOException e) {
            throw new UncheckedIOException("não foi possível obter o tile " + zoom + "/" + tileX + "/" + tileY, e);
        }
    }
}
