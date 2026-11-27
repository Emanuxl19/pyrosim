package io.github.emanuxl19.pyrosim.vulkan;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Projeta pontos do mundo na tela com a matriz da câmera de um quadro, calculada uma vez. Com milhares de marcadores
 * por quadro, refazer a matriz e alocar vetores a cada ponto custava mais que desenhar (fase 18).
 */
public final class ScreenProjector {

    private final Matrix4f viewProjection;
    private final int width;
    private final int height;
    private final Vector4f scratch = new Vector4f();

    ScreenProjector(Matrix4f viewProjection, int width, int height) {
        this.viewProjection = viewProjection;
        this.width = width;
        this.height = height;
    }

    /**
     * Escreve em {@code out} a posição na tela, em pixels com a origem no canto superior esquerdo.
     *
     * @return {@code false} se o ponto estiver atrás da câmera (e {@code out} fica como estava)
     */
    public boolean project(float x, float y, float z, float[] out) {
        viewProjection.transform(scratch.set(x, y, z, 1f));
        if (scratch.w <= 1e-6f) {
            return false;
        }
        out[0] = (scratch.x / scratch.w + 1) / 2 * width;
        out[1] = (scratch.y / scratch.w + 1) / 2 * height;
        return true;
    }
}
