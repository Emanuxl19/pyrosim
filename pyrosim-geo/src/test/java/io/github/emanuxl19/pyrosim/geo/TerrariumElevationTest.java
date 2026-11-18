package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TerrariumElevationTest {

    private static final int ZOOM = 13;

    // origem local da rampa, perto da área testada: o terrarium só codifica de −32768 a +32767 m
    private static final double ORIGEM_X = Math.floor(WebMercator.pixelX(-59.9, ZOOM));
    private static final double ORIGEM_Y = Math.floor(WebMercator.pixelY(-3.3, ZOOM));

    /** Rampa em pixels, a partir da origem local; o bilinear reproduz uma função linear exatamente. */
    private static double rampa(double globalX, double globalY) {
        return 0.25 * (globalX - ORIGEM_X) + 0.5 * (globalY - ORIGEM_Y) + 50;
    }

    private static final class TilesSinteticos implements TileSource {
        final Map<String, Integer> pedidos = new HashMap<>();

        @Override
        public BufferedImage tile(int zoom, int tileX, int tileY) {
            pedidos.merge(tileX + "/" + tileY, 1, Integer::sum);
            var img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 256; y++) {
                for (int x = 0; x < 256; x++) {
                    // o valor de um pixel vale no centro dele
                    img.setRGB(x, y, encode(rampa(tileX * 256 + x + 0.5, tileY * 256 + y + 0.5)));
                }
            }
            return img;
        }
    }

    static int encode(double elevation) {
        double v = elevation + 32768;
        int r = (int) Math.floor(v / 256);
        int g = (int) Math.floor(v) - r * 256;
        int b = (int) Math.round((v - Math.floor(v)) * 256);
        return (r << 16) | (g << 8) | Math.min(b, 255);
    }

    @Test
    void decodificaAsTresCores() {
        assertThat(TerrariumElevation.decode(0x800000)).isEqualTo(0.0);
        assertThat(TerrariumElevation.decode(0x80_64_80)).isEqualTo(100.5);
        assertThat(TerrariumElevation.decode(0x7F_FF_00)).isEqualTo(-1.0);
    }

    @Test
    void interpolaEntreOsCentrosDosPixels() {
        var relevo = new TerrariumElevation(new TilesSinteticos(), ZOOM);
        double lat = -3.387;
        double lon = -59.848;

        double esperado = rampa(WebMercator.pixelX(lon, ZOOM), WebMercator.pixelY(lat, ZOOM));
        assertThat(relevo.elevationAt(lat, lon)).isCloseTo(esperado, within(0.01));
    }

    @Test
    void continuaIgualAoCruzarABordaEntreTiles() {
        var relevo = new TerrariumElevation(new TilesSinteticos(), ZOOM);
        // longitude exata da borda entre dois tiles, e um pouco para cada lado
        int tileX = (int) (WebMercator.pixelX(-59.848, ZOOM) / 256);
        double borda = (tileX + 1) * 256.0 / WebMercator.worldSize(ZOOM) * 360 - 180;

        for (double dLon : new double[] {-1e-5, 0, 1e-5}) {
            double lon = borda + dLon;
            double esperado = rampa(WebMercator.pixelX(lon, ZOOM), WebMercator.pixelY(-3.387, ZOOM));
            assertThat(relevo.elevationAt(-3.387, lon)).isCloseTo(esperado, within(0.01));
        }
    }

    @Test
    void cadaTileEPedidoUmaVezSo() {
        var tiles = new TilesSinteticos();
        var relevo = new TerrariumElevation(tiles, ZOOM);

        for (int i = 0; i < 100; i++) {
            relevo.elevationAt(-3.387 + i * 1e-5, -59.848);
        }

        assertThat(tiles.pedidos.values()).allSatisfy(n -> assertThat(n).isEqualTo(1));
    }
}
