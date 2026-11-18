package io.github.emanuxl19.pyrosim.core;

/**
 * Quantas células há em cada estado num passo.
 */
public record StepMetrics(long step, int unburned, int burning, int burned, int nonBurnable) {

    public static StepMetrics of(long step, byte[] state) {
        int unburned = 0;
        int burning = 0;
        int burned = 0;
        int nonBurnable = 0;
        for (byte s : state) {
            switch (s) {
                case CellState.UNBURNED -> unburned++;
                case CellState.BURNING -> burning++;
                case CellState.BURNED -> burned++;
                case CellState.NON_BURNABLE -> nonBurnable++;
                default -> throw new IllegalArgumentException("estado de célula desconhecido: " + s);
            }
        }
        return new StepMetrics(step, unburned, burning, burned, nonBurnable);
    }

    /** Área atingida pelo fogo (queimando + queimada), em hectares. */
    public double burnedAreaHectares(float cellSizeMeters) {
        return (burning + burned) * (double) cellSizeMeters * cellSizeMeters / 10_000.0;
    }

    /** Se ainda há fogo: sem células queimando, os próximos passos não mudam nada. */
    public boolean isActive() {
        return burning > 0;
    }
}
