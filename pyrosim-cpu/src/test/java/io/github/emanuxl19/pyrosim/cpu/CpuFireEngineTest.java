package io.github.emanuxl19.pyrosim.cpu;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.Test;

class CpuFireEngineTest {

    // p0 1, sem vento, sem declive e sem desconto na diagonal: com combustível 1 e umidade 0, p = 1 em todo vizinho
    private static final SpreadParameters CERTEZA = new SpreadParameters(1f, 1f, 0f, 0f, 1f);
    private static final long SEMENTE = 2026L;

    private static FireSimulation motor(Landscape terreno) {
        return new CpuFireEngine(terreno, Weather.calm(), CERTEZA, SEMENTE);
    }

    @Test
    void comecaNoPassoZeroComTudoIntactoEBarreirasMarcadas() {
        var terreno = Landscape.flat(5, 5, 10f, 1f, 0f);
        terreno.setBarrier(0, 0);

        var motor = motor(terreno);

        assertThat(motor.stepCount()).isZero();
        assertThat(motor.stateAt(0, 0)).isEqualTo(NON_BURNABLE);
        assertThat(motor.stateAt(2, 2)).isEqualTo(UNBURNED);
        assertThat(motor.snapshot()).containsExactly(terreno.initialState());
    }

    @Test
    void igniteAcendeUmaCelulaIntacta() {
        var motor = motor(Landscape.flat(5, 5, 10f, 1f, 0f));

        assertThat(motor.ignite(2, 2)).isTrue();
        assertThat(motor.stateAt(2, 2)).isEqualTo(BURNING);
    }

    @Test
    void igniteNaoMexeEmBarreiraNemEmCelulaQueJaQueima() {
        var terreno = Landscape.flat(5, 5, 10f, 1f, 0f);
        terreno.setBarrier(0, 0);
        var motor = motor(terreno);
        motor.ignite(2, 2);

        assertThat(motor.ignite(0, 0)).isFalse();
        assertThat(motor.ignite(2, 2)).isFalse();
        assertThat(motor.stateAt(0, 0)).isEqualTo(NON_BURNABLE);
        assertThat(motor.stateAt(2, 2)).isEqualTo(BURNING);
    }

    @Test
    void igniteForaDaGradeLancaExcecao() {
        var motor = motor(Landscape.flat(5, 5, 10f, 1f, 0f));

        assertThatThrownBy(() -> motor.ignite(5, 0)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void celulaQueimandoViraQueimadaNoPassoSeguinte() {
        var motor = motor(Landscape.flat(1, 1, 10f, 1f, 0f));
        motor.ignite(0, 0);

        motor.step();

        assertThat(motor.stateAt(0, 0)).isEqualTo(BURNED);
    }

    @Test
    void semCombustivelAoRedorOFogoMorreNoPrimeiroPasso() {
        var motor = motor(Landscape.flat(3, 3, 10f, 0f, 0f));
        motor.ignite(1, 1);

        motor.step();

        byte[] esperado = new byte[9];
        esperado[4] = BURNED;
        assertThat(motor.snapshot()).containsExactly(esperado);
    }

    /**
     * Com p = 1 o fogo avança exatamente um anel por passo. Se o motor escrevesse no mesmo buffer que lê,
     * células acesas neste passo acenderiam as seguintes ainda no mesmo passo, e a frente pularia anéis.
     */
    @Test
    void comChanceUmOFogoAndaExatamenteUmAnelPorPasso() {
        var motor = motor(Landscape.flat(7, 7, 10f, 1f, 0f));
        motor.ignite(3, 3);

        for (int passo = 1; passo <= 3; passo++) {
            motor.step();

            for (int y = 0; y < 7; y++) {
                for (int x = 0; x < 7; x++) {
                    int anel = Math.max(Math.abs(x - 3), Math.abs(y - 3));
                    byte esperado = anel < passo ? BURNED : anel == passo ? BURNING : UNBURNED;
                    assertThat(motor.stateAt(x, y))
                            .as("passo %d, célula (%d, %d) no anel %d", passo, x, y, anel)
                            .isEqualTo(esperado);
                }
            }
        }
    }

    @Test
    void cadaPassoSomaUmNoContador() {
        var motor = motor(Landscape.flat(3, 3, 10f, 1f, 0f));

        motor.step();
        motor.step();

        assertThat(motor.stepCount()).isEqualTo(2);
    }

    @Test
    void semFogoOPassoNaoMudaNenhumaCelula() {
        var terreno = Landscape.flat(4, 4, 10f, 1f, 0f);
        terreno.setBarrier(1, 1);
        var motor = motor(terreno);

        motor.step();

        assertThat(motor.snapshot()).containsExactly(terreno.initialState());
    }

    @Test
    void resetVoltaAoEstadoInicialEAoPassoZero() {
        var terreno = Landscape.flat(5, 5, 10f, 1f, 0f);
        terreno.setBarrier(4, 4);
        var motor = motor(terreno);
        motor.ignite(2, 2);
        motor.step();
        motor.step();

        motor.reset();

        assertThat(motor.stepCount()).isZero();
        assertThat(motor.snapshot()).containsExactly(terreno.initialState());
        assertThat(motor.ignite(2, 2)).isTrue();
    }

    @Test
    void snapshotEhUmaCopia() {
        var motor = motor(Landscape.flat(3, 3, 10f, 1f, 0f));

        motor.snapshot()[4] = BURNING;

        assertThat(motor.stateAt(1, 1)).isEqualTo(UNBURNED);
    }
}
