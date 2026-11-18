package io.github.emanuxl19.pyrosim.core;

/**
 * Motor de simulação, independente de onde roda (CPU ou GPU). A aplicação e o renderer só conhecem esta interface.
 */
public interface FireSimulation {

    /**
     * Acende a célula (x, y) se ela estiver {@link CellState#UNBURNED}.
     *
     * @return se a célula foi acesa; barreiras e células que já queimam ou queimaram ficam como estão
     * @throws IndexOutOfBoundsException se (x, y) estiver fora da grade
     */
    boolean ignite(int x, int y);

    /** Avança um passo: quem queimava vira {@link CellState#BURNED} e cada célula intacta sorteia a ignição. */
    void step();

    /** Volta ao estado inicial do terreno, sem fogo, no passo 0. */
    void reset();

    /** Quantidade de passos executados desde o início ou o último {@link #reset()}. */
    long stepCount();

    byte stateAt(int x, int y);

    /** Cópia do estado atual, indexada por {@code y * width + x}. */
    byte[] snapshot();

    /**
     * Carrega um estado salvo (por exemplo, um {@link #snapshot()}) e o contador de passos. O próximo
     * {@link #step()} continua dali como se a simulação nunca tivesse parado: o sorteio usa o passo restaurado.
     *
     * @throws IllegalArgumentException se o estado não tiver uma célula por posição da grade
     */
    void restore(byte[] state, long stepCount);

    /** Troca vento e umidade a partir do próximo passo, para o tempo variar ao longo da simulação. */
    void setWeather(Weather weather);
}
