package io.github.emanuxl19.pyrosim.vulkan;

/**
 * O push constant de uma camada do terreno, na ordem do bloco {@code Layer} do {@code terrain.frag}:
 * {@code grid} (largura, altura, opções, 0), {@code smokeMap} (ax, bx, ay, by: onde a célula cai na grade da fumaça)
 * e {@code smokeGrid} (largura e altura da grade da fumaça, 0, 0).
 */
public final class LayerConstants {

    /** Quantos floats: três vec4. */
    public static final int FLOATS = 12;
    /** Bit 4 das opções: a camada pinta o véu de fumaça. */
    public static final int SMOKE = 16;
    /** Bytes do buffer da fumaça: até 256 × 256 células. */
    public static final int SMOKE_CAPACITY = 256 * 256;

    private LayerConstants() {
    }

    /**
     * Os floats de uma camada.
     *
     * @param smokeTransform {ax, bx, ay, by}; {@code null} sem fumaça
     */
    public static float[] of(int width, int height, int options, float[] smokeTransform, int smokeWidth,
                             int smokeHeight) {
        if (smokeTransform != null && smokeTransform.length != 4) {
            throw new IllegalArgumentException("a transformação da fumaça tem 4 números: " + smokeTransform.length);
        }
        float[] c = new float[FLOATS];
        c[0] = width;
        c[1] = height;
        c[2] = options;
        if (smokeTransform != null) {
            System.arraycopy(smokeTransform, 0, c, 4, 4);
        }
        c[8] = smokeWidth;
        c[9] = smokeHeight;
        return c;
    }

    /** A grade da fumaça precisa de um byte por célula e de caber no buffer. */
    public static void checkSmoke(byte[] opacity, int width, int height) {
        if (width <= 0 || height <= 0 || opacity.length != width * height) {
            throw new IllegalArgumentException("a fumaça precisa de um byte por célula: " + opacity.length + " para "
                    + width + " x " + height);
        }
        if (opacity.length > SMOKE_CAPACITY) {
            throw new IllegalArgumentException("a grade da fumaça passa de " + SMOKE_CAPACITY + " células: " + width
                    + " x " + height);
        }
    }
}
