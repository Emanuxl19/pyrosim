package io.github.emanuxl19.pyrosim.geo;

/**
 * Projeção dos mapas na web (EPSG:3857) em coordenadas de pixel globais: no zoom z o mundo tem 256·2^z pixels de
 * lado, o x cresce para leste a partir de 180° W e o y cresce para o sul a partir do topo.
 */
public final class WebMercator {

    public static final int TILE_SIZE = 256;
    private static final double EQUATOR_METERS_PER_PIXEL_Z0 = 156_543.033_92;

    private WebMercator() {
    }

    public static double worldSize(int zoom) {
        return TILE_SIZE * Math.pow(2, zoom);
    }

    public static double pixelX(double longitude, int zoom) {
        return (longitude + 180) / 360 * worldSize(zoom);
    }

    public static double pixelY(double latitude, int zoom) {
        double phi = Math.toRadians(latitude);
        return (1 - Math.log(Math.tan(phi) + 1 / Math.cos(phi)) / Math.PI) / 2 * worldSize(zoom);
    }

    /** Tamanho no chão de um pixel, que encolhe com o cosseno da latitude. */
    public static double metersPerPixel(double latitude, int zoom) {
        return EQUATOR_METERS_PER_PIXEL_Z0 * Math.cos(Math.toRadians(latitude)) / Math.pow(2, zoom);
    }
}
