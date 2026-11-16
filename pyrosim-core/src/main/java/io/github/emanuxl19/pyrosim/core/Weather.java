package io.github.emanuxl19.pyrosim.core;

/**
 * Condições meteorológicas de um passo.
 * <p>
 * O vento é o vetor de deslocamento do ar em m/s, ou seja, para onde ele sopra. É o contrário da
 * convenção meteorológica, que informa de onde o vento vem.
 *
 * @param windX componente para leste, em m/s
 * @param windY componente para norte, em m/s
 */
public record Weather(float windX, float windY) {

    public static Weather calm() {
        return new Weather(0f, 0f);
    }
}
