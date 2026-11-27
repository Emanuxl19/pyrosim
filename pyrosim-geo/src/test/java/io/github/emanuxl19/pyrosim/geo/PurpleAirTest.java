package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PurpleAirTest {

    @TempDir
    Path pasta;

    @Test
    void chaveVemDaVariavelDepoisDoArquivoENuncaAparecaNaMensagem() throws IOException {
        Path arquivo = pasta.resolve("purpleair.key");
        Files.writeString(arquivo, "  CHAVE-DO-ARQUIVO \n");

        assertThat(PurpleAir.key(Map.of("PURPLEAIR_API_KEY", "CHAVE-DA-VARIAVEL"), arquivo))
                .isEqualTo("CHAVE-DA-VARIAVEL");
        assertThat(PurpleAir.key(Map.of(), arquivo)).isEqualTo("CHAVE-DO-ARQUIVO");
        assertThatThrownBy(() -> PurpleAir.key(Map.of(), pasta.resolve("nao-existe.key")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("PURPLEAIR_API_KEY").hasMessageContaining("nao-existe.key");
        Files.writeString(arquivo, "   ");
        assertThatThrownBy(() -> PurpleAir.key(Map.of(), arquivo)).isInstanceOf(IOException.class)
                .hasMessageContaining("vazio");
    }

    @Test
    void leOsSensoresDaCaixaPelaOrdemDosCampos() {
        String json = """
                {"api_version":"V1.0","time_stamp":1764200000,"fields":["sensor_index","name","latitude","longitude"],\
                "data":[[219865,"SEMA_DCAM_38",-3.14,-58.44],[12345,"UEA_EducAIR_6",-3.09,-60.02]]}
                """;

        var sensores = PurpleAir.parseSensors(json);

        assertThat(sensores).extracting(PurpleAir.Sensor::index).containsExactly(219865, 12345);
        assertThat(sensores.get(1).name()).isEqualTo("UEA_EducAIR_6");
        assertThat(sensores.get(1).latitude()).isEqualTo(-3.09);
        assertThat(sensores.get(1).longitude()).isEqualTo(-60.02);
    }

    @Test
    void historicoDiarioViraPm25CorrigidoEDescartaCanaisQueDiscordam() {
        // 24/11 e 25/11 de 2026 (meia-noite UTC); no dia 26, os canais discordam (100 e 20); no 27, falta a umidade
        String json = """
                {"sensor_index":12345,"fields":["time_stamp","humidity","pm2.5_cf_1_a","pm2.5_cf_1_b"],\
                "data":[[1795478400,70.0,100.0,104.0],[1795564800,60.0,20.0,22.0],[1795651200,50.0,100.0,20.0],\
                [1795737600,null,10.0,10.0]]}
                """;

        Map<LocalDate, Double> dias = PurpleAir.parseDaily(json);

        assertThat(dias).containsOnlyKeys(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 25),
                LocalDate.of(2026, 11, 27));
        assertThat(dias.get(LocalDate.of(2026, 11, 24))).isCloseTo(PurpleAir.correct(102, 70), within(1e-9));
        assertThat(dias.get(LocalDate.of(2026, 11, 25))).isCloseTo(PurpleAir.correct(21, 60), within(1e-9));
        assertThat(dias.get(LocalDate.of(2026, 11, 27))).as("sem umidade, 50%")
                .isCloseTo(PurpleAir.correct(10, 50), within(1e-9));
    }

    @Test
    void correcaoDaEpaTemTresFaixas() {
        // Barkjohn et al. (2022), equações 1 a 3: linear com a umidade até 570, quadrática de 611 em diante
        assertThat(PurpleAir.correct(100, 50)).isCloseTo(100 * 0.524 - 0.0862 * 50 + 5.75, within(1e-9));
        assertThat(PurpleAir.correct(700, 50)).isCloseTo(700.0 * 700 * 4.21e-4 + 700 * 0.392 + 3.44, within(1e-9));
        double w = 0.0244 * 590 - 13.9;
        double linear = 590 * 0.524 - 0.0862 * 40 + 5.75;
        double quadratic = 590.0 * 590 * 4.21e-4 + 590 * 0.392 + 3.44;
        assertThat(PurpleAir.correct(590, 40)).isCloseTo(w * quadratic + (1 - w) * linear, within(1e-9));
        assertThat(PurpleAir.correct(0, 90)).as("nunca negativo").isZero();
    }

    @Test
    void canaisValemSeDiferemAte5OuMenosDe70PorCento() {
        assertThat(PurpleAir.agree(10, 14)).isTrue();
        assertThat(PurpleAir.agree(100, 160)).as("60 de diferença, mas 46%").isTrue();
        assertThat(PurpleAir.agree(100, 20)).as("133%").isFalse();
        assertThat(PurpleAir.agree(1, 8)).as("7 e 156%").isFalse();
    }
}
