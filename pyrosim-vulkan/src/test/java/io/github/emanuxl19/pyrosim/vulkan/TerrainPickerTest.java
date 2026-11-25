package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Landscape;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class TerrainPickerTest {

    private static final float ASPECTO = 16f / 9f;

    @Test
    void cliqueNoCentroDaTelaAcertaACelulaDoAlvo() {
        var terreno = Landscape.flat(101, 101, 10f, 1f, 0f);
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 800f, 25f, 50f);

        var celula = TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0f, 0f);

        assertThat(celula).hasValueSatisfying(c -> {
            assertThat(c.x()).isEqualTo(50);
            assertThat(c.y()).isEqualTo(50);
        });
    }

    @Test
    void cliqueMaisAcimaNaTelaAcertaUmaCelulaMaisAoNorte() {
        var terreno = Landscape.flat(101, 101, 10f, 1f, 0f);
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 800f, 0f, 50f);

        var centro = TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0f, 0f).orElseThrow();
        var acima = TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0f, -0.3f).orElseThrow();
        var direita = TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0.3f, 0f).orElseThrow();

        assertThat(acima.y()).isGreaterThan(centro.y());
        assertThat(direita.x()).isGreaterThan(centro.x());
    }

    @Test
    void acertaOTopoDeUmMorroEmVezDoChaoAtrasDele() {
        var terreno = Landscape.flat(101, 101, 10f, 1f, 0f);
        // planalto de 200 m entre as células 45 e 55
        for (int y = 45; y <= 55; y++) {
            for (int x = 45; x <= 55; x++) {
                terreno.setElevation(x, y, 200f);
            }
        }
        var camera = new OrbitCamera(new Vector3f(0, 200, 0), 900f, 0f, 35f);

        var celula = TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0f, 0f).orElseThrow();

        assertThat(celula.x()).isBetween(45, 55);
        assertThat(celula.y()).isBetween(45, 55);
    }

    @Test
    void cliqueNoCeuNaoAcertaNada() {
        var terreno = Landscape.flat(21, 21, 10f, 1f, 0f);
        var camera = new OrbitCamera(new Vector3f(0, 0, 0), 300f, 0f, 10f);

        // topo da tela com a câmera quase rasante: o raio passa por cima do mapa
        assertThat(TerrainPicker.pick(terreno, 1f, camera.viewProjection(ASPECTO), 0f, -0.99f)).isEmpty();
    }
}
