package io.github.emanuxl19.pyrosim.core;

/**
 * Condições meteorológicas de um passo.
 * <p>
 * O vento é o vetor de deslocamento do ar em m/s, ou seja, para onde ele sopra. É o contrário da
 * convenção meteorológica, que informa de onde o vento vem.
 *
 * @param windX          componente para leste, em m/s
 * @param windY          componente para norte, em m/s
 * @param moistureFactor multiplica a umidade do combustível de todas as células (o resultado fica limitado a 1):
 *                       abaixo de 1 é ar seco, acima de 1 é ar úmido ou chuva; 1 deixa a umidade do terreno como está
 */
public record Weather(float windX, float windY, float moistureFactor) {

    public Weather {
        if (!(moistureFactor >= 0f) || Float.isInfinite(moistureFactor)) {
            throw new IllegalArgumentException("fator de umidade deve ser um número não negativo: " + moistureFactor);
        }
    }

    public Weather(float windX, float windY) {
        this(windX, windY, 1f);
    }

    public static Weather calm() {
        return new Weather(0f, 0f, 1f);
    }
}
