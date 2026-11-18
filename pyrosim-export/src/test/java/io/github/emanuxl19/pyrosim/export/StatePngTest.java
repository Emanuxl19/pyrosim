package io.github.emanuxl19.pyrosim.export;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StatePngTest {

    @TempDir
    Path pasta;

    @Test
    void geraUmPixelPorCelulaComONorteParaCima() throws IOException {
        // 3 x 2, plano, combustível 1: sem sombreamento, as cores saem exatas
        var terreno = Landscape.flat(3, 2, 10f, 1f, 0f);
        terreno.setBarrier(2, 0);
        byte[] estado = terreno.initialState();
        estado[terreno.index(0, 1)] = BURNING; // canto noroeste
        estado[terreno.index(1, 0)] = BURNED;

        Path arquivo = pasta.resolve("sub/estado.png");
        StatePng.write(terreno, estado, arquivo);
        BufferedImage img = ImageIO.read(arquivo.toFile());

        assertThat(img.getWidth()).isEqualTo(3);
        assertThat(img.getHeight()).isEqualTo(2);
        // linha 0 da imagem é a borda norte (y = 1)
        assertThat(rgb(img, 0, 0)).isEqualTo(StatePng.BURNING_COLOR);
        assertThat(rgb(img, 1, 0)).isEqualTo(StatePng.FULL_FUEL_COLOR);
        assertThat(rgb(img, 1, 1)).isEqualTo(StatePng.BURNED_COLOR);
        assertThat(rgb(img, 2, 1)).isEqualTo(StatePng.WATER_COLOR);
    }

    @Test
    void menosCombustivelDeixaAVegetacaoMaisClara() {
        var terreno = Landscape.flat(2, 1, 10f, 1f, 0f);
        terreno.setFuel(1, 0, 0f);

        BufferedImage img = StatePng.render(terreno, terreno.initialState());

        assertThat(rgb(img, 1, 0)).isEqualTo(StatePng.NO_FUEL_COLOR);
        assertThat(rgb(img, 0, 0)).isEqualTo(StatePng.FULL_FUEL_COLOR);
    }

    @Test
    void encostaVoltadaParaNoroesteFicaMaisClaraQueAVoltadaParaSudeste() {
        // morro no meio: a encosta oeste olha para a luz (noroeste), a leste fica na sombra
        var terreno = Landscape.flat(5, 1, 10f, 1f, 0f);
        float[] perfil = {0f, 5f, 10f, 5f, 0f};
        for (int x = 0; x < 5; x++) {
            terreno.setElevation(x, 0, perfil[x]);
        }

        BufferedImage img = StatePng.render(terreno, terreno.initialState());

        assertThat(verde(img, 1, 0)).isGreaterThan(verde(img, 3, 0));
    }

    @Test
    void estadoDeTamanhoErradoEhRecusado() {
        var terreno = Landscape.flat(3, 3, 10f, 1f, 0f);

        assertThatThrownBy(() -> StatePng.render(terreno, new byte[4])).isInstanceOf(IllegalArgumentException.class);
    }

    private static int rgb(BufferedImage img, int x, int y) {
        return img.getRGB(x, y) & 0xFFFFFF;
    }

    private static int verde(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) >> 8) & 0xFF;
    }
}
