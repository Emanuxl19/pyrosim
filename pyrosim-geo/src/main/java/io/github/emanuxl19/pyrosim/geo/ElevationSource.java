package io.github.emanuxl19.pyrosim.geo;

/** Elevação do terreno, em metros, num ponto da Terra. */
@FunctionalInterface
public interface ElevationSource {

    double elevationAt(double latitude, double longitude);
}
