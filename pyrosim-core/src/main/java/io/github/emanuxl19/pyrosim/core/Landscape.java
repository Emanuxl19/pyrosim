package io.github.emanuxl19.pyrosim.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Dados estáticos do terreno em Structure of Arrays, indexados por {@code y * width + x}.
 * <p>
 * x cresce para leste e y cresce para norte (a linha 0 é a borda sul). Desde a fase 34, o relevo, o combustível e a
 * umidade ficam fora do heap, num {@link MemorySegment} cada, com {@link #HEADER_ROOM} bytes livres antes dos dados:
 * o motor na GPU usa essas camadas sem copiar (o TornadoVM escreve o cabeçalho dele na folga). Não altere as camadas
 * durante a simulação.
 */
public final class Landscape {

    /**
     * Os bytes livres antes dos dados de cada camada, para quem quiser usá-las sem copiar com um cabeçalho próprio (o
     * {@code FloatArray} do TornadoVM põe 16 ou 24 bytes).
     */
    public static final long HEADER_ROOM = 64;

    private static final ValueLayout.OfFloat FLOAT = ValueLayout.JAVA_FLOAT;

    private final int width;
    private final int height;
    private final int cells;
    private final float cellSizeMeters;
    // a camada inteira, com a folga, e só os dados, para a leitura conferir os limites dos dois lados
    private final MemorySegment elevationRoom;
    private final MemorySegment fuelRoom;
    private final MemorySegment moistureRoom;
    private final MemorySegment elevation;
    private final MemorySegment fuel;
    private final MemorySegment moisture;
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
        this.cells = Math.multiplyExact(width, height);
        this.elevationRoom = layer(cells);
        this.fuelRoom = layer(cells);
        this.moistureRoom = layer(cells);
        this.elevation = elevationRoom.asSlice(HEADER_ROOM);
        this.fuel = fuelRoom.asSlice(HEADER_ROOM);
        this.moisture = moistureRoom.asSlice(HEADER_ROOM);
        this.barrier = new boolean[cells];
    }

    /** Uma camada zerada fora do heap; a arena automática a devolve quando ninguém mais a alcança. */
    private static MemorySegment layer(int cells) {
        return Arena.ofAuto().allocate(HEADER_ROOM + 4L * cells, HEADER_ROOM);
    }

    /** Terreno plano (elevação 0) com combustível e umidade uniformes, ambos entre 0 e 1. */
    public static Landscape flat(int width, int height, float cellSizeMeters, float fuel, float moisture) {
        requireUnitInterval("combustível", fuel);
        requireUnitInterval("umidade", moisture);
        Landscape landscape = new Landscape(width, height, cellSizeMeters);
        for (int i = 0; i < landscape.cells; i++) {
            landscape.fuel.setAtIndex(FLOAT, i, fuel);
            landscape.moisture.setAtIndex(FLOAT, i, moisture);
        }
        return landscape;
    }

    public int index(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            throw new IndexOutOfBoundsException("célula fora da grade " + width + "x" + height + ": (" + x + ", " + y + ")");
        }
        return y * width + x;
    }

    public void setElevation(int x, int y, float meters) {
        elevation.setAtIndex(FLOAT, index(x, y), meters);
    }

    public void setFuel(int x, int y, float value) {
        requireUnitInterval("combustível", value);
        fuel.setAtIndex(FLOAT, index(x, y), value);
    }

    public void setMoisture(int x, int y, float value) {
        requireUnitInterval("umidade", value);
        moisture.setAtIndex(FLOAT, index(x, y), value);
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
     * Cópia deste terreno com mais barreiras: as daqui e as marcadas em {@code extra} (uma posição por célula). As
     * camadas são copiadas, então mexer num terreno não mexe no outro.
     */
    public Landscape withBarriers(boolean[] extra) {
        if (extra.length != barrier.length) {
            throw new IllegalArgumentException("as barreiras precisam de uma posição por célula (" + barrier.length
                    + "): " + extra.length);
        }
        Landscape copy = new Landscape(width, height, cellSizeMeters);
        copy.elevation.copyFrom(elevation);
        copy.fuel.copyFrom(fuel);
        copy.moisture.copyFrom(moisture);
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
        return cells;
    }

    public float cellSizeMeters() {
        return cellSizeMeters;
    }

    /** Elevação em metros da célula {@code cell} ({@code y * largura + x}). */
    public float elevation(int cell) {
        return elevation.getAtIndex(FLOAT, cell);
    }

    /** Disponibilidade de combustível da célula, de 0 a 1. */
    public float fuel(int cell) {
        return fuel.getAtIndex(FLOAT, cell);
    }

    /** Umidade do combustível da célula, de 0 a 1. */
    public float moisture(int cell) {
        return moisture.getAtIndex(FLOAT, cell);
    }

    /** A camada do relevo com os {@link #HEADER_ROOM} bytes livres antes dos dados, para usar sem copiar. */
    public MemorySegment elevationWithRoom() {
        return elevationRoom;
    }

    /** A camada do combustível com a folga antes dos dados. */
    public MemorySegment fuelWithRoom() {
        return fuelRoom;
    }

    /** A camada da umidade com a folga antes dos dados. */
    public MemorySegment moistureWithRoom() {
        return moistureRoom;
    }

    private static void requireUnitInterval(String name, float value) {
        if (!(value >= 0f && value <= 1f)) {
            throw new IllegalArgumentException(name + " deve estar entre 0 e 1: " + value);
        }
    }
}
