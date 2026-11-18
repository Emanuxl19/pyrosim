package io.github.emanuxl19.pyrosim.cpu;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import org.junit.jupiter.api.Test;

class CpuFireEngineScenarioTest {

    private static final SpreadParameters CERTEZA = new SpreadParameters(1f, 1f, 0f, 0f, 1f);
    private static final SpreadParameters REALISTA = new SpreadParameters(0.7f, 1f, 0.15f, 3.5f, 0.7071f);

    @Test
    void fogoNaoAtravessaUmaFaixaDeAgua() {
        var terreno = Landscape.flat(9, 9, 10f, 1f, 0f);
        for (int y = 0; y < 9; y++) {
            terreno.setBarrier(4, y);
        }
        var motor = new CpuFireEngine(terreno, Weather.calm(), CERTEZA, 1L);
        motor.ignite(1, 4);

        rodarAteApagar(motor);

        for (int y = 0; y < 9; y++) {
            for (int x = 0; x < 9; x++) {
                byte esperado = x < 4 ? BURNED : x == 4 ? NON_BURNABLE : UNBURNED;
                assertThat(motor.stateAt(x, y)).as("célula (%d, %d)", x, y).isEqualTo(esperado);
            }
        }
    }

    @Test
    void fogoPassaPorUmaBrechaNaBarreira() {
        var terreno = Landscape.flat(9, 9, 10f, 1f, 0f);
        for (int y = 0; y < 8; y++) {
            terreno.setBarrier(4, y); // a célula (4, 8), no topo, fica livre
        }
        var motor = new CpuFireEngine(terreno, Weather.calm(), CERTEZA, 1L);
        motor.ignite(1, 4);

        rodarAteApagar(motor);

        assertThat(motor.stateAt(4, 8)).isEqualTo(BURNED);
        assertThat(motor.stateAt(8, 0)).isEqualTo(BURNED);
        assertThat(contar(motor.snapshot(), UNBURNED)).isZero();
    }

    @Test
    void fogoQueComecaNumCantoQueimaAGradeInteiraSemSairDela() {
        int[][] cantos = {{0, 0}, {4, 0}, {0, 4}, {4, 4}};
        for (int[] canto : cantos) {
            var motor = new CpuFireEngine(Landscape.flat(5, 5, 10f, 1f, 0f), Weather.calm(), CERTEZA, 1L);
            motor.ignite(canto[0], canto[1]);

            rodarAteApagar(motor);

            // o canto oposto está no anel 4: queima no passo 4 e apaga no 5
            assertThat(motor.stepCount()).as("canto (%d, %d)", canto[0], canto[1]).isEqualTo(5);
            assertThat(contar(motor.snapshot(), BURNED)).isEqualTo(25);
        }
    }

    @Test
    void mesmaSementeDaExatamenteOMesmoIncendio() {
        var terreno = morros(64);
        var a = new CpuFireEngine(terreno, new Weather(3f, 1f), REALISTA, 42L);
        var b = new CpuFireEngine(terreno, new Weather(3f, 1f), REALISTA, 42L);
        a.ignite(32, 32);
        b.ignite(32, 32);

        for (int passo = 1; passo <= 40; passo++) {
            a.step();
            b.step();
            assertThat(b.snapshot()).as("passo %d", passo).containsExactly(a.snapshot());
        }
        // o incêndio precisa ter crescido, senão a comparação seria trivial
        assertThat(contar(a.snapshot(), BURNED)).isGreaterThan(300);
    }

    @Test
    void sementesDiferentesDaoIncendiosDiferentes() {
        var terreno = morros(64);
        var a = new CpuFireEngine(terreno, new Weather(3f, 1f), REALISTA, 42L);
        var b = new CpuFireEngine(terreno, new Weather(3f, 1f), REALISTA, 43L);
        a.ignite(32, 32);
        b.ignite(32, 32);

        for (int passo = 0; passo < 40; passo++) {
            a.step();
            b.step();
        }

        assertThat(b.snapshot()).isNotEqualTo(a.snapshot());
    }

    @Test
    void resetComAMesmaIgnicaoRepeteOIncendio() {
        var motor = new CpuFireEngine(morros(64), new Weather(3f, 1f), REALISTA, 7L);
        motor.ignite(32, 32);
        for (int passo = 0; passo < 40; passo++) {
            motor.step();
        }
        byte[] primeiro = motor.snapshot();

        motor.reset();
        motor.ignite(32, 32);
        for (int passo = 0; passo < 40; passo++) {
            motor.step();
        }

        assertThat(motor.snapshot()).containsExactly(primeiro);
    }

    @Test
    void ventoParaLesteEmpurraOFogoParaLeste() {
        var params = new SpreadParameters(0.5f, 1f, 0.15f, 0f, 0.7071f);
        var motor = new CpuFireEngine(Landscape.flat(61, 61, 10f, 1f, 0f), new Weather(6f, 0f), params, 3L);
        motor.ignite(30, 30);

        for (int passo = 0; passo < 25; passo++) {
            motor.step();
        }

        int leste = 0;
        int oeste = 0;
        for (int y = 0; y < 61; y++) {
            for (int x = 0; x < 61; x++) {
                if (motor.stateAt(x, y) != UNBURNED) {
                    if (x > 30) {
                        leste++;
                    } else if (x < 30) {
                        oeste++;
                    }
                }
            }
        }
        assertThat(leste).isGreaterThan(2 * oeste);
    }

    /** Terreno ondulado: elevação de até ±40 m, combustível 0,8 e umidade 0,2. */
    private static Landscape morros(int lado) {
        var terreno = Landscape.flat(lado, lado, 10f, 0.8f, 0.2f);
        for (int y = 0; y < lado; y++) {
            for (int x = 0; x < lado; x++) {
                terreno.setElevation(x, y, (float) (20 * Math.sin(x / 7.0) + 20 * Math.cos(y / 9.0)));
            }
        }
        return terreno;
    }

    private static void rodarAteApagar(FireSimulation motor) {
        for (int limite = 0; limite < 1_000 && contar(motor.snapshot(), BURNING) > 0; limite++) {
            motor.step();
        }
    }

    private static int contar(byte[] estado, byte valor) {
        int total = 0;
        for (byte s : estado) {
            if (s == valor) {
                total++;
            }
        }
        return total;
    }
}
