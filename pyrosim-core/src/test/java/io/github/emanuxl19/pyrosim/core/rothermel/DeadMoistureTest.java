package io.github.emanuxl19.pyrosim.core.rothermel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import org.junit.jupiter.api.Test;

class DeadMoistureTest {

    @Test
    void umaHoraEAUmidadeDeEquilibrioDaTardeEAsOutrasSomamUmEDoisPontos() {
        // tarde de 35 °C e 40% de umidade, típica do auge da seca em Careiro
        double emc = FuelMoistureModel.equilibriumMoisturePercent(35, 40);

        DeadMoisture m = DeadMoisture.afternoon(35, 40, 0);

        assertThat(m.oneHour()).isCloseTo(emc / 100, within(1e-12));
        assertThat(m.tenHour()).isCloseTo((emc + 1) / 100, within(1e-12));
        assertThat(m.hundredHour()).isCloseTo((emc + 2) / 100, within(1e-12));
        assertThat(m.oneHour()).as("uns 7%").isBetween(0.06, 0.09);
    }

    @Test
    void diaDeChuvaDeixaOMortoEncharcado() {
        // a partir do limite de chuva, o morto fica a 35%, acima da umidade de extinção de todos os modelos usados
        DeadMoisture seco = DeadMoisture.afternoon(35, 40, DeadMoisture.SOAKING_RAIN_MM - 0.1);
        DeadMoisture molhado = DeadMoisture.afternoon(35, 40, DeadMoisture.SOAKING_RAIN_MM);

        assertThat(seco.oneHour()).isLessThan(0.1);
        assertThat(molhado.oneHour()).isEqualTo(DeadMoisture.SOAKED);
        assertThat(molhado.hundredHour()).isEqualTo(DeadMoisture.SOAKED);
        assertThat(DeadMoisture.SOAKED).isGreaterThanOrEqualTo(0.30);
    }
}
