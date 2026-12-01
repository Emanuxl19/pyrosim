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
        // uma linha segura a trava de um arquivo; outra, noutra linha, pega a de outro arquivo e termina antes
        Path recorte = pasta.resolve("recorte_202610.csv");
        Path outroMes = pasta.resolve("recorte_202611.csv");
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch solta = new CountDownLatch(1);
        ExecutorService linhas = Executors.newFixedThreadPool(2);
        try {
            Future<String> segura = linhas.submit(() -> PathLocks.withLock(recorte, () -> {
                dentro.countDown();
                try {
                    solta.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return "outubro";
            }));
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();
            Future<String> outra = linhas.submit(() -> PathLocks.withLock(outroMes, () -> "novembro"));

            // com uma trava só para todos os arquivos, esta esperaria a primeira soltar
            assertThat(outra.get(8, TimeUnit.SECONDS)).isEqualTo("novembro");
            solta.countDown();
            assertThat(segura.get(5, TimeUnit.SECONDS)).isEqualTo("outubro");
        } finally {
            solta.countDown();
            linhas.shutdownNow();
        }
    }

    @Test
    void dentroDaTravaDeUmArquivoAOutraAindaAbre(@TempDir Path pasta) throws IOException {
        // o recorte pede o arquivo inteiro com a sua trava presa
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
