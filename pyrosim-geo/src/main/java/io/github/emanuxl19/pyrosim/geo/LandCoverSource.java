package io.github.emanuxl19.pyrosim.geo;

/** Classe de cobertura do solo predominante numa caixa de latitude e longitude. */
@FunctionalInterface
public interface LandCoverSource {

    int dominantClass(double south, double north, double west, double east);
}
