package io.github.emanuxl19.pyrosim.vulkan;

import java.util.List;
import org.joml.FrustumIntersection;

/**
 * Quais blocos da malha ({@link TerrainMesh.Tile}) estão na vista da câmera: a caixa de cada um contra os seis planos
 * da pirâmide da vista (fase 32). A extração dos planos do JOML segue o recorte do OpenGL (profundidade de −1 a 1); com
 * a do Vulkan (de 0 a 1), o plano de perto fica um pouco atrás do verdadeiro, e o teste erra só para o lado de desenhar
 * a mais.
 */
public final class TileCulling {

    private TileCulling() {
    }

    /**
     * @param heightScale o exagero vertical do quadro em relação ao da malha (o shader multiplica a altura por ele)
     */
    public static boolean visible(FrustumIntersection frustum, TerrainMesh.Tile tile, float heightScale) {
        float low = tile.minY() * heightScale;
        float high = tile.maxY() * heightScale;
        return frustum.testAab(tile.minX(), Math.min(low, high), tile.minZ(), tile.maxX(), Math.max(low, high),
                tile.maxZ());
    }

    /**
     * Os trechos de índices a desenhar: os blocos na vista, com os que se seguem nos índices juntos num trecho só (um
     * desenho em vez de vários); sem {@code culling}, todos os blocos. Escreve em {@code runs} os pares (primeiro índice,
     * quantos índices), que precisa de lugar para {@code 2 × tiles.size()} números, e devolve quantos trechos saíram.
     */
    public static int visibleRuns(FrustumIntersection frustum, List<TerrainMesh.Tile> tiles, float heightScale,
                                  boolean culling, int[] runs) {
        int count = 0;
        int runFirst = -1;
        int runEnd = -1;
        for (TerrainMesh.Tile tile : tiles) {
            if (culling && !visible(frustum, tile, heightScale)) {
                continue;
            }
            if (tile.firstIndex() != runEnd) {
                if (runFirst >= 0) {
                    runs[2 * count] = runFirst;
                    runs[2 * count + 1] = runEnd - runFirst;
                    count++;
                }
                runFirst = tile.firstIndex();
            }
            runEnd = tile.firstIndex() + tile.indexCount();
        }
        if (runFirst >= 0) {
            runs[2 * count] = runFirst;
            runs[2 * count + 1] = runEnd - runFirst;
            count++;
        }
        return count;
    }
}
