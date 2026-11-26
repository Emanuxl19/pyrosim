package io.github.emanuxl19.pyrosim.core;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Comportamento que todo motor tem de ter, seja de uma thread, paralelo ou de GPU. Cada motor estende esta classe
 * e só diz como se cria.
 */
public abstract class FireSimulationContract {

    // p0 1, sem vento, sem declive e sem desconto na diagonal: com combustível 1 e umidade 0, p = 1 em todo vizinho
    protected static final SpreadParameters CERTEZA = new SpreadParameters(1f, 1f, 0f, 0f, 1f);
    protected static final SpreadParameters REALISTA = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.3f);
    private static final long SEMENTE = 2026L;

    private final List<FireSimulation> criados = new ArrayList<>();

    protected abstract FireSimulation criar(Landscape terreno, Weather tempo, SpreadParameters params, long semente);

    /** Cria pelo motor da subclasse e guarda para fechar no fim do teste (o de GPU segura memória nativa). */
    protected final FireSimulation motor(Landscape terreno, Weather tempo, SpreadParameters params, long semente) {
        FireSimulation motor = criar(terreno, tempo, params, semente);
        criados.add(motor);
        return motor;
    }

    private FireSimulation motor(Landscape terreno) {
        return motor(terreno, Weather.calm(), CERTEZA, SEMENTE);
    }

    @AfterEach
    void fecharMotores() throws Exception {
        for (FireSimulation motor : criados) {
            if (motor instanceof AutoCloseable recurso) {
                recurso.close();
            }
        }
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

    @Test
    void restoreCarregaOEstadoEOContador() {
        var motor = motor(Landscape.flat(3, 2, 10f, 1f, 0f));
        byte[] salvo = {BURNED, BURNING, UNBURNED, UNBURNED, NON_BURNABLE, BURNED};

        motor.restore(salvo, 17);

        assertThat(motor.stepCount()).isEqualTo(17);
        assertThat(motor.snapshot()).containsExactly(salvo);
        assertThat(motor.stateAt(1, 0)).isEqualTo(BURNING);
    }

    @Test
    void restoreCopiaOArray() {
        var motor = motor(Landscape.flat(3, 1, 10f, 1f, 0f));
        byte[] salvo = {UNBURNED, BURNING, UNBURNED};

        motor.restore(salvo, 0);
        salvo[0] = BURNED;

        assertThat(motor.stateAt(0, 0)).isEqualTo(UNBURNED);
    }

    @Test
    void restoreRecusaEstadoDeTamanhoErrado() {
        var motor = motor(Landscape.flat(3, 3, 10f, 1f, 0f));

        assertThatThrownBy(() -> motor.restore(new byte[8], 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void snapshotIntoCopiaOMesmoEstadoNoArrayDadoSemGuardarReferencia() {
        var terreno = Landscape.flat(48, 48, 10f, 0.9f, 0.1f);
        terreno.setBarrier(0, 0);
        var motor = motor(terreno, new Weather(3f, 1f), REALISTA, 5L);
        motor.ignite(24, 24);
        for (int passo = 0; passo < 8; passo++) {
            motor.step();
        }
        byte[] reaproveitado = new byte[48 * 48];

        motor.snapshotInto(reaproveitado);
        assertThat(reaproveitado).containsExactly(motor.snapshot());

        // o array é do chamador: mexer nele não muda o motor, e o próximo passo não muda o array
        reaproveitado[24 * 48 + 24] = UNBURNED;
        assertThat(motor.stateAt(24, 24)).isNotEqualTo(UNBURNED);
        byte[] antes = reaproveitado.clone();
        motor.step();
        assertThat(reaproveitado).containsExactly(antes);
    }

    @Test
    void snapshotIntoRecusaArrayDeTamanhoErrado() {
        var motor = motor(Landscape.flat(3, 3, 10f, 1f, 0f));

        assertThatThrownBy(() -> motor.snapshotInto(new byte[8])).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void restaurarNoMeioDoIncendioContinuaExatamenteIgual() {
        var terreno = Landscape.flat(48, 48, 10f, 0.9f, 0.1f);
        var original = motor(terreno, new Weather(3f, 1f), REALISTA, 11L);
        original.ignite(24, 24);
        for (int passo = 0; passo < 15; passo++) {
            original.step();
        }
        var retomado = motor(terreno, new Weather(3f, 1f), REALISTA, 11L);

        retomado.restore(original.snapshot(), original.stepCount());
        for (int passo = 0; passo < 15; passo++) {
            original.step();
            retomado.step();
        }

        assertThat(retomado.stepCount()).isEqualTo(30);
        assertThat(retomado.snapshot()).containsExactly(original.snapshot());
    }

    @Test
    void trocarOTempoAntesDoPassoEhIgualACriarComEleDesdeOInicio() {
        var terreno = Landscape.flat(48, 48, 10f, 0.9f, 0.1f);
        var ventoLeste = new Weather(5f, 1f);
        var desdeOInicio = motor(terreno, ventoLeste, REALISTA, 21L);
        var trocado = motor(terreno, Weather.calm(), REALISTA, 21L);

        trocado.setWeather(ventoLeste);
        desdeOInicio.ignite(24, 24);
        trocado.ignite(24, 24);
        for (int passo = 0; passo < 20; passo++) {
            desdeOInicio.step();
            trocado.step();
        }

        assertThat(trocado.snapshot()).containsExactly(desdeOInicio.snapshot());
    }

    @Test
    void fatorDeUmidadeDoTempoMolhaOuSecaOCombustivelNoProximoPasso() {
        // combustível encharcado: com p0 1 e sem vento, só passa fogo se o fator de umidade secar as células
        var motor = motor(Landscape.flat(3, 1, 10f, 1f, 1f), Weather.calm(), CERTEZA, SEMENTE);
        motor.ignite(1, 0);

        motor.step();
        assertThat(motor.stateAt(0, 0)).isEqualTo(UNBURNED);

        motor.reset();
        motor.ignite(1, 0);
        motor.setWeather(new Weather(0f, 0f, 0f));
        motor.step();
        assertThat(motor.stateAt(0, 0)).isEqualTo(BURNING);
        assertThat(motor.stateAt(2, 0)).isEqualTo(BURNING);
    }
}
