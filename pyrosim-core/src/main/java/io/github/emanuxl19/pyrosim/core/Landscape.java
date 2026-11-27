package io.github.emanuxl19.pyrosim.core;

import java.util.Arrays;

/**
 * Dados estáticos do terreno em Structure of Arrays, indexados por {@code y * width + x}.
 * <p>
 * x cresce para leste e y cresce para norte (a linha 0 é a borda sul). Os arrays devolvidos pelos
 * acessores são os internos, sem cópia, para os motores lerem direto; não os altere durante a simulação.
 */
public final class Landscape {

    private final int width;
    private final int height;
    private final float cellSizeMeters;
    private final float[] elevation;
    private final float[] fuel;
    private final float[] moisture;
    private final boolean[] barrier;

    private Landscape(int width, int height, float cellSizeMeters) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("dimensões devem ser positivas: " + width + "x" + height);
        }
        if (!(cellSizeMeters > 0f)) {
            throw new IllegalArgumentException("tamanho da célula deve ser positivo: " + cellSizeMeters);
        }
        this.width = width;
        this.height = height;
        this.cellSizeMeters = cellSizeMeters;
        int cells = Math.multiplyExact(width, height);
        this.elevation = new float[cells];
        this.fuel = new float[cells];
        this.moisture = new float[cells];
        this.barrier = new boolean[cells];
    }

    /** Terreno plano (elevação 0) com combustível e umidade uniformes, ambos entre 0 e 1. */
    public static Landscape flat(int width, int height, float cellSizeMeters, float fuel, float moisture) {
        requireUnitInterval("combustível", fuel);
        requireUnitInterval("umidade", moisture);
        Landscape landscape = new Landscape(width, height, cellSizeMeters);
        Arrays.fill(landscape.fuel, fuel);
        Arrays.fill(landscape.moisture, moisture);
        return landscape;
    }

    public int index(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            throw new IndexOutOfBoundsException("célula fora da grade " + width + "x" + height + ": (" + x + ", " + y + ")");
        }
        return y * width + x;
    }

    public void setElevation(int x, int y, float meters) {
        elevation[index(x, y)] = meters;
    }

    public void setFuel(int x, int y, float value) {
        requireUnitInterval("combustível", value);
        fuel[index(x, y)] = value;
    }

    public void setMoisture(int x, int y, float value) {
        requireUnitInterval("umidade", value);
        moisture[index(x, y)] = value;
    }

    /** Marca a célula como água, rocha ou aceiro. */
    public void setBarrier(int x, int y) {
        barrier[index(x, y)] = true;
    }

    /** Se a célula ({@code y * largura + x}) é barreira: água, cidade ou aceiro. */
    public boolean isBarrier(int cell) {
        return barrier[cell];
    }

    /**
     * Cópia deste terreno com mais barreiras: as daqui e as marcadas em {@code extra} (uma posição por célula). Os
     * arrays são copiados, então mexer num terreno não mexe no outro.
     */
    public Landscape withBarriers(boolean[] extra) {
        if (extra.length != barrier.length) {
            throw new IllegalArgumentException("as barreiras precisam de uma posição por célula (" + barrier.length
                    + "): " + extra.length);
        }
        Landscape copy = new Landscape(width, height, cellSizeMeters);
        System.arraycopy(elevation, 0, copy.elevation, 0, elevation.length);
        System.arraycopy(fuel, 0, copy.fuel, 0, fuel.length);
        System.arraycopy(moisture, 0, copy.moisture, 0, moisture.length);
        for (int i = 0; i < barrier.length; i++) {
            copy.barrier[i] = barrier[i] || extra[i];
        }
        return copy;
    }

    /** Novo array de estado: barreiras em {@link CellState#NON_BURNABLE}, o resto em {@link CellState#UNBURNED}. */
    public byte[] initialState() {
        byte[] state = new byte[barrier.length];
        for (int i = 0; i < state.length; i++) {
            state[i] = barrier[i] ? CellState.NON_BURNABLE : CellState.UNBURNED;
        }
        return state;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int cellCount() {
        return elevation.length;
    }

    public float cellSizeMeters() {
        return cellSizeMeters;
    }

    /** Elevação em metros. */
    public float[] elevation() {
        return elevation;
    }

    /** Disponibilidade de combustível, de 0 a 1. */
    public float[] fuel() {
        return fuel;
    }

    /** Umidade do combustível, de 0 a 1. */
    public float[] moisture() {
        return moisture;
    }

    private static void requireUnitInterval(String name, float value) {
        if (!(value >= 0f && value <= 1f)) {
            throw new IllegalArgumentException(name + " deve estar entre 0 e 1: " + value);
        }
    }
}
