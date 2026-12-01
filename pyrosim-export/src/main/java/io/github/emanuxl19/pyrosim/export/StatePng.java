package io.github.emanuxl19.pyrosim.export;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Desenha o estado da simulação como PNG, um pixel por célula, com o norte para cima.
 * <p>
 * Vegetação e áreas queimadas recebem sombreamento de relevo com luz vinda do noroeste, para os morros
 * aparecerem; fogo e água ficam com a cor pura.
 */
public final class StatePng {

    static final int BURNING_COLOR = 0xFF6F00;
    static final int BURNED_COLOR = 0x3A3A3A;
    static final int WATER_COLOR = 0x1E88E5;
    static final int FULL_FUEL_COLOR = 0x2E7D32;
    static final int NO_FUEL_COLOR = 0xC8B88A;

    // ganho do sombreamento por unidade de declividade, e limites para não estourar nem apagar a cor
    private static final double SHADE_GAIN = 1.5;
    private static final double MIN_SHADE = 0.45;
    private static final double MAX_SHADE = 1.45;

    private StatePng() {
    }

    public static void write(Landscape landscape, byte[] state, Path file) throws IOException {
        BufferedImage image = render(landscape, state);
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (!ImageIO.write(image, "png", file.toFile())) {
            throw new IOException("nenhum escritor de PNG disponível");
        }
    }

    /** Mesma imagem do {@link #write}, para quem quiser desenhar por cima antes de gravar. */
    public static BufferedImage render(Landscape landscape, byte[] state) {
        int width = landscape.width();
        int height = landscape.height();
        if (state.length != landscape.cellCount()) {
            throw new IllegalArgumentException(
                    "estado com " + state.length + " células para uma grade de " + landscape.cellCount());
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int color = switch (state[i]) {
                    case CellState.BURNING -> BURNING_COLOR;
                    case CellState.NON_BURNABLE -> WATER_COLOR;
                    case CellState.BURNED -> shade(BURNED_COLOR, hillshade(landscape, x, y));
                    default -> shade(lerp(NO_FUEL_COLOR, FULL_FUEL_COLOR, landscape.fuel(i)), hillshade(landscape, x, y));
                };
                image.setRGB(x, height - 1 - y, color);
            }
        }
        return image;
    }

    /**
     * Fator de brilho pela inclinação: encostas voltadas para o noroeste (subindo para leste ou para o sul)
     * ficam mais claras. Terreno plano dá exatamente 1.
     */
    private static double hillshade(Landscape landscape, int x, int y) {
        int width = landscape.width();
        int height = landscape.height();
        int west = Math.max(x - 1, 0);
        int east = Math.min(x + 1, width - 1);
        int south = Math.max(y - 1, 0);
        int north = Math.min(y + 1, height - 1);
        double cell = landscape.cellSizeMeters();
        double dzdx = east == west ? 0
                : (landscape.elevation(y * width + east) - landscape.elevation(y * width + west)) / ((east - west) * cell);
        double dzdy = north == south ? 0
                : (landscape.elevation(north * width + x) - landscape.elevation(south * width + x))
                / ((north - south) * cell);
        double shade = 1 + SHADE_GAIN * (dzdx - dzdy) / Math.sqrt(2);
        return Math.clamp(shade, MIN_SHADE, MAX_SHADE);
    }

    private static int lerp(int from, int to, float t) {
        int r = (int) Math.round(channel(from, 16) + (channel(to, 16) - channel(from, 16)) * (double) t);
        int g = (int) Math.round(channel(from, 8) + (channel(to, 8) - channel(from, 8)) * (double) t);
        int b = (int) Math.round(channel(from, 0) + (channel(to, 0) - channel(from, 0)) * (double) t);
        return (r << 16) | (g << 8) | b;
    }

    private static int shade(int color, double factor) {
        int r = (int) Math.min(255, Math.round(channel(color, 16) * factor));
        int g = (int) Math.min(255, Math.round(channel(color, 8) * factor));
        int b = (int) Math.min(255, Math.round(channel(color, 0) * factor));
        return (r << 16) | (g << 8) | b;
    }

    private static int channel(int color, int shift) {
        return (color >> shift) & 0xFF;
    }
}
