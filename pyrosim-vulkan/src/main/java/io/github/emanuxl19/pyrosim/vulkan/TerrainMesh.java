package io.github.emanuxl19.pyrosim.vulkan;

import io.github.emanuxl19.pyrosim.core.Landscape;

/**
 * Malha do terreno: um vértice por célula e dois triângulos por quadrado entre quatro células vizinhas.
 * <p>
 * Mundo em metros, com o centro do mapa na origem: x para leste, y para cima e o norte em −z. Cada vértice tem
 * posição (3), normal (3), a célula (x, y) que ele representa e o combustível dela. O shader usa a célula
 * interpolada para buscar o estado da célula mais próxima, então cada célula aparece com borda nítida.
 */
public final class TerrainMesh {

    public static final int FLOATS_PER_VERTEX = 9;

    private final float[] vertices;
    private final int[] indices;

    private TerrainMesh(float[] vertices, int[] indices) {
        this.vertices = vertices;
        this.indices = indices;
    }

    /** @param verticalExaggeration multiplica as elevações, para o relevo aparecer num mapa de quilômetros */
    public static TerrainMesh build(Landscape landscape, float verticalExaggeration) {
        int width = landscape.width();
        int height = landscape.height();
        float cell = landscape.cellSizeMeters();
        float[] elevation = landscape.elevation();
        float[] fuel = landscape.fuel();
        float halfWidth = (width - 1) / 2f;
        float halfHeight = (height - 1) / 2f;

        float[] vertices = new float[width * height * FLOATS_PER_VERTEX];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int o = i * FLOATS_PER_VERTEX;
                vertices[o] = (x - halfWidth) * cell;
                vertices[o + 1] = elevation[i] * verticalExaggeration;
                vertices[o + 2] = -(y - halfHeight) * cell;

                // inclinação por diferença central (na borda, para o lado que existe), em metros por metro
                int west = Math.max(x - 1, 0);
                int east = Math.min(x + 1, width - 1);
                int south = Math.max(y - 1, 0);
                int north = Math.min(y + 1, height - 1);
                float dEast = east == west ? 0f
                        : (elevation[y * width + east] - elevation[y * width + west]) * verticalExaggeration
                                / ((east - west) * cell);
                float dNorth = north == south ? 0f
                        : (elevation[north * width + x] - elevation[south * width + x]) * verticalExaggeration
                                / ((north - south) * cell);
                // superfície y = f(x, z) com z = −norte: normal (−∂f/∂x, 1, −∂f/∂z) = (−dEast, 1, dNorth)
                float nx = 0f - dEast;
                float length = (float) Math.sqrt(nx * nx + 1f + dNorth * dNorth);
                vertices[o + 3] = nx / length;
                vertices[o + 4] = 1f / length;
                vertices[o + 5] = dNorth / length;

                vertices[o + 6] = x;
                vertices[o + 7] = y;
                vertices[o + 8] = fuel[i];
            }
        }

        int[] indices = new int[(width - 1) * (height - 1) * 6];
        int k = 0;
        for (int y = 0; y < height - 1; y++) {
            for (int x = 0; x < width - 1; x++) {
                int a = y * width + x;
                int b = a + 1;
                int c = a + width;
                int d = c + 1;
                indices[k++] = a;
                indices[k++] = b;
                indices[k++] = c;
                indices[k++] = b;
                indices[k++] = d;
                indices[k++] = c;
            }
        }
        return new TerrainMesh(vertices, indices);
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
}
