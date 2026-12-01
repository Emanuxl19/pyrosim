package io.github.emanuxl19.pyrosim.geo;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BurnedAreaComparisonTest {

    // grade 4 x 2 de células de 30 m; cada pixel observado cobre 2 x 2 células
    private final GeoGrid grade = new GeoGrid(-3.387, -59.848, 4, 2, 30f);

    @TempDir
    Path pasta;

    private LandCoverRaster observado;

    /** Pixel oeste queimado, pixel leste não; com dois pixels de folga em volta, que o leitor exige. */
    @BeforeEach
    void gravarObservado() throws IOException {
        double grausX = 2 * 30 / grade.metersPerDegreeLongitude();
        double grausY = 2 * 30 / grade.metersPerDegreeLatitude();
        int[][] classes = new int[5][6];
        classes[2][2] = 1;
        Path tiff = GeoTiffs.write(pasta.resolve("aq.tif"), classes, grade.west() - 2 * grausX,
                grade.north() + 2 * grausY, grausX, grausY);
        observado = LandCoverRaster.read(tiff, grade.south(), grade.north(), grade.west(), grade.east());
    }

    /** Monta o estado a partir das duas linhas, a do norte (y = 1) e a do sul (y = 0). */
    private static byte[] estado(byte[] norte, byte[] sul) {
        byte[] estado = new byte[8];
        System.arraycopy(sul, 0, estado, 0, 4);
        System.arraycopy(norte, 0, estado, 4, 4);
        return estado;
    }

    @Test
    void comparaPorPixelComOLimiarDeFracaoQueimada() {
        // pixel oeste: 3 de 4 células queimaram; pixel leste: 1 de 4
        byte[] estado = estado(new byte[] {BURNED, BURNING, UNBURNED, BURNED},
                new byte[] {BURNED, UNBURNED, UNBURNED, UNBURNED});

        var metade = BurnedAreaComparison.compare(grade, estado, observado, 0.5);
        assertThat(metade.simulatedPixels()).isEqualTo(1);
        assertThat(metade.observedPixels()).isEqualTo(1);
        assertThat(metade.bothPixels()).isEqualTo(1);
        assertThat(metade.iou()).isEqualTo(1.0);

        var quarto = BurnedAreaComparison.compare(grade, estado, observado, 0.25);
        assertThat(quarto.simulatedPixels()).isEqualTo(2);
        assertThat(quarto.iou()).isCloseTo(0.5, within(1e-12));
        assertThat(quarto.precision()).isCloseTo(0.5, within(1e-12));
        assertThat(quarto.recall()).isEqualTo(1.0);
    }

    @Test
    void pixelAPixelDizOQueASimulacaoEOObservadoQueimaram() {
        byte[] estado = estado(new byte[] {BURNED, BURNING, UNBURNED, BURNED},
                new byte[] {BURNED, UNBURNED, UNBURNED, UNBURNED});

        var pixels = BurnedAreaComparison.pixels(grade, estado, observado, 0.5);

        // dois pixels em ordem crescente de índice no raster: o oeste, queimado nos dois, e o leste
        assertThat(pixels.ids()).hasSize(2);
        assertThat(pixels.ids()[0]).isLessThan(pixels.ids()[1]);
        assertThat(pixels.simulated()).containsExactly(true, false);
        assertThat(pixels.observed()).containsExactly(true, false);
        // com limiar de 25%, a célula queimada do pixel leste basta
        assertThat(BurnedAreaComparison.pixels(grade, estado, observado, 0.25).simulated()).containsExactly(true, true);
    }

    @Test
    void areaSimuladaContaCelulasEAObservadaContaAsCelulasDosPixelsQueimados() {
        byte[] estado = estado(new byte[] {BURNED, BURNING, UNBURNED, BURNED},
                new byte[] {BURNED, UNBURNED, UNBURNED, UNBURNED});

        var c = BurnedAreaComparison.compare(grade, estado, observado, 0.5);

        // 4 células queimadas de 900 m² = 0,36 ha; o pixel observado cobre 4 células = 0,36 ha
        assertThat(c.simulatedHectares()).isCloseTo(0.36, within(1e-9));
        assertThat(c.observedHectares()).isCloseTo(0.36, within(1e-9));
        assertThat(c.areaRatio()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void filtroDeCelulasComparaSoAParteEscolhidaDaGrade() {
        byte[] estado = estado(new byte[] {BURNED, BURNING, UNBURNED, BURNED},
                new byte[] {BURNED, UNBURNED, UNBURNED, UNBURNED});
        int largura = grade.width();

        var oeste = BurnedAreaComparison.compare(grade, estado, observado, 0.25, i -> i % largura < 2);
        assertThat(oeste.simulatedPixels()).isEqualTo(1);
        assertThat(oeste.observedPixels()).isEqualTo(1);
        assertThat(oeste.bothPixels()).isEqualTo(1);
        assertThat(oeste.simulatedHectares()).isCloseTo(0.27, within(1e-9));
        assertThat(oeste.observedHectares()).isCloseTo(0.36, within(1e-9));

        var leste = BurnedAreaComparison.compare(grade, estado, observado, 0.25, i -> i % largura >= 2);
        assertThat(leste.simulatedPixels()).isEqualTo(1);
        assertThat(leste.observedPixels()).isZero();
        assertThat(leste.bothPixels()).isZero();
        assertThat(leste.simulatedHectares()).isCloseTo(0.09, within(1e-9));
        assertThat(BurnedAreaComparison.pixels(grade, estado, observado, 0.25, i -> i % largura >= 2).ids())
                .hasSize(1);
    }

    @Test
    void semOAq1kmAComparacaoFalhaComMensagem() {
        byte[] estado = new byte[grade.width() * grade.height()];

        // na virada do mês, o AQ1km que ainda não saiu vira nulo (fase 35); a comparação diz isso, não um NPE solto
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> BurnedAreaComparison.compare(grade, estado, null, 0.5))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("AQ1km");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> BurnedAreaComparison.pixels(grade, estado, null, 0.5))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("AQ1km");
    }
}
