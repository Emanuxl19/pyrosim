package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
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

        assertThat(resultado.engine()).isEqualTo(FireDemo.Engine.CPU);
        assertThat(resultado.steps()).isPositive();
        assertThat(resultado.burnedAreaHectares()).isPositive();
        assertThat(pasta.resolve("passo-000.png")).exists();
        assertThat(pasta.resolve("final.png")).exists();
        // cabeçalho + passo 0 + um por passo executado
        assertThat(Files.readAllLines(pasta.resolve("metricas.csv"))).hasSize(resultado.steps() + 2);
    }

    @Test
    void naGpuOIncendioDaDemonstracaoEhOMesmoDaCpu() throws IOException {
        assumeTrue(GpuSupport.isAvailable(), GpuSupport::describe);

        FireDemo.Result cpu = FireDemo.run(pasta.resolve("cpu"), 128, 400, FireDemo.Engine.CPU);
        FireDemo.Result gpu = FireDemo.run(pasta.resolve("gpu"), 128, 400, FireDemo.Engine.GPU);

        assertThat(gpu.engine()).isEqualTo(FireDemo.Engine.GPU);
        assertThat(gpu.steps()).isEqualTo(cpu.steps());
        assertThat(Files.readAllLines(pasta.resolve("gpu/metricas.csv")))
                .containsExactlyElementsOf(Files.readAllLines(pasta.resolve("cpu/metricas.csv")));
    }
}
