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
     * O mesmo estado de {@link #snapshot()}, copiado para um array do chamador: um laço de desenho reaproveita o mesmo
     * array a cada quadro em vez de alocar um novo. As implementações copiam direto, sem o array intermediário.
     *
     * @throws IllegalArgumentException se o array não tiver uma posição por célula
     */
    default void snapshotInto(byte[] target) {
        byte[] state = snapshot();
        if (target.length != state.length) {
            throw new IllegalArgumentException("array com " + target.length + " posições para " + state.length
                    + " células");
        }
        System.arraycopy(state, 0, target, 0, state.length);
    }

    /**
     * Carrega um estado salvo (por exemplo, um {@link #snapshot()}) e o contador de passos. O próximo
     * {@link #step()} continua dali como se a simulação nunca tivesse parado: o sorteio usa o passo restaurado.
     *
     * @throws IllegalArgumentException se o estado não tiver uma célula por posição da grade
     */
    void restore(byte[] state, long stepCount);

    /** Troca vento e umidade a partir do próximo passo, para o tempo variar ao longo da simulação. */
    void setWeather(Weather weather);

    /**
     * Começa, numa linha de fundo, o que o primeiro passo faria antes de andar (na GPU, compilar o kernel), para a
     * abertura da janela não esperar por isso (fase 35). Não muda o resultado; por padrão, não faz nada.
     */
    default void prepareInBackground() {
    }
}
