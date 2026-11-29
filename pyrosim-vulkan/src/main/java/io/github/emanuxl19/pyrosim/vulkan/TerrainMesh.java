package io.github.emanuxl19.pyrosim.vulkan;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * Malha do terreno: um vértice a cada {@code stride} células e dois triângulos por quadrado entre quatro vértices
 * vizinhos. Com passo 1, um vértice por célula.
 * <p>
 * Mundo em metros, com o centro do mapa na origem: x para leste, y para cima e o norte em −z. Cada vértice tem
 * posição (3), normal (3) e a célula (x, y) que ele representa. O shader usa a célula interpolada para buscar o estado
 * e a superfície da célula mais próxima ({@link TerrainSurface}), então cada célula aparece com borda nítida mesmo
 * quando a malha tem menos vértices que a grade.
 */
public final class TerrainMesh {

    public static final int FLOATS_PER_VERTEX = 8;
    /** O lado de um bloco, em quadrados da malha: o quadro de Manaus (512 quadrados por lado) fica com 8 × 8 blocos. */
    public static final int TILE_QUADS = 64;

    /**
     * Um bloco da malha: os seus índices ({@code indexCount} a partir de {@code firstIndex}) e a caixa que contém os
     * vértices dele, no mundo, com o exagero vertical da malha.
     */
    public record Tile(int firstIndex, int indexCount, float minX, float minY, float minZ, float maxX, float maxY,
                       float maxZ) {
    }

    private final float[] vertices;
    private final int[] indices;
    private final List<Tile> tiles;

    private TerrainMesh(float[] vertices, int[] indices, List<Tile> tiles) {
        this.vertices = vertices;
        this.indices = indices;
        this.tiles = List.copyOf(tiles);
    }

    /** @param verticalExaggeration multiplica as elevações, para o relevo aparecer num mapa de quilômetros */
    public static TerrainMesh build(Landscape landscape, float verticalExaggeration) {
        return build(landscape, verticalExaggeration, 1);
    }

    /**
     * Malha com um vértice a cada {@code stride} células; a última coluna e a última linha sempre entram. A elevação
     * do vértice é a média das células a até {@code stride / 2} dele em cada direção (cortada na borda da grade), o
     * que também suaviza o ruído do relevo.
     */
    public static TerrainMesh build(Landscape landscape, float verticalExaggeration, int stride) {
        return build(landscape, verticalExaggeration, stride, null);
    }

    /** Quadrados a deixar de fora da malha, pelo centro em coordenadas de célula: o buraco onde outra malha fica. */
    @FunctionalInterface
    public interface QuadFilter {
        boolean skip(float centerX, float centerY);
    }

    /** A malha com passo, sem os quadrados que o filtro tira ({@code null} mantém todos). */
    public static TerrainMesh build(Landscape landscape, float verticalExaggeration, int stride, QuadFilter skip) {
        return build(landscape, verticalExaggeration, stride, skip, null, 0);
    }

    /**
     * A malha com o relevo aplainado onde {@code flatten} diz (cidade, ruas, água): o SRTM mede o topo dos telhados e da
     * copa, e o exagero vertical transforma isso em morro. Em cada vértice, a fração dessas células no bloco dele mistura
     * a média do bloco com a média larga, de raio {@code flattenRadius} células. Só o desenho: a simulação usa o relevo
     * do terreno como ele é.
     */
    public static TerrainMesh build(Landscape landscape, float verticalExaggeration, int stride, QuadFilter skip,
                                    IntPredicate flatten, int flattenRadius) {
        if (stride < 1) {
            throw new IllegalArgumentException("o passo da malha precisa ser pelo menos 1: " + stride);
        }
        int width = landscape.width();
        int height = landscape.height();
        float cell = landscape.cellSizeMeters();
        int[] columns = positions(width, stride);
        int[] rows = positions(height, stride);
        float[] elevation = blockMeans(landscape, columns, rows, stride / 2);
        if (flatten != null) {
            float[] wide = blockMeans(landscape, columns, rows, flattenRadius);
            // a fração é medida numa janela de metade do raio largo: as manchas de mata no meio da cidade também alisam
            float[] fraction = flatFraction(landscape, columns, rows, Math.max(stride / 2, flattenRadius / 2), flatten);
            for (int k = 0; k < elevation.length; k++) {
                elevation[k] += (wide[k] - elevation[k]) * fraction[k];
            }
        }
        float halfWidth = (width - 1) / 2f;
        float halfHeight = (height - 1) / 2f;

        int vertexColumns = columns.length;
        float[] vertices = new float[columns.length * rows.length * FLOATS_PER_VERTEX];
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < vertexColumns; i++) {
                int x = columns[i];
                int y = rows[j];
                int o = (j * vertexColumns + i) * FLOATS_PER_VERTEX;
                vertices[o] = (x - halfWidth) * cell;
                vertices[o + 1] = elevation[j * vertexColumns + i] * verticalExaggeration;
                vertices[o + 2] = -(y - halfHeight) * cell;

                // inclinação por diferença central entre vértices (na borda, para o lado que existe), em m/m
                int west = Math.max(i - 1, 0);
                int east = Math.min(i + 1, vertexColumns - 1);
                int south = Math.max(j - 1, 0);
                int north = Math.min(j + 1, rows.length - 1);
                float dEast = east == west ? 0f
                        : (elevation[j * vertexColumns + east] - elevation[j * vertexColumns + west])
                                * verticalExaggeration / ((columns[east] - columns[west]) * cell);
                float dNorth = north == south ? 0f
                        : (elevation[north * vertexColumns + i] - elevation[south * vertexColumns + i])
                                * verticalExaggeration / ((rows[north] - rows[south]) * cell);
                // superfície y = f(x, z) com z = −norte: normal (−∂f/∂x, 1, −∂f/∂z) = (−dEast, 1, dNorth)
                float nx = 0f - dEast;
                float length = (float) Math.sqrt(nx * nx + 1f + dNorth * dNorth);
                vertices[o + 3] = nx / length;
                vertices[o + 4] = 1f / length;
                vertices[o + 5] = dNorth / length;

                vertices[o + 6] = x;
                vertices[o + 7] = y;
            }
        }

        int quadColumns = vertexColumns - 1;
        int quadRows = rows.length - 1;
        int[] indices = new int[quadColumns * quadRows * 6];
        List<Tile> tiles = new ArrayList<>();
        int k = 0;
        // os índices saem bloco a bloco, para o desenho pular os blocos fora da vista (fase 32)
        for (int tj = 0; tj < quadRows; tj += TILE_QUADS) {
            for (int ti = 0; ti < quadColumns; ti += TILE_QUADS) {
                int first = k;
                float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                    -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
                for (int j = tj; j < Math.min(tj + TILE_QUADS, quadRows); j++) {
                    for (int i = ti; i < Math.min(ti + TILE_QUADS, quadColumns); i++) {
                        if (skip != null && skip.skip((columns[i] + columns[i + 1]) / 2f,
                                (rows[j] + rows[j + 1]) / 2f)) {
                            continue;
                        }
                        int a = j * vertexColumns + i;
                        int b = a + 1;
                        int c = a + vertexColumns;
                        int d = c + 1;
                        indices[k++] = a;
                        indices[k++] = b;
                        indices[k++] = c;
                        indices[k++] = b;
                        indices[k++] = d;
                        indices[k++] = c;
                        include(box, vertices, a);
                        include(box, vertices, b);
                        include(box, vertices, c);
                        include(box, vertices, d);
                    }
                }
                if (k > first) {
                    tiles.add(new Tile(first, k - first, box[0], box[1], box[2], box[3], box[4], box[5]));
                }
            }
        }
        return new TerrainMesh(vertices, k == indices.length ? indices : Arrays.copyOf(indices, k), tiles);
    }

    private static void include(float[] box, float[] vertices, int vertex) {
        int o = vertex * FLOATS_PER_VERTEX;
        for (int axis = 0; axis < 3; axis++) {
            box[axis] = Math.min(box[axis], vertices[o + axis]);
            box[axis + 3] = Math.max(box[axis + 3], vertices[o + axis]);
        }
    }

    /** 0, passo, 2 × passo... e a última posição, se ainda não entrou. */
    private static int[] positions(int size, int stride) {
        int count = (size - 1) / stride + 1;
        boolean lastMissing = (size - 1) % stride != 0;
        int[] positions = new int[count + (lastMissing ? 1 : 0)];
        for (int k = 0; k < count; k++) {
            positions[k] = k * stride;
        }
        if (lastMissing) {
            positions[count] = size - 1;
        }
        return positions;
    }

    /** Fração das células do bloco de raio {@code radius} em volta de cada vértice que o filtro aplaina. */
    private static float[] flatFraction(Landscape landscape, int[] columns, int[] rows, int radius,
                                        IntPredicate flatten) {
        int width = landscape.width();
        int height = landscape.height();
        float[] fraction = new float[columns.length * rows.length];
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < columns.length; i++) {
                int flat = 0;
                int cells = 0;
                for (int y = Math.max(rows[j] - radius, 0); y <= Math.min(rows[j] + radius, height - 1); y++) {
                    for (int x = Math.max(columns[i] - radius, 0); x <= Math.min(columns[i] + radius, width - 1); x++) {
                        flat += flatten.test(y * width + x) ? 1 : 0;
                        cells++;
                    }
                }
                fraction[j * columns.length + i] = flat / (float) cells;
            }
        }
        return fraction;
    }

    /** Média da elevação no bloco de raio {@code radius} em volta de cada vértice, com somas acumuladas em linha. */
    private static float[] blockMeans(Landscape landscape, int[] columns, int[] rows, int radius) {
        int width = landscape.width();
        int height = landscape.height();
        float[] elevation = landscape.elevation();
        if (radius == 0) {
            float[] picked = new float[columns.length * rows.length];
            for (int j = 0; j < rows.length; j++) {
                for (int i = 0; i < columns.length; i++) {
                    picked[j * columns.length + i] = elevation[rows[j] * width + columns[i]];
                }
            }
            return picked;
        }
        double[] rowSums = new double[width + 1];
        double[] sums = new double[columns.length * rows.length];
        int[] counts = new int[sums.length];
        for (int j = 0; j < rows.length; j++) {
            int y0 = Math.max(rows[j] - radius, 0);
            int y1 = Math.min(rows[j] + radius, height - 1);
            for (int y = y0; y <= y1; y++) {
                Arrays.fill(rowSums, 0);
                for (int x = 0; x < width; x++) {
                    rowSums[x + 1] = rowSums[x] + elevation[y * width + x];
                }
                for (int i = 0; i < columns.length; i++) {
                    int x0 = Math.max(columns[i] - radius, 0);
                    int x1 = Math.min(columns[i] + radius, width - 1);
                    sums[j * columns.length + i] += rowSums[x1 + 1] - rowSums[x0];
                    counts[j * columns.length + i] += x1 - x0 + 1;
                }
            }
        }
        float[] means = new float[sums.length];
        for (int k = 0; k < means.length; k++) {
            means[k] = (float) (sums[k] / counts[k]);
        }
        return means;
    }

    public float[] vertices() {
        return vertices;
    }

    public int[] indices() {
        return indices;
    }

    public int vertexCount() {
        return vertices.length / FLOATS_PER_VERTEX;
    }

    public int indexCount() {
        return indices.length;
    }

    /** Os blocos, de oeste para leste e do sul para o norte; um bloco sem nenhum quadrado (no buraco) não entra. */
    public List<Tile> tiles() {
        return tiles;
    }
}
