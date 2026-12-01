package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Download com cache, contra um servidor HTTP local: nada vai para a internet. */
class DownloadsTest {

    @TempDir
    Path cache;

    private HttpServer servidor;
    private final AtomicInteger pedidos = new AtomicInteger();
    private byte[] png;

    @BeforeEach
    void subirServidor() throws IOException {
        var img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        img.setRGB(10, 20, 0x80_64_80); // 100,5 m em terrarium
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bytes);
        png = bytes.toByteArray();

        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/tiles/", troca -> {
            pedidos.incrementAndGet();
            boolean existe = troca.getRequestURI().getPath().equals("/tiles/13/100/200.png");
            troca.sendResponseHeaders(existe ? 200 : 404, existe ? png.length : -1);
            if (existe) {
                troca.getResponseBody().write(png);
            }
            troca.close();
        });
        servidor.start();
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    private String modelo() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/tiles/%d/%d/%d.png";
    }

    @Test
    void baixaOTileUmaVezEDepoisLeDoDisco() throws IOException {
        var tiles = new CachedHttpTiles(modelo(), cache);

        BufferedImage primeiro = tiles.tile(13, 100, 200);
        BufferedImage segundo = new CachedHttpTiles(modelo(), cache).tile(13, 100, 200);

        assertThat(TerrariumElevation.decode(primeiro.getRGB(10, 20))).isEqualTo(100.5);
        assertThat(TerrariumElevation.decode(segundo.getRGB(10, 20))).isEqualTo(100.5);
        assertThat(pedidos.get()).isEqualTo(1);
        assertThat(cache.resolve("13/100/200.png")).exists();
    }

    @Test
    void respostaDeErroNaoDeixaArquivoPelaMetade() {
        var tiles = new CachedHttpTiles(modelo(), cache);

        assertThatThrownBy(() -> tiles.tile(13, 1, 1)).isInstanceOf(IOException.class).hasMessageContaining("404");
        assertThat(cache.resolve("13/1/1.png")).doesNotExist();
    }

    @Test
    void fetchBaixaQualquerArquivoParaOCaminhoPedido() throws IOException {
        Path destino = cache.resolve("sub/pasta/tile.png");

        Downloads.fetch(java.net.URI.create(String.format(modelo(), 13, 100, 200)), destino);

        assertThat(Files.readAllBytes(destino)).isEqualTo(png);
    }

    /** Responde 429 com Retry-After 0 nas {@code limitadas} primeiras vezes e depois "ok". */
    private java.net.URI limitado(AtomicInteger tentativas, int limitadas) {
        servidor.createContext("/limite", troca -> {
            if (tentativas.incrementAndGet() <= limitadas) {
                troca.getResponseHeaders().add("Retry-After", "0");
                troca.sendResponseHeaders(429, -1);
            } else {
                byte[] corpo = "ok".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                troca.sendResponseHeaders(200, corpo.length);
                troca.getResponseBody().write(corpo);
            }
            troca.close();
        });
        return java.net.URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + "/limite");
    }

    @Test
    void esperaETentaDeNovoQuandoOServidorPedeCalma() throws IOException {
        var tentativas = new AtomicInteger();
        Path destino = cache.resolve("limite.txt");

        Downloads.fetch(limitado(tentativas, 2), destino);

        assertThat(Files.readString(destino)).isEqualTo("ok");
        assertThat(tentativas.get()).isEqualTo(3);
    }

    @Test
    void desisteDepoisDeCincoRespostasDeLimite() {
        var tentativas = new AtomicInteger();
        Path destino = cache.resolve("limite.txt");

        assertThatThrownBy(() -> Downloads.fetch(limitado(tentativas, 100), destino))
                .isInstanceOf(IOException.class).hasMessageContaining("429");
        assertThat(tentativas.get()).isEqualTo(5);
        assertThat(destino).doesNotExist();
    }

    @Test
    void http404DaNaoEncontradoESemArquivo() {
        Path destino = cache.resolve("nada.png");
        java.net.URI endereco = java.net.URI.create(String.format(modelo(), 9, 9, 9));

        assertThatThrownBy(() -> Downloads.fetch(endereco, destino))
                .isInstanceOf(Downloads.NotFoundException.class).hasMessageContaining("404");
        assertThat(destino).doesNotExist();
    }
}
