package io.github.emanuxl19.pyrosim.core;

/**
 * Estados de uma célula, como {@code byte} para caber em arrays primitivos lidos pela CPU e pela GPU.
 */
public final class CellState {

    /** Tem combustível e ainda não pegou fogo. */
    public static final byte UNBURNED = 0;

    /** Em combustão neste passo. */
    public static final byte BURNING = 1;

    /** Combustível consumido. */
    public static final byte BURNED = 2;

    /** Água, rocha ou aceiro: nunca entra em combustão. */
    public static final byte NON_BURNABLE = 3;

    private CellState() {
    }
}
