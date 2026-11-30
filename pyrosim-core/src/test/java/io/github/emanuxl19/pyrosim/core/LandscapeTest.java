package io.github.emanuxl19.pyrosim.core;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LandscapeTest {

    private final Landscape terreno = Landscape.flat(4, 3, 10f, 0.8f, 0.3f);

    @Test
    void terrenoPlanoPreencheCombustivelEUmidade() {
        assertThat(terreno.width()).isEqualTo(4);
        assertThat(terreno.height()).isEqualTo(3);
        assertThat(terreno.cellCount()).isEqualTo(12);
        assertThat(terreno.cellSizeMeters()).isEqualTo(10f);
        for (int i = 0; i < 12; i++) {
            assertThat(terreno.fuel(i)).isEqualTo(0.8f);
            assertThat(terreno.moisture(i)).isEqualTo(0.3f);
            assertThat(terreno.elevation(i)).isEqualTo(0f);
        }
    }

    @Test
    void leituraForaDaGradeLancaExcecao() {
        assertThatThrownBy(() -> terreno.fuel(-1)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> terreno.moisture(12)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> terreno.elevation(-1)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void asCamadasFicamForaDoHeapComAFolgaDoCabecalhoAntesDosDados() {
        terreno.setElevation(2, 1, 120f);
        terreno.setFuel(3, 2, 0.5f);
        terreno.setMoisture(0, 0, 0.9f);

        for (MemorySegment camada : java.util.List.of(terreno.elevationWithRoom(), terreno.fuelWithRoom(),
                terreno.moistureWithRoom())) {
            assertThat(camada.isNative()).isTrue();
            assertThat(camada.byteSize()).isEqualTo(Landscape.HEADER_ROOM + 4L * 12);
        }
        assertThat(terreno.elevationWithRoom().get(ValueLayout.JAVA_FLOAT, Landscape.HEADER_ROOM
                + 4L * terreno.index(2, 1))).isEqualTo(120f);
        assertThat(terreno.fuelWithRoom().get(ValueLayout.JAVA_FLOAT, Landscape.HEADER_ROOM
                + 4L * terreno.index(3, 2))).isEqualTo(0.5f);
        assertThat(terreno.moistureWithRoom().get(ValueLayout.JAVA_FLOAT, Landscape.HEADER_ROOM)).isEqualTo(0.9f);
        assertThat(terreno.fuelWithRoom().address() % 16).as("alinhada").isZero();
    }

    @Test
    void indiceEhPorLinhaComecandoNaBordaSul() {
        assertThat(terreno.index(0, 0)).isZero();
        assertThat(terreno.index(3, 0)).isEqualTo(3);
        assertThat(terreno.index(0, 1)).isEqualTo(4);
        assertThat(terreno.index(3, 2)).isEqualTo(11);
    }

    @Test
    void celulaForaDaGradeLancaExcecao() {
        assertThatThrownBy(() -> terreno.index(4, 0)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> terreno.index(0, 3)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> terreno.index(-1, 0)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void settersGravamNaCelulaCerta() {
        terreno.setElevation(2, 1, 120f);
        terreno.setFuel(2, 1, 0.5f);
        terreno.setMoisture(2, 1, 0.9f);

        int i = terreno.index(2, 1);
        assertThat(terreno.elevation(i)).isEqualTo(120f);
        assertThat(terreno.fuel(i)).isEqualTo(0.5f);
        assertThat(terreno.moisture(i)).isEqualTo(0.9f);
        assertThat(terreno.fuel(terreno.index(1, 1))).isEqualTo(0.8f);
    }

    @ParameterizedTest
    @ValueSource(floats = {-0.1f, 1.1f, Float.NaN})
    void combustivelEUmidadeForaDoIntervaloZeroAUmSaoRecusados(float valor) {
        assertThatThrownBy(() -> terreno.setFuel(0, 0, valor)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> terreno.setMoisture(0, 0, valor)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Landscape.flat(2, 2, 10f, valor, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Landscape.flat(2, 2, 10f, 0f, valor)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dimensoesInvalidasSaoRecusadas() {
        assertThatThrownBy(() -> Landscape.flat(0, 5, 10f, 1f, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Landscape.flat(5, -1, 10f, 1f, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Landscape.flat(5, 5, 0f, 1f, 0f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void estadoInicialMarcaBarreirasComoNaoInflamaveis() {
        var faixa = Landscape.flat(3, 1, 10f, 1f, 0f);
        faixa.setBarrier(1, 0);

        assertThat(faixa.initialState()).containsExactly(UNBURNED, NON_BURNABLE, UNBURNED);
    }

    @Test
    void estadoInicialEhUmaCopiaNovaACadaChamada() {
        byte[] primeiro = terreno.initialState();
        primeiro[0] = BURNING;

        assertThat(terreno.initialState()[0]).isEqualTo(UNBURNED);
    }

    @Test
    void comBarreirasDaUmaCopiaComAsBarreirasNovasEDeixaOOriginalComoEstava() {
        terreno.setBarrier(0, 0);
        terreno.setElevation(1, 1, 42f);
        boolean[] aceiro = new boolean[12];
        aceiro[terreno.index(2, 1)] = true;

        Landscape comAceiro = terreno.withBarriers(aceiro);

        assertThat(comAceiro.isBarrier(terreno.index(0, 0))).isTrue();
        assertThat(comAceiro.isBarrier(terreno.index(2, 1))).isTrue();
        assertThat(comAceiro.isBarrier(terreno.index(3, 1))).isFalse();
        assertThat(terreno.isBarrier(terreno.index(2, 1))).isFalse();
        assertThat(comAceiro.elevation(terreno.index(1, 1))).isEqualTo(42f);
        for (int i = 0; i < 12; i++) {
            assertThat(comAceiro.fuel(i)).isEqualTo(0.8f);
            assertThat(comAceiro.moisture(i)).isEqualTo(0.3f);
        }
        // a cópia não divide as camadas: mexer nela não mexe no original
        comAceiro.setFuel(3, 2, 0.1f);
        assertThat(terreno.fuel(terreno.index(3, 2))).isEqualTo(0.8f);
        assertThat(comAceiro.fuelWithRoom().address()).isNotEqualTo(terreno.fuelWithRoom().address());
    }

    @Test
    void barreirasComTamanhoErradoSaoRecusadas() {
        assertThatThrownBy(() -> terreno.withBarriers(new boolean[11])).isInstanceOf(IllegalArgumentException.class);
    }
}
