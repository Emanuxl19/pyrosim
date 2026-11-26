package io.github.emanuxl19.pyrosim.vulkan;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;

/**
 * O que não muda durante a simulação, um byte por célula, para o shader pintar o terreno: o combustível em
 * porcentagem (0 a 100) ou o tipo de barreira ({@link #WATER} ou {@link #URBAN}), e no bit alto a marca de queimado
 * observado ({@link #OBSERVED}), que a janela pode mostrar por cima.
 */
public final class TerrainSurface {

    public static final int WATER = 101;
    public static final int URBAN = 102;
    public static final int OBSERVED = 0x80;

    private TerrainSurface() {
    }

    /**
     * @param urban          onde a barreira é cidade e não água; {@code null} se toda barreira for água
     * @param observedBurned onde a área queimada observada marcou queima; {@code null} se não houver
     */
    public static byte[] encode(Landscape landscape, boolean[] urban, boolean[] observedBurned) {
        int cells = landscape.cellCount();
        if (urban != null && urban.length != cells || observedBurned != null && observedBurned.length != cells) {
            throw new IllegalArgumentException("as máscaras precisam ter uma posição por célula (" + cells + ")");
        }
        byte[] initial = landscape.initialState();
        float[] fuel = landscape.fuel();
        byte[] surface = new byte[cells];
        for (int i = 0; i < cells; i++) {
            int code;
            if (initial[i] == CellState.NON_BURNABLE) {
                code = urban != null && urban[i] ? URBAN : WATER;
            } else {
                code = Math.round(Math.max(0f, Math.min(1f, fuel[i])) * 100);
            }
            if (observedBurned != null && observedBurned[i]) {
                code |= OBSERVED;
            }
            surface[i] = (byte) code;
        }
        return surface;
    }
}
