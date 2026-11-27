package io.github.emanuxl19.pyrosim.core.rothermel;

/**
 * A forma do fogo que cresce a partir de um ponto (Anderson, 1983, na forma da behave, {@code fireSize.cpp}): a razão
 * comprimento/largura vem do vento efetivo, e a velocidade numa direção, da excentricidade da elipse.
 */
public final class FireEllipse {

    private static final double MPH = 0.44704;

    private FireEllipse() {
    }

    /** Razão comprimento/largura para o vento efetivo em m/s: 1 sem vento, no máximo 8. */
    public static double lengthToBreadth(double effectiveWindMetersPerSecond) {
        double u = effectiveWindMetersPerSecond / MPH;
        if (u <= 1e-7) {
            return 1;
        }
        return Math.min(8.0, 0.936 * Math.exp(0.1147 * u) + 0.461 * Math.exp(-0.0692 * u) - 0.397);
    }

    public static double eccentricity(double lengthToBreadth) {
        double x = lengthToBreadth * lengthToBreadth - 1.0;
        return x > 0 ? Math.sqrt(x) / lengthToBreadth : 0;
    }

    /** A velocidade na direção {@code azimuth}, para a velocidade máxima {@code head} na direção {@code headAzimuth}. */
    public static double rateAt(double head, double headAzimuth, double eccentricity, double azimuth) {
        return head * (1 - eccentricity) / (1 - eccentricity * Math.cos(azimuth - headAzimuth));
    }
}
