package io.github.emanuxl19.pyrosim.vulkan;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.Optional;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Descobre qual célula está sob um ponto da tela: lança um raio da câmera e caminha por ele até passar abaixo do
 * relevo, depois refina por bisseção. Funciona com morros na frente de vales, porque para no primeiro encontro.
 */
public final class TerrainPicker {

    public record Cell(int x, int y) {
    }

    private static final int BISECTION_STEPS = 24;

    private TerrainPicker() {
    }

    /**
     * @param ndcX de −1 (esquerda) a 1 (direita)
     * @param ndcY de −1 (topo) a 1 (base), como no Vulkan
     */
    public static Optional<Cell> pick(Landscape landscape, float verticalExaggeration, Matrix4f viewProjection,
                                      float ndcX, float ndcY) {
        Matrix4f inverse = new Matrix4f(viewProjection).invert();
        Vector3f near = inverse.transformProject(ndcX, ndcY, 0f, new Vector3f());
        Vector3f far = inverse.transformProject(ndcX, ndcY, 1f, new Vector3f());
        Vector3f direction = far.sub(near, new Vector3f());
        float length = direction.length();
        direction.normalize();

        float step = landscape.cellSizeMeters() * 0.5f;
        Vector3f point = new Vector3f();
        for (float t = step; t <= length; t += step) {
            near.fma(t, direction, point);
            if (below(landscape, verticalExaggeration, point)) {
                float above = t - step;
                float under = t;
                for (int i = 0; i < BISECTION_STEPS; i++) {
                    float middle = (above + under) / 2f;
                    near.fma(middle, direction, point);
                    if (below(landscape, verticalExaggeration, point)) {
                        under = middle;
                    } else {
                        above = middle;
                    }
                }
                near.fma(under, direction, point);
                return Optional.of(toCell(landscape, point));
            }
        }
        return Optional.empty();
    }

    private static boolean below(Landscape landscape, float exaggeration, Vector3f point) {
        float terrain = heightAt(landscape, exaggeration, point.x, point.z);
        return !Float.isNaN(terrain) && point.y <= terrain;
    }

    /** Altura do relevo no ponto (x, z) do mundo, interpolada entre as quatro células em volta; NaN fora do mapa. */
    static float heightAt(Landscape landscape, float exaggeration, float worldX, float worldZ) {
        int width = landscape.width();
        int height = landscape.height();
        float gx = worldX / landscape.cellSizeMeters() + (width - 1) / 2f;
        float gy = -worldZ / landscape.cellSizeMeters() + (height - 1) / 2f;
        if (gx < 0 || gy < 0 || gx > width - 1 || gy > height - 1) {
            return Float.NaN;
        }
        int x0 = Math.min((int) gx, width - 2 < 0 ? 0 : width - 2);
        int y0 = Math.min((int) gy, height - 2 < 0 ? 0 : height - 2);
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        float fx = gx - x0;
        float fy = gy - y0;
        float south = landscape.elevation(y0 * width + x0) * (1 - fx) + landscape.elevation(y0 * width + x1) * fx;
        float north = landscape.elevation(y1 * width + x0) * (1 - fx) + landscape.elevation(y1 * width + x1) * fx;
        return (south * (1 - fy) + north * fy) * exaggeration;
    }

    private static Cell toCell(Landscape landscape, Vector3f point) {
        int x = Math.round(point.x / landscape.cellSizeMeters() + (landscape.width() - 1) / 2f);
        int y = Math.round(-point.z / landscape.cellSizeMeters() + (landscape.height() - 1) / 2f);
        return new Cell(Math.clamp(x, 0, landscape.width() - 1), Math.clamp(y, 0, landscape.height() - 1));
    }
}
