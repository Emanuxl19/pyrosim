package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PathLocksTest {

    /** Como o cache: se o arquivo não existe, "baixa" (demora 200 ms) e grava; conta quantas vezes baixou. */
    private static Path baixarSeFaltar(Path arquivo, AtomicInteger downloads) throws IOException {
        if (!Files.exists(arquivo)) {
            downloads.incrementAndGet();
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            Files.writeString(arquivo, "focos");
        }
        return arquivo;
    }

    @Test
    void duasLinhasPedindoOMesmoArquivoBaixamUmaVez(@TempDir Path pasta) throws Exception {
        Path arquivo = pasta.resolve("focos_mensal_sa_202611.csv");
        AtomicInteger downloads = new AtomicInteger();
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService linhas = Executors.newFixedThreadPool(2);
        try {
            Future<Path> a = linhas.submit(() -> {
                largada.await();
                return PathLocks.withLock(arquivo, () -> baixarSeFaltar(arquivo, downloads));
            });
            Future<Path> b = linhas.submit(() -> {
                largada.await();
                return PathLocks.withLock(arquivo, () -> baixarSeFaltar(arquivo, downloads));
            });
            largada.countDown();

            assertThat(a.get(10, TimeUnit.SECONDS)).isEqualTo(arquivo);
            assertThat(b.get(10, TimeUnit.SECONDS)).isEqualTo(arquivo);
        } finally {
            linhas.shutdownNow();
        }
        assertThat(downloads).hasValue(1);
    }

    @Test
    void arquivosDiferentesNaoEsperamUmPeloOutro(@TempDir Path pasta) throws Exception {
        // dentro da trava de um arquivo, a de outro ainda abre: o recorte pede o arquivo inteiro com a sua trava presa
        Path recorte = pasta.resolve("recorte.csv");
        Path inteiro = pasta.resolve("inteiro.csv");

        String dentro = PathLocks.withLock(recorte, () -> PathLocks.withLock(inteiro, () -> "os dois"));

        assertThat(dentro).isEqualTo("os dois");
    }

    @Test
    void oErroDoTrabalhoPassaParaQuemChamou(@TempDir Path pasta) {
        Path arquivo = pasta.resolve("x.csv");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> PathLocks.withLock(arquivo, () -> {
            throw new IOException("HTTP 404");
        })).isInstanceOf(IOException.class).hasMessage("HTTP 404");
    }
}
