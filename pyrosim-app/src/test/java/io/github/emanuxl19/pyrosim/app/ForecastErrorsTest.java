package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.emanuxl19.pyrosim.app.ForecastErrors.Pick;
import io.github.emanuxl19.pyrosim.app.ForecastErrors.Predictor;
import io.github.emanuxl19.pyrosim.app.ForecastErrors.Row;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForecastErrorsTest {

    private static Row linha(int antecedencia, Predictor previsao, double erro) {
        return new Row(antecedencia, previsao, erro, 0, 0.5, 100, 30, 10, 5);
    }

    private static final List<Row> TESTE = List.of(
            new Row(1, Predictor.PERSISTENCE, 17.4, -1.0, 0.74, 114, 33, 22, 9),
            new Row(1, Predictor.FORECAST_100M, 18.7, -0.4, 0.65, 114, 33, 15, 11),
            new Row(1, Predictor.ANALYSIS_925, 20.1, -3.2, 0.6, 114, 33, 9, 4),
            new Row(1, Predictor.HYBRID, 17.5, 2.3, 0.77, 114, 33, 23, 13),
            new Row(2, Predictor.PERSISTENCE, 24.2, -1.4, 0.49, 110, 32, 17, 13),
            new Row(2, Predictor.FORECAST_100M, 18.8, 4.4, 0.69, 110, 32, 20, 19),
            new Row(2, Predictor.ANALYSIS_925, 21.6, -2.0, 0.6, 110, 32, 9, 5),
            new Row(2, Predictor.HYBRID, 25.5, 7.3, 0.64, 110, 32, 23, 20),
            new Row(2, Predictor.NO_NEW_FIRES, 10.0, 0, 0.9, 110, 32, 30, 0),
            new Row(2, Predictor.NOWCAST, 5.0, 0, 0.9, 110, 32, 30, 0));

    @Test
    void oErroDoModeloAoVivoEOMaiorEntreOsDoisVentosTestados() {
        // o vento previsto em 925/850 hPa não tem previsão antiga: fica o pior entre o previsto a 100 m e o analisado
        assertThat(ForecastErrors.error(TESTE, 1, Pick.MODEL)).isEqualTo(20.1);
        assertThat(ForecastErrors.error(TESTE, 2, Pick.MODEL)).isEqualTo(21.6);
        assertThat(ForecastErrors.error(List.of(linha(3, Predictor.FORECAST_100M, 30)), 3, Pick.MODEL))
                .as("com um só, ele").isEqualTo(30);
        assertThat(ForecastErrors.error(TESTE, 3, Pick.MODEL)).isNaN();
    }

    @Test
    void oErroDaPersistenciaEDaHibrida() {
        assertThat(ForecastErrors.error(TESTE, 1, Pick.PERSISTENCE)).isEqualTo(17.4);
        assertThat(ForecastErrors.error(TESTE, 2, Pick.HYBRID)).isEqualTo(25.5);
        assertThat(ForecastErrors.error(TESTE, 3, Pick.HYBRID)).isNaN();
    }

    @Test
    void oDestaqueEAPrevisaoDeMenorErroEntrePersistenciaModeloEHibrida() {
        assertThat(ForecastErrors.best(TESTE, 1)).isEqualTo(Pick.PERSISTENCE);
        // "sem focos novos" e o "agora" não entram na escolha, mesmo com erro menor
        assertThat(ForecastErrors.best(TESTE, 2)).isEqualTo(Pick.MODEL);
        assertThat(ForecastErrors.best(List.of(linha(1, Predictor.PERSISTENCE, 20),
                linha(1, Predictor.FORECAST_100M, 19), linha(1, Predictor.HYBRID, 18)), 1)).isEqualTo(Pick.HYBRID);
    }

    @Test
    void noEmpateFicaAPersistenciaESemErrosOModelo() {
        List<Row> empate = List.of(linha(3, Predictor.FORECAST_100M, 20), linha(3, Predictor.HYBRID, 20),
                linha(3, Predictor.PERSISTENCE, 20));

        assertThat(ForecastErrors.best(empate, 3)).isEqualTo(Pick.PERSISTENCE);
        assertThat(ForecastErrors.best(List.of(linha(3, Predictor.FORECAST_100M, 20), linha(3, Predictor.HYBRID, 20)),
                3)).as("modelo antes da híbrida").isEqualTo(Pick.MODEL);
        assertThat(ForecastErrors.best(List.of(), 1)).isEqualTo(Pick.MODEL);
    }

    @Test
    void oArquivoVoltaIgualAoQueFoiGravado(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("sub").resolve("erros.csv");

        ForecastErrors.write(arquivo, TESTE);

        assertThat(ForecastErrors.read(arquivo)).containsExactlyElementsOf(TESTE);
    }

    @Test
    void umArquivoEstragadoDizALinha(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("erros.csv");
        ForecastErrors.write(arquivo, TESTE.subList(0, 2));
        java.nio.file.Files.writeString(arquivo, "1,VENTO_VELHO,1,2,3,4,5,6,7\n",
                java.nio.file.StandardOpenOption.APPEND);

        assertThatThrownBy(() -> ForecastErrors.read(arquivo)).isInstanceOf(IOException.class)
                .hasMessageContaining("linha 4").hasMessageContaining("VENTO_VELHO");
    }

    @Test
    void semArquivoNaoHaErros(@TempDir Path pasta) throws IOException {
        assertThat(ForecastErrors.read(pasta.resolve("nao-existe.csv"))).isEmpty();
    }

    @Test
    void asMedidasDoTesteViramUmaLinha() {
        SmokeSkill.Scores s = new SmokeSkill.Scores(110, 18.8, 4.4, 0.69, 32, 20, 19);

        assertThat(Row.of(2, Predictor.FORECAST_100M, s))
                .isEqualTo(new Row(2, Predictor.FORECAST_100M, 18.8, 4.4, 0.69, 110, 32, 20, 19));
    }
}
