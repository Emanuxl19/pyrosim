package io.github.emanuxl19.pyrosim.geo;

import java.util.Optional;

/**
 * A grade da simulação posta sobre a Terra: centro em latitude e longitude, células quadradas de lado fixo em metros.
 * <p>
 * Usa uma projeção equirretangular local, com metros por grau do elipsoide WGS84 na latitude do centro. Numa grade
 * de 15 km o erro disso fica na casa do centímetro. Como no {@code Landscape}, x cresce para leste e y para norte.
 */
public record GeoGrid(double centerLatitude, double centerLongitude, int width, int height, float cellSizeMeters) {

    public record Cell(int x, int y) {
    }

    public GeoGrid {
        if (width <= 0 || height <= 0 || !(cellSizeMeters > 0)) {
            throw new IllegalArgumentException("grade inválida: " + width + "x" + height + " de " + cellSizeMeters + " m");
        }
        if (Math.abs(centerLatitude) > 85) {
            throw new IllegalArgumentException("latitude fora do alcance da projeção local: " + centerLatitude);
        }
    }

    /** Comprimento de um grau de latitude no centro (série do WGS84). */
    public double metersPerDegreeLatitude() {
        double phi = Math.toRadians(centerLatitude);
        return 111_132.954 - 559.822 * Math.cos(2 * phi) + 1.175 * Math.cos(4 * phi);
    }

    /** Comprimento de um grau de longitude no centro (série do WGS84). */
    public double metersPerDegreeLongitude() {
        double phi = Math.toRadians(centerLatitude);
        return 111_412.84 * Math.cos(phi) - 93.5 * Math.cos(3 * phi) + 0.118 * Math.cos(5 * phi);
    }

    /** Latitude do centro da linha y (aceita frações). */
    public double latitudeOf(double y) {
        return centerLatitude + (y - (height - 1) / 2.0) * cellSizeMeters / metersPerDegreeLatitude();
    }

    /** Longitude do centro da coluna x (aceita frações). */
    public double longitudeOf(double x) {
        return centerLongitude + (x - (width - 1) / 2.0) * cellSizeMeters / metersPerDegreeLongitude();
    }

    /** Célula que contém o ponto, se ele estiver na grade. */
    public Optional<Cell> cellOf(double latitude, double longitude) {
        int x = (int) Math.round((longitude - centerLongitude) * metersPerDegreeLongitude() / cellSizeMeters
                + (width - 1) / 2.0);
        int y = (int) Math.round((latitude - centerLatitude) * metersPerDegreeLatitude() / cellSizeMeters
                + (height - 1) / 2.0);
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return Optional.empty();
        }
        return Optional.of(new Cell(x, y));
    }

    public double south() {
        return latitudeOf(-0.5);
    }

    public double north() {
        return latitudeOf(height - 0.5);
    }

    public double west() {
        return longitudeOf(-0.5);
    }

    public double east() {
        return longitudeOf(width - 0.5);
    }
}
