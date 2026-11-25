package io.github.emanuxl19.pyrosim.core;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class StepMetricsTest {

    @Test
    void contaAsCelulasDeCadaEstado() {
        byte[] estado = {UNBURNED, UNBURNED, BURNING, BURNED, BURNED, BURNED, NON_BURNABLE};

        var m = StepMetrics.of(12, estado);

        assertThat(m).isEqualTo(new StepMetrics(12, 2, 1, 3, 1));
    }

    @Test
    void areaQueimadaSomaQueimandoEQueimadasEmHectares() {
        var m = new StepMetrics(3, 90, 4, 6, 0);

        // 10 células de 10 m x 10 m = 1.000 m² = 0,1 ha
        assertThat(m.burnedAreaHectares(10f)).isCloseTo(0.1, within(1e-9));
    }

    @Test
    void estaAtivaEnquantoAlgumaCelulaQueima() {
        assertThat(new StepMetrics(0, 5, 1, 0, 0).isActive()).isTrue();
        assertThat(new StepMetrics(9, 5, 0, 3, 0).isActive()).isFalse();
    }

    @Test
    void estadoDesconhecidoEhRecusado() {
        assertThatThrownBy(() -> StepMetrics.of(0, new byte[] {7})).isInstanceOf(IllegalArgumentException.class);
    }
}
