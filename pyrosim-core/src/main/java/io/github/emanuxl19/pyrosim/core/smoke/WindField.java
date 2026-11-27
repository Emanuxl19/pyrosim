package io.github.emanuxl19.pyrosim.core.smoke;

/** Vento horizontal num ponto e num instante, para o transporte da fumaça. */
@FunctionalInterface
public interface WindField {

    /**
     * Escreve em {@code eastNorth} as componentes do vento em m/s: {@code [0]} para leste, {@code [1]} para norte (para
     * onde o vento sopra, não de onde vem). O array é do chamador, para não alocar no laço dos puffs.
     *
     * @param seconds segundos desde o início do campo
     */
    void at(double latitude, double longitude, double seconds, double[] eastNorth);
}
