package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FireDemoTest {

    @TempDir
    Path pasta;

    @Test
    void rodaUmCenarioPequenoEExportaImagensECsv() throws IOException {
        FireDemo.Result resultado = FireDemo.run(pasta, 96, 120);

        assertThat(resultado.steps()).isPositive();
        assertThat(resultado.burnedAreaHectares()).isPositive();
        assertThat(pasta.resolve("passo-000.png")).exists();
        assertThat(pasta.resolve("final.png")).exists();
        // cabeçalho + passo 0 + um por passo executado
        assertThat(Files.readAllLines(pasta.resolve("metricas.csv"))).hasSize(resultado.steps() + 2);
    }
}
