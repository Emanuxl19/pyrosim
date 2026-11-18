package io.github.emanuxl19.pyrosim.geo;

import java.awt.image.BufferedImage;

/** Cores oficiais das classes do ESA WorldCover, para desenhar o mapa de cobertura com o norte para cima. */
public final class WorldCoverPalette {

    private WorldCoverPalette() {
    }

    public static int color(int landCoverClass) {
        return switch (landCoverClass) {
            case 10 -> 0x006400;  // floresta
            case 20 -> 0xFFBB22;  // arbusto
            case 30 -> 0xFFFF4C;  // campo e pasto
            case 40 -> 0xF096FF;  // agricultura
            case 50 -> 0xFA0000;  // área urbana
            case 60 -> 0xB4B4B4;  // solo exposto
            case 70 -> 0xF0F0F0;  // neve e gelo
            case 80 -> 0x0064C8;  // água
            case 90 -> 0x0096A0;  // área alagável herbácea
            case 95 -> 0x00CF75;  // mangue
            case 100 -> 0xFAE6A0; // musgo e líquen
            default -> 0x000000;  // sem dado
        };
    }

    public static BufferedImage render(GeoGrid grid, byte[] classes) {
        BufferedImage image = new BufferedImage(grid.width(), grid.height(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                image.setRGB(x, grid.height() - 1 - y, color(classes[y * grid.width() + x] & 0xFF));
            }
        }
        return image;
    }
}
