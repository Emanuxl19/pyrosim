package io.github.emanuxl19.pyrosim.export;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.StepMetrics;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MetricsCsvTest {

    @TempDir
    Path pasta;

    @Test
    void escreveCabecalhoEUmaLinhaPorPasso() throws IOException {
        Path arquivo = pasta.resolve("metricas.csv");

        MetricsCsv.write(arquivo, List.of(new StepMetrics(0, 99, 1, 0, 0), new StepMetrics(3, 90, 4, 6, 0)), 10f);

        assertThat(Files.readAllLines(arquivo)).containsExactly(
                "step,unburned,burning,burned,non_burnable,burned_area_ha",
                "0,99,1,0,0,0.0100",
                "3,90,4,6,0,0.1000");
    }

    @Test
    void usaPontoDecimalMesmoComOSistemaEmPortugues() throws IOException {
        Locale original = Locale.getDefault();
        Locale.setDefault(Locale.of("pt", "BR"));
        try {
            Path arquivo = pasta.resolve("metricas.csv");

            MetricsCsv.write(arquivo, List.of(new StepMetrics(1, 0, 0, 25, 0)), 10f);

            assertThat(Files.readAllLines(arquivo).get(1)).isEqualTo("1,0,0,25,0,0.2500");
        } finally {
            Locale.setDefault(original);
        }
    }
}
