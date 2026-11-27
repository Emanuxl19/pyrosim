package io.github.emanuxl19.pyrosim.vulkan;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.function.IntPredicate;

/**
 * O que não muda durante a simulação, um byte por célula, para o shader pintar o terreno. Nos 7 bits de baixo, o tipo
 * de cobertura do ESA WorldCover ({@link #FOREST} a {@link #MOSS}) ou, sem classe, o combustível em porcentagem a
 * partir de {@link #FUEL_BASE}; no bit alto, a marca de queimado observado ({@link #OBSERVED}).
 */
public final class TerrainSurface {

    public static final int FOREST = 1;
    public static final int SHRUB = 2;
    public static final int GRASS = 3;
    public static final int CROP = 4;
    public static final int URBAN = 5;
    public static final int BARE = 6;
    public static final int SNOW = 7;
    public static final int WATER = 8;
    public static final int WETLAND = 9;
    public static final int MANGROVE = 10;
    public static final int MOSS = 11;
    /** Feições do OpenStreetMap ({@link #overlayOsm}): rua, via principal, zona industrial ou comercial e aeroporto. */
    public static final int ROAD = 12;
    public static final int MAJOR_ROAD = 13;
    public static final int ZONE = 14;
    public static final int AIRPORT = 15;
    /** Combustível de 0 a 100% vira 16 a 116. */
    public static final int FUEL_BASE = 16;
    public static final int OBSERVED = 0x80;

    private TerrainSurface() {
    }

    /**
     * @param landCover      classe do WorldCover de cada célula (10, 20... 100); {@code null} ou classe 0 usa o
     *                       combustível, e a barreira sem classe vira água
     * @param observedBurned onde a área queimada observada marcou queima; {@code null} se não houver
     */
    public static byte[] encode(Landscape landscape, byte[] landCover, boolean[] observedBurned) {
        if (observedBurned != null && observedBurned.length != landscape.cellCount()) {
            throw new IllegalArgumentException("a máscara precisa de uma posição por célula (" + landscape.cellCount()
                    + ")");
        }
        return encodeWithObserved(landscape, landCover, observedBurned == null ? null : i -> observedBurned[i]);
    }

    /**
     * O mesmo, com o queimado observado dado por célula ({@code y * largura + x}), sem montar a máscara inteira: no
     * quadro de 2048², são 4 MB a menos.
     */
    public static byte[] encodeWithObserved(Landscape landscape, byte[] landCover, IntPredicate observedBurned) {
        int cells = landscape.cellCount();
        if (landCover != null && landCover.length != cells) {
            throw new IllegalArgumentException("as classes precisam de uma posição por célula (" + cells + ")");
        }
        byte[] initial = landscape.initialState();
        float[] fuel = landscape.fuel();
        byte[] surface = new byte[cells];
        for (int i = 0; i < cells; i++) {
            int kind = landCover != null ? kindOf(landCover[i] & 0xFF) : 0;
            if (kind == 0) {
                kind = initial[i] == CellState.NON_BURNABLE ? WATER
                        : FUEL_BASE + Math.round(Math.max(0f, Math.min(1f, fuel[i])) * 100);
            }
            if (observedBurned != null && observedBurned.test(i)) {
                kind |= OBSERVED;
            }
            surface[i] = (byte) kind;
        }
        return surface;
    }

    /**
     * Põe por cima da superfície as feições do OpenStreetMap, uma por célula: 1 zona industrial ou comercial, 2
     * aeroporto, 3 rua, 4 via principal ou pista (os códigos do {@code OsmMap}). Ruas e vias também passam sobre a
     * água (pontes); zonas e aeroportos não. O bit do queimado observado fica.
     */
    public static void overlayOsm(byte[] surface, byte[] osm) {
        if (osm.length != surface.length) {
            throw new IllegalArgumentException("as feições precisam de uma posição por célula");
        }
        for (int i = 0; i < surface.length; i++) {
            int kind = switch (osm[i]) {
                case 1 -> ZONE;
                case 2 -> AIRPORT;
                case 3 -> ROAD;
                case 4 -> MAJOR_ROAD;
                default -> 0;
            };
            if (kind == 0 || (kind == ZONE || kind == AIRPORT) && (surface[i] & 0x7F) == WATER) {
                continue;
            }
            surface[i] = (byte) (kind | surface[i] & OBSERVED);
        }
    }

    /** Classe do WorldCover (10 a 100) para o tipo de cobertura; 0 se a classe não existe. */
    static int kindOf(int worldCoverClass) {
        return switch (worldCoverClass) {
            case 10, 20, 30, 40, 50, 60, 70, 80, 90 -> worldCoverClass / 10;
            case 95 -> MANGROVE;
            case 100 -> MOSS;
            default -> 0;
        };
    }
}
