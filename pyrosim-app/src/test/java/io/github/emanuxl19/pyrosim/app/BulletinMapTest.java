package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class BulletinMapTest {

    private static final GeoGrid GRADE = SmokeRun.mapGrid();
    private static final Color FUNDO = new Color(40, 90, 60);

    private static BufferedImage fundo() {
        BufferedImage b = new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                b.setRGB(x, y, FUNDO.getRGB());
            }
        }
        return b;
    }

    private static float[] campo(float valor) {
        float[] f = new float[GRADE.width() * GRADE.height()];
        Arrays.fill(f, valor);
        return f;
    }

    private static FireDetection foco(double lat, double lon) {
        return new FireDetection(lat, lon, LocalDateTime.of(2026, 11, 26, 17, 0), "NPP-375", "X", null, null, null,
                FireDetection.BRAZIL);
    }

    /** O pixel no canto de cima, à esquerda, longe de Manaus e dos lugares marcados. */
    private static Color canto(BufferedImage mapa) {
        return new Color(mapa.getRGB(10, 10));
    }

    /** A cor depois do véu escuro do mapa ({@link BulletinMap#DIM}). */
    private static Color escurecido(Color c) {
        double k = 1 - BulletinMap.DIM.getAlpha() / 255.0;
        return new Color((int) Math.round(c.getRed() * k), (int) Math.round(c.getGreen() * k),
                (int) Math.round(c.getBlue() * k));
    }

    private static Color misturado(Color baixo, Color cima, double a) {
        return new Color((int) Math.round(baixo.getRed() * (1 - a) + cima.getRed() * a),
                (int) Math.round(baixo.getGreen() * (1 - a) + cima.getGreen() * a),
                (int) Math.round(baixo.getBlue() * (1 - a) + cima.getBlue() * a));
    }

    /** As duas cores a 1 de distância por canal (o arredondamento da composição). */
    private static void perto(Color c, Color esperado) {
        assertThat(c.getRed()).isCloseTo(esperado.getRed(), within(1));
        assertThat(c.getGreen()).isCloseTo(esperado.getGreen(), within(1));
        assertThat(c.getBlue()).isCloseTo(esperado.getBlue(), within(1));
    }

    @Test
    void aFumacaPintaOVeuComAOpacidadeDaFase27() {
        float modelo = 20;
        double a = SmokeVeil.opacity(SmokeVeil.micrograms(modelo)) / 255.0;

        BufferedImage mapa = BulletinMap.render(fundo(), GRADE, campo(modelo), List.of());

        assertThat(a).isBetween(0.3, 0.85);
        perto(canto(mapa), misturado(escurecido(FUNDO), BulletinMap.SMOKE, a));
    }

    @Test
    void semFumacaFicaOFundoEsticadoNoQuadroUmPoucoMaisEscuro() {
        BufferedImage mapa = BulletinMap.render(fundo(), GRADE, campo(0), List.of());

        assertThat(mapa.getWidth()).isEqualTo(BulletinMap.SIZE);
        assertThat(mapa.getHeight()).isEqualTo(BulletinMap.SIZE);
        perto(canto(mapa), escurecido(FUNDO));
        assertThat(canto(mapa)).isNotEqualTo(FUNDO);
    }

    @Test
    void aFumacaSegueACelulaComONortePraCima() {
        // fumaça só na metade norte da grade (as linhas de y maior)
        float[] f = new float[GRADE.width() * GRADE.height()];
        for (int y = GRADE.height() / 2 + 2; y < GRADE.height(); y++) {
            Arrays.fill(f, y * GRADE.width(), (y + 1) * GRADE.width(), 20f);
        }

        BufferedImage mapa = BulletinMap.render(fundo(), GRADE, f, List.of());

        Color sul = new Color(mapa.getRGB(10, BulletinMap.SIZE - 10));
        perto(sul, escurecido(FUNDO));
        assertThat(new Color(mapa.getRGB(10, 10)).getRed()).as("em cima, o norte, com fumaça")
                .isGreaterThan(sul.getRed() + 20);
    }

    @Test
    void osFocosEManausFicamMarcados() {
        // um foco 500 km a leste de Manaus, na mesma latitude
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude() + 500_000 / GRADE.metersPerDegreeLongitude();

        BufferedImage mapa = BulletinMap.render(fundo(), GRADE, campo(0), List.of(foco(lat, lon)));

        assertThat(new Color(mapa.getRGB(BulletinMap.x(GRADE, lon), BulletinMap.y(GRADE, lat))))
                .isEqualTo(BulletinMap.FIRE);
        assertThat(new Color(mapa.getRGB(BulletinMap.x(GRADE, MapPlaces.MANAUS.longitude()),
                BulletinMap.y(GRADE, MapPlaces.MANAUS.latitude())))).isEqualTo(Color.WHITE);
        // Manaus fica no centro do quadro
        assertThat(BulletinMap.x(GRADE, MapPlaces.MANAUS.longitude())).isCloseTo(BulletinMap.SIZE / 2,
                within(3));
    }

    @Test
    void aOpacidadeEBilinearEntreOsCentrosComoNoSombreador() {
        // coluna 10 com 200 e coluna 11 com 100, em todas as linhas
        byte[] veu = new byte[GRADE.width() * GRADE.height()];
        for (int y = 0; y < GRADE.height(); y++) {
            veu[y * GRADE.width() + 10] = (byte) 200;
            veu[y * GRADE.width() + 11] = (byte) 100;
        }
        double lat = GRADE.latitudeOf(50);

        assertThat(BulletinMap.opacityAt(GRADE, veu, lat, GRADE.longitudeOf(10.5)))
                .as("no meio dos dois centros, a média").isCloseTo(150 / 255.0, within(1e-9));
        assertThat(BulletinMap.opacityAt(GRADE, veu, lat, GRADE.longitudeOf(10.25)))
                .isCloseTo(175 / 255.0, within(1e-9));
        assertThat(BulletinMap.opacityAt(GRADE, veu, lat, GRADE.longitudeOf(10)))
                .as("no centro, o valor da célula").isCloseTo(200 / 255.0, within(1e-9));
    }

    @Test
    void foraDaGradeAOpacidadeEZeroEMeiaCelulaParaDentroFicaAPrimeira() {
        byte[] veu = new byte[GRADE.width() * GRADE.height()];
        Arrays.fill(veu, (byte) 255);
        double lat = GRADE.latitudeOf(50);

        assertThat(BulletinMap.opacityAt(GRADE, veu, lat, GRADE.longitudeOf(-0.6))).isZero();
        assertThat(BulletinMap.opacityAt(GRADE, veu, lat, GRADE.longitudeOf(-0.4))).isEqualTo(1);
        assertThat(BulletinMap.opacityAt(GRADE, veu, GRADE.latitudeOf(GRADE.height() - 0.4), GRADE.longitudeOf(3)))
                .isZero();
    }

    @Test
    void oNomePertoDaBordaDaDireitaVaiDoOutroLadoDoPonto() {
        MapPlaces.Place altamira = BulletinMap.CITIES.stream().filter(p -> p.name().equals("Altamira")).findFirst()
                .orElseThrow();
        int x = BulletinMap.x(GRADE, altamira.longitude());
        int y = BulletinMap.y(GRADE, altamira.latitude());

        BufferedImage mapa = BulletinMap.render(fundo(), GRADE, campo(0), List.of());

        // o texto branco fica à esquerda do ponto, acima dele
        int brancos = 0;
        for (int py = y - 20; py < y - 3; py++) {
            for (int px = Math.max(0, x - 70); px < x - 6; px++) {
                brancos += new Color(mapa.getRGB(px, py)).equals(Color.WHITE) ? 1 : 0;
            }
        }
        assertThat(x).isGreaterThan(BulletinMap.SIZE - 40);
        assertThat(brancos).isGreaterThan(10);
    }

    @Test
    void oPngVoltaComOMesmoTamanho() throws IOException {
        byte[] png = BulletinMap.png(BulletinMap.render(fundo(), GRADE, campo(1), List.of()));

        BufferedImage lido = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(lido.getWidth()).isEqualTo(BulletinMap.SIZE);
    }
}
