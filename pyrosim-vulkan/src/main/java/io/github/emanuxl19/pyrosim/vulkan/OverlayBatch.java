package io.github.emanuxl19.pyrosim.vulkan;

import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Lote de desenho 2D por cima do 3D, em pixels da tela com a origem no canto superior esquerdo: retângulos, linhas,
 * discos e texto, todos como triângulos que amostram o {@link FontAtlas}. Cada vértice tem posição (2), coordenada no
 * atlas (2) e cor RGBA (4). O lote é refeito a cada quadro.
 */
public final class OverlayBatch {

    public static final int FLOATS_PER_VERTEX = 8;

    private final FontAtlas font;
    private final float[] white;
    private final float[] circle;
    private float[] data = new float[6 * FLOATS_PER_VERTEX * 256];
    private int floats;

    public OverlayBatch(FontAtlas font) {
        this.font = font;
        this.white = font.whiteUv();
        this.circle = font.circleUv();
    }

    public FontAtlas font() {
        return font;
    }

    public void clear() {
        floats = 0;
    }

    public int vertexCount() {
        return floats / FLOATS_PER_VERTEX;
    }

    /** Cópia dos vértices do lote. */
    public float[] vertices() {
        return Arrays.copyOf(data, floats);
    }

    /** Escreve os vértices no buffer, a partir da posição atual dele, até {@code maxVertices}; devolve quantos. */
    int writeTo(FloatBuffer target, int maxVertices) {
        int count = Math.min(vertexCount(), maxVertices);
        target.put(data, 0, count * FLOATS_PER_VERTEX);
        return count;
    }

    /** Retângulo de cor sólida; cor em ARGB ({@code 0xAARRGGBB}). */
    public void rect(float x, float y, float w, float h, int argb) {
        quad(x, y, x + w, y + h, white[0], white[1], white[0], white[1], argb);
    }

    /** Contorno de retângulo com a espessura dada, por dentro. */
    public void frame(float x, float y, float w, float h, float thickness, int argb) {
        rect(x, y, w, thickness, argb);
        rect(x, y + h - thickness, w, thickness, argb);
        rect(x, y + thickness, thickness, h - 2 * thickness, argb);
        rect(x + w - thickness, y + thickness, thickness, h - 2 * thickness, argb);
    }

    /** Segmento de reta com a espessura dada, centrado na linha. */
    public void line(float x0, float y0, float x1, float y1, float thickness, int argb) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length == 0) {
            return;
        }
        float nx = -dy / length * thickness / 2;
        float ny = dx / length * thickness / 2;
        ensure(6);
        vertex(x0 - nx, y0 - ny, white[0], white[1], argb);
        vertex(x1 - nx, y1 - ny, white[0], white[1], argb);
        vertex(x1 + nx, y1 + ny, white[0], white[1], argb);
        vertex(x0 - nx, y0 - ny, white[0], white[1], argb);
        vertex(x1 + nx, y1 + ny, white[0], white[1], argb);
        vertex(x0 + nx, y0 + ny, white[0], white[1], argb);
    }

    /** Disco de borda suave com centro e raio em pixels. */
    public void circle(float cx, float cy, float radius, int argb) {
        quad(cx - radius, cy - radius, cx + radius, cy + radius, circle[0], circle[1], circle[2], circle[3], argb);
    }

    /**
     * Texto numa linha, com o topo da linha em {@code yTop}; a posição inicial é arredondada para o pixel, para as
     * letras ficarem nítidas. Devolve a largura em pixels.
     */
    public float text(float x, float yTop, String text, TextSize size, int argb) {
        float startX = Math.round(x);
        float pen = startX;
        float baseline = Math.round(yTop + font.ascent(size));
        for (int i = 0; i < text.length(); i++) {
            FontAtlas.Glyph g = font.glyph(text.charAt(i), size);
            if (g.width() > 0 && g.height() > 0) {
                float gx = pen + g.xOffset();
                float gy = baseline + g.yOffset();
                quad(gx, gy, gx + g.width(), gy + g.height(), g.u0(), g.v0(), g.u1(), g.v1(), argb);
            }
            pen += g.advance();
        }
        return pen - startX;
    }

    /** Texto com uma sombra escura um pixel abaixo e à direita, para ler sobre o terreno. */
    public float textWithShadow(float x, float yTop, String text, TextSize size, int argb) {
        int shadowAlpha = (argb >>> 24) * 3 / 4;
        text(x + 1, yTop + 1, text, size, shadowAlpha << 24);
        return text(x, yTop, text, size, argb);
    }

    private void quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int argb) {
        ensure(6);
        vertex(x0, y0, u0, v0, argb);
        vertex(x1, y0, u1, v0, argb);
        vertex(x1, y1, u1, v1, argb);
        vertex(x0, y0, u0, v0, argb);
        vertex(x1, y1, u1, v1, argb);
        vertex(x0, y1, u0, v1, argb);
    }

    private void ensure(int vertices) {
        int needed = floats + vertices * FLOATS_PER_VERTEX;
        if (needed > data.length) {
            data = Arrays.copyOf(data, Math.max(needed, data.length * 2));
        }
    }

    private void vertex(float x, float y, float u, float v, int argb) {
        data[floats++] = x;
        data[floats++] = y;
        data[floats++] = u;
        data[floats++] = v;
        data[floats++] = ((argb >> 16) & 0xFF) / 255f;
        data[floats++] = ((argb >> 8) & 0xFF) / 255f;
        data[floats++] = (argb & 0xFF) / 255f;
        data[floats++] = ((argb >>> 24) & 0xFF) / 255f;
    }
}
