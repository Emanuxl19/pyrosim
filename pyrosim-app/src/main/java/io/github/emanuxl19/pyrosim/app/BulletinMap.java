package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * O mapa do boletim: o quadrado de 2.000 km em volta de Manaus, com o norte para cima, o fundo (a cobertura do
 * WorldCover, ou uma cor só), o véu de fumaça prevista com a opacidade e a cor da janela da fase 27, os focos e as
 * cidades de referência.
 */
final class BulletinMap {

    /** Lado do mapa, em pixels. */
    static final int SIZE = 500;
    /** A cor do véu, a mesma do sombreador do terreno ({@code terrain.frag}). */
    static final Color SMOKE = new Color(168, 161, 148);
    static final Color FIRE = new Color(229, 57, 53);
    /** O véu escuro sobre o fundo. */
    static final Color DIM = new Color(0, 0, 0, 100);

    /** Capitais e cidades grandes dentro do quadrado, para se achar no mapa (posições aproximadas). */
    static final List<MapPlaces.Place> CITIES = List.of(
            new MapPlaces.Place("Boa Vista", 2.82, -60.67, MapPlaces.Kind.CITY),
            new MapPlaces.Place("Porto Velho", -8.76, -63.90, MapPlaces.Kind.CITY),
            new MapPlaces.Place("Rio Branco", -9.97, -67.81, MapPlaces.Kind.CITY),
            new MapPlaces.Place("Santarém", -2.44, -54.71, MapPlaces.Kind.CITY),
            new MapPlaces.Place("Altamira", -3.20, -52.21, MapPlaces.Kind.CITY));

    private BulletinMap() {
    }

    /** O mapa de um campo do modelo na grade {@code smoke}, sobre {@code background} esticado no quadro. */
    static BufferedImage render(BufferedImage background, GeoGrid smoke, float[] field, List<FireDetection> fires) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(background, 0, 0, SIZE, SIZE, null);
        // o fundo escurece um pouco para o véu claro aparecer sobre a floresta (como no mapa da FarMapRun)
        g.setColor(DIM);
        g.fillRect(0, 0, SIZE, SIZE);
        byte[] veil = SmokeVeil.encode(field);
        double west = smoke.west();
        double north = smoke.north();
        double dLon = (smoke.east() - west) / SIZE;
        double dLat = (north - smoke.south()) / SIZE;
        for (int py = 0; py < SIZE; py++) {
            double lat = north - (py + 0.5) * dLat;
            for (int px = 0; px < SIZE; px++) {
                double a = opacityAt(smoke, veil, lat, west + (px + 0.5) * dLon);
                if (a > 0) {
                    image.setRGB(px, py, mix(new Color(image.getRGB(px, py)), SMOKE, a).getRGB());
                }
            }
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(FIRE);
        for (FireDetection f : fires) {
            g.fillRect(x(smoke, f.longitude()) - 1, y(smoke, f.latitude()) - 1, 3, 3);
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (MapPlaces.Place p : CITIES) {
            mark(g, smoke, p, 3);
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        mark(g, smoke, MapPlaces.MANAUS, 5);
        g.dispose();
        return image;
    }

    /** Um ponto branco com borda escura e o nome ao lado, com sombra para ler sobre qualquer fundo. */
    private static void mark(Graphics2D g, GeoGrid smoke, MapPlaces.Place p, int radius) {
        int x = x(smoke, p.longitude());
        int y = y(smoke, p.latitude());
        g.setColor(new Color(20, 20, 20));
        g.setStroke(new BasicStroke(2f));
        g.drawOval(x - radius, y - radius, 2 * radius, 2 * radius);
        g.setColor(Color.WHITE);
        g.fillOval(x - radius, y - radius, 2 * radius, 2 * radius);
        int textWidth = g.getFontMetrics().stringWidth(p.name());
        // perto da borda da direita, o nome vai do outro lado do ponto
        int tx = x + radius + 4 + textWidth < SIZE - 2 ? x + radius + 4 : x - radius - 4 - textWidth;
        int ty = y - radius - 2;
        g.setColor(new Color(0, 0, 0, 170));
        g.drawString(p.name(), tx + 1, ty + 1);
        g.setColor(Color.WHITE);
        g.drawString(p.name(), tx, ty);
    }

    /** A coluna do pixel de uma longitude. */
    static int x(GeoGrid smoke, double longitude) {
        return (int) Math.floor((longitude - smoke.west()) / (smoke.east() - smoke.west()) * SIZE);
    }

    /** A linha do pixel de uma latitude (o norte em cima). */
    static int y(GeoGrid smoke, double latitude) {
        return (int) Math.floor((smoke.north() - latitude) / (smoke.north() - smoke.south()) * SIZE);
    }

    /** A opacidade do véu num ponto, de 0 a 1: bilinear entre os centros das células, como o sombreador. */
    static double opacityAt(GeoGrid smoke, byte[] veil, double latitude, double longitude) {
        double x = (longitude - smoke.longitudeOf(0)) / (smoke.longitudeOf(1) - smoke.longitudeOf(0));
        double y = (latitude - smoke.latitudeOf(0)) / (smoke.latitudeOf(1) - smoke.latitudeOf(0));
        int width = smoke.width();
        int height = smoke.height();
        if (x < -0.5 || y < -0.5 || x > width - 0.5 || y > height - 0.5) {
            return 0;
        }
        x = Math.clamp(x, 0, width - 1);
        y = Math.clamp(y, 0, height - 1);
        int x0 = (int) x;
        int y0 = (int) y;
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        double fx = x - x0;
        double fy = y - y0;
        double south = (veil[y0 * width + x0] & 0xFF) * (1 - fx) + (veil[y0 * width + x1] & 0xFF) * fx;
        double northRow = (veil[y1 * width + x0] & 0xFF) * (1 - fx) + (veil[y1 * width + x1] & 0xFF) * fx;
        return (south * (1 - fy) + northRow * fy) / 255;
    }

    private static Color mix(Color under, Color over, double a) {
        return new Color((int) Math.round(under.getRed() * (1 - a) + over.getRed() * a),
                (int) Math.round(under.getGreen() * (1 - a) + over.getGreen() * a),
                (int) Math.round(under.getBlue() * (1 - a) + over.getBlue() * a));
    }

    /** O mapa em PNG. */
    static byte[] png(BufferedImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, "png", out)) {
                throw new IllegalStateException("nenhum escritor de PNG disponível");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
