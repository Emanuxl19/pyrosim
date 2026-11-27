package io.github.emanuxl19.pyrosim.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class FuelMoistureModelTest {

    @Test
    void umidadeDeEquilibrioDeSimardNasTresFaixas() {
        // fórmulas de Simard (1968) com a temperatura em °F: 35 °C = 95 °F, 30 °C = 86 °F
        assertThat(FuelMoistureModel.equilibriumMoisturePercent(35, 5))
                .isCloseTo(0.03229 + 0.281073 * 5 - 0.000578 * 5 * 95, within(1e-9));
        assertThat(FuelMoistureModel.equilibriumMoisturePercent(35, 30))
                .isCloseTo(2.22749 + 0.160107 * 30 - 0.01478 * 95, within(1e-9));
        assertThat(FuelMoistureModel.equilibriumMoisturePercent(30, 70))
                .isCloseTo(21.0606 + 0.005565 * 70 * 70 - 0.00035 * 70 * 86 - 0.483199 * 70, within(1e-9));
    }

    @Test
    void arMaisSecoDaCombustivelMaisSeco() {
        assertThat(FuelMoistureModel.equilibriumMoisturePercent(35, 30))
                .isLessThan(FuelMoistureModel.equilibriumMoisturePercent(35, 45))
                .isLessThan(FuelMoistureModel.equilibriumMoisturePercent(30, 70));
    }

    @Test
    void diaDeReferenciaDaFator1EDiaSecoDaMenos() {
        double referencia = FuelMoistureModel.equilibriumMoisturePercent(33, 50);
        var modelo = new FuelMoistureModel(referencia, 5.0, 2.0);

        float[] fatores = modelo.dailyFactors(new double[] {33, 35}, new double[] {50, 30}, new double[] {0, 0});

        assertThat(fatores[0]).isCloseTo(1f, within(1e-6f));
        assertThat(fatores[1]).isLessThan(1f);
    }

    @Test
    void chuvaEfetivaDescontaOQueACopaIntercepta() {
        // os primeiros 0,5 mm do dia ficam na copa (FFMC); o resto chega ao combustível
        double[] efetiva = FuelMoistureModel.effectiveRain(new double[] {0, 0.3, 0.5, 2.0, 12}, 0.5);

        assertThat(efetiva).containsExactly(new double[] {0, 0, 0, 1.5, 11.5}, within(1e-12));
    }

    @Test
    void secaAcumuladaSecaOCombustivelEEscalaInfinitaNaoMudaNada() {
        double[] t = {33, 33, 33};
        double[] rh = {45, 45, 45};
        double[] chuva = {0, 0, 0};
        double[] deficit = {0, 100, 300};
        float[] semSeca = new FuelMoistureModel(8.1, 5, 2).dailyFactors(t, rh, chuva);

        float[] infinita = new FuelMoistureModel(8.1, 5, 2, Double.POSITIVE_INFINITY).dailyFactors(t, rh, chuva, deficit);
        float[] comSeca = new FuelMoistureModel(8.1, 5, 2, 200).dailyFactors(t, rh, chuva, deficit);

        assertThat(infinita).containsExactly(semSeca);
        // fator vezes exp(-déficit / 200): 1, exp(-0,5), exp(-1,5)
        assertThat(comSeca[0]).isEqualTo(semSeca[0]);
        assertThat((double) comSeca[1]).isCloseTo(semSeca[1] * Math.exp(-0.5), within(1e-6));
        assertThat((double) comSeca[2]).isCloseTo(semSeca[2] * Math.exp(-1.5), within(1e-6));
    }

    @Test
    void fatorDeAreaEhAMediaDosFatoresDeCadaPonto() {
        var modelo = new FuelMoistureModel(8.1, 5, 2);
        double[][] t = {{33, 33, 33}, {30, 31, 34}};
        double[][] rh = {{45, 45, 45}, {60, 40, 35}};
        // chuva só no segundo ponto, no segundo dia: ele molha e seca com atraso, o primeiro não
        double[][] chuva = {{0, 0, 0}, {0, 12, 0}};
        float[] a = modelo.dailyFactors(t[0], rh[0], chuva[0]);
        float[] b = modelo.dailyFactors(t[1], rh[1], chuva[1]);

        float[] area = modelo.meanDailyFactors(t, rh, chuva);

        for (int d = 0; d < 3; d++) {
            assertThat((double) area[d]).isCloseTo((a[d] + b[d]) / 2.0, within(1e-6));
        }
        assertThat(area[1]).isGreaterThan(a[1]);
    }

    @Test
    void chuvaMolhaNaHoraESecarLevaDias() {
        double referencia = FuelMoistureModel.equilibriumMoisturePercent(35, 30);
        var modelo = new FuelMoistureModel(referencia, 5.0, 2.0);

        // seco, chuva de 10 mm, e três dias secos depois
        float[] f = modelo.dailyFactors(new double[] {35, 35, 35, 35, 35}, new double[] {30, 30, 30, 30, 30},
                new double[] {0, 10, 0, 0, 0});

        assertThat(f[0]).isCloseTo(1f, within(1e-6f));
        // 10 mm com escala de 5 mm: fator 1 + 10/5 = 3 no mesmo dia
        assertThat(f[1]).isCloseTo(3f, within(1e-5f));
        // depois seca com atraso de 2 dias: 1 + (3 − 1)·e^(−1/2), e assim por diante
        assertThat(f[2]).isCloseTo((float) (1 + 2 * Math.exp(-0.5)), within(1e-5f));
        assertThat(f[3]).isCloseTo((float) (1 + 2 * Math.exp(-1.0)), within(1e-5f));
        assertThat(f[4]).isLessThan(f[3]).isGreaterThan(1f);
    }
}
