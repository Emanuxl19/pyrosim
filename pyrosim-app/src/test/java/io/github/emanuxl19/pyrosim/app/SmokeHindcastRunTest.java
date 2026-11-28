package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SmokeHindcastRunTest {

    private static final double NA = Double.NaN;

    /** Um mês de 3 dias: medido 20, 40, 30; o agora 0,5, 1,5, 1,0; e galhos iguais em todas as variantes. */
    private static SmokeHindcastRun.Month mes() {
        double[][] galhos = {{1.5, 1.0, NA}, {1.0, NA, NA}, {NA, NA, NA}};
        double[][][] porVariante = new double[SmokeForecast.Variant.values().length][][];
        Arrays.fill(porVariante, galhos);
        return new SmokeHindcastRun.Month(new double[] {20, 40, 30}, new double[] {0.5, 1.5, 1.0}, porVariante);
    }

    @Test
    void aTabelaTemAsBasesAsVariantesEAHibridaNaOrdem() {
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes()), 25, 1);

        assertThat(linhas).extracting(SmokeHindcastRun.Row::name).containsExactly("persistencia (medido no dia D)",
                "climatologia (media dos sensores, 2023-2025)",
                "agora (o modelo com os focos e o vento reais, fase 23)",
                SmokeForecast.Variant.FORECAST.label, SmokeForecast.Variant.NO_NEW_FIRES.label,
                SmokeForecast.Variant.ANALYSIS_100M.label, SmokeForecast.Variant.PERFECT_WIND.label,
                "hibrida (medido no dia D + mudanca prevista)");
    }

    @Test
    void cadaLinhaSabeQualPrevisaoEla() {
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes()), 25, 1);

        assertThat(linhas).extracting(SmokeHindcastRun.Row::predictor).containsExactly(
                ForecastErrors.Predictor.PERSISTENCE, ForecastErrors.Predictor.CLIMATOLOGY,
                ForecastErrors.Predictor.NOWCAST, ForecastErrors.Predictor.FORECAST_100M,
                ForecastErrors.Predictor.NO_NEW_FIRES, ForecastErrors.Predictor.ANALYSIS_100M,
                ForecastErrors.Predictor.ANALYSIS_925, ForecastErrors.Predictor.HYBRID);
    }

    @Test
    void osErrosDoTesteSaemComAAntecedencia() {
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes()), 25, 2);

        List<ForecastErrors.Row> erros = SmokeHindcastRun.errors(linhas, 2);

        assertThat(erros).hasSize(linhas.size());
        assertThat(erros.get(3)).isEqualTo(ForecastErrors.Row.of(2, ForecastErrors.Predictor.FORECAST_100M,
                linhas.get(3).scores()));
    }

    @Test
    void cadaLinhaComparaComOMedidoDosDiasComPrevisao() {
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes()), 25, 1);

        // persistência com 1 dia: dias 1 e 2 previstos 20 e 40 contra 40 e 30
        SmokeSkill.Scores persistencia = linhas.get(0).scores();
        assertThat(persistencia.days()).isEqualTo(2);
        assertThat(persistencia.rmse()).isCloseTo(Math.sqrt((400 + 100) / 2.0), within(1e-9));
        // climatologia: 25 nos mesmos 2 dias das previsões (o dia 0 não tem previsão com 1 dia), medido 40 e 30
        assertThat(linhas.get(1).scores().days()).isEqualTo(2);
        assertThat(linhas.get(1).scores().bias()).isCloseTo(25 - 35, within(1e-9));
        // a previsão: dia 1 vem do galho de D = 0 (1,5), dia 2 do galho de D = 1 (1,0)
        SmokeSkill.Scores previsao = linhas.get(3).scores();
        double dia1 = SmokeVeil.pm25(1.5);
        double dia2 = SmokeVeil.pm25(1.0);
        assertThat(previsao.rmse()).isCloseTo(Math.sqrt((Math.pow(dia1 - 40, 2) + Math.pow(dia2 - 30, 2)) / 2),
                within(1e-9));
        // a híbrida do dia 1: 20 + 15,04 × (1,5 − 0,5)
        SmokeSkill.Scores hibrida = linhas.get(7).scores();
        double h1 = 20 + SmokeVeil.SENSOR_SCALE * (1.5 - 0.5);
        double h2 = 40 + SmokeVeil.SENSOR_SCALE * (1.0 - 1.5);
        assertThat(hibrida.rmse()).isCloseTo(Math.sqrt((Math.pow(h1 - 40, 2) + Math.pow(h2 - 30, 2)) / 2),
                within(1e-9));
    }

    @Test
    void comDoisDiasDeAntecedenciaSoODia2TemPrevisao() {
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes()), 25, 2);

        assertThat(linhas.get(0).scores().days()).isEqualTo(1);
        assertThat(linhas.get(3).scores().days()).isEqualTo(1);
        assertThat(linhas.get(3).scores().bias()).isCloseTo(SmokeVeil.pm25(1.0) - 30, within(1e-9));
    }

    @Test
    void todasAsLinhasUsamOsMesmosDias() {
        // o "agora" e a climatologia existem nos 3 dias, mas as previsões com 1 dia só em 2: todas contam 2
        for (SmokeHindcastRun.Row linha : SmokeHindcastRun.evaluate(List.of(mes()), 25, 1)) {
            assertThat(linha.scores().days()).as(linha.name()).isEqualTo(2);
        }
        // um dia sem medição no dia D tira a persistência daquele dia, e com ela todas as linhas
        SmokeHindcastRun.Month buraco = new SmokeHindcastRun.Month(new double[] {NA, 40, 30}, mes().nowcast(),
                mes().forecast());
        for (SmokeHindcastRun.Row linha : SmokeHindcastRun.evaluate(List.of(buraco), 25, 1)) {
            assertThat(linha.scores().days()).as(linha.name()).isEqualTo(1);
        }
    }

    @Test
    void aPersistenciaNaoAtravessaOsMeses() {
        // dois meses de 3 dias: o 1º dia do 2º mês não é previsto pelo último do 1º
        List<SmokeHindcastRun.Row> linhas = SmokeHindcastRun.evaluate(List.of(mes(), mes()), 25, 1);

        assertThat(linhas.get(0).scores().days()).isEqualTo(4);
    }

    @Test
    void aMediaDosSensoresIgnoraOsDiasSemMedicao() {
        assertThat(SmokeHindcastRun.mean(List.of(new double[] {10, NA}, new double[] {20, 30}))).isEqualTo(20);
    }
}
