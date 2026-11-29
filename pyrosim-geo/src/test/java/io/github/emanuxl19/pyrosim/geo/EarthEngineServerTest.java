package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.YearMonth;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O token e o {@code getPixels} contra um servidor local no lugar do Google: sem rede e sem a chave de verdade. */
class EarthEngineServerTest {

    private static final GeoGrid GRADE = new GeoGrid(-3.387f, -59.848f, 3, 2, 30f);

    @TempDir
    Path cache;
    private HttpServer servidor;
    private final AtomicInteger tokens = new AtomicInteger();
    private volatile int statusDoToken = 200;
    private volatile int statusDosPixels = 200;
    private volatile String autorizacao;
    private volatile String projeto;
    private EarthEngine.ServiceAccount conta;
    private String cacheAntes;
    private String apiAntes;

    private static void responde(HttpExchange e, int status, byte[] corpo) throws IOException {
        e.sendResponseHeaders(status, corpo.length);
        e.getResponseBody().write(corpo);
        e.close();
    }

    /** NPY 1.0 de 2 × 3 com um byte com sinal, como o monitor: 1 queimou, −128 sem dado. */
    private static byte[] npy() {
        String cabecalho = "{'descr': [('FireMonth', '|i1')], 'fortran_order': False, 'shape': (2, 3), }";
        String completo = cabecalho + " ".repeat((64 - (10 + cabecalho.length() + 1) % 64) % 64) + "\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x93);
        out.writeBytes("NUMPY".getBytes(StandardCharsets.US_ASCII));
        out.write(1);
        out.write(0);
        out.write(completo.length() & 0xFF);
        out.write(completo.length() >> 8);
        out.writeBytes(completo.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {1, (byte) -128, (byte) -128, (byte) -128, (byte) -128, 1});
        return out.toByteArray();
    }

    @BeforeEach
    void servidorLocal() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/token", e -> {
            String corpo = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            tokens.incrementAndGet();
            boolean jwt = corpo.contains("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")
                    && corpo.contains("&assertion=") && corpo.split("assertion=")[1].split("\\.").length == 3;
            responde(e, jwt ? statusDoToken : 422, statusDoToken == 200
                    ? "{\"access_token\":\"tok-123\",\"expires_in\":3599}".getBytes(StandardCharsets.UTF_8)
                    : "{\"error\":\"invalid_grant\"}".getBytes(StandardCharsets.UTF_8));
        });
        servidor.createContext("/v1/", e -> {
            autorizacao = e.getRequestHeaders().getFirst("Authorization");
            projeto = e.getRequestHeaders().getFirst("X-Goog-User-Project");
            e.getRequestBody().readAllBytes();
            responde(e, statusDosPixels, statusDosPixels == 200 ? npy()
                    : "{\"error\":{\"message\":\"sem permissao\"}}".getBytes(StandardCharsets.UTF_8));
        });
        servidor.start();
        String base = "http://127.0.0.1:" + servidor.getAddress().getPort();
        KeyPairGenerator gerador = KeyPairGenerator.getInstance("RSA");
        gerador.initialize(2048);
        String pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(
                gerador.generateKeyPair().getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n";
        conta = new EarthEngine.ServiceAccount("leitor@teste.iam.gserviceaccount.com", pem, base + "/token",
                "projeto-teste");
        cacheAntes = System.getProperty("pyrosim.cache");
        apiAntes = System.getProperty(EarthEngine.API_PROPERTY);
        System.setProperty("pyrosim.cache", cache.toString());
        System.setProperty(EarthEngine.API_PROPERTY, base + "/v1/");
        EarthEngine.forgetToken();
    }

    @AfterEach
    void desliga() {
        servidor.stop(0);
        EarthEngine.forgetToken();
        restaura("pyrosim.cache", cacheAntes);
        restaura(EarthEngine.API_PROPERTY, apiAntes);
    }

    private static void restaura(String chave, String valor) {
        if (valor == null) {
            System.clearProperty(chave);
        } else {
            System.setProperty(chave, valor);
        }
    }

    @Test
    void oTokenSaiUmaVezEOsPixelsVemComEleEOProjeto() throws IOException {
        byte[] primeiro = EarthEngine.pixels(conta, "projects/x/assets/y", "FireMonth", GRADE);
        byte[] segundo = EarthEngine.pixels(conta, "projects/x/assets/y", "FireMonth", GRADE);

        assertThat(EarthEngine.npyValues(primeiro, 3, 2)).containsExactly(1, -128, -128, -128, -128, 1);
        assertThat(segundo).isEqualTo(primeiro);
        assertThat(tokens.get()).as("o token fica guardado").isEqualTo(1);
        assertThat(autorizacao).isEqualTo("Bearer tok-123");
        assertThat(projeto).isEqualTo("projeto-teste");
    }

    @Test
    void tokenRecusadoEErroSemAChave() {
        statusDoToken = 400;

        assertThatThrownBy(() -> EarthEngine.pixels(conta, "projects/x/assets/y", "FireMonth", GRADE))
                .isInstanceOf(IOException.class).hasMessageContaining("HTTP 400")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("PRIVATE KEY"));
    }

    @Test
    void pixelsRecusadosSaoErroComOAcervo() {
        statusDosPixels = 403;

        assertThatThrownBy(() -> EarthEngine.pixels(conta, "projects/x/assets/y", "FireMonth", GRADE))
                .isInstanceOf(IOException.class).hasMessageContaining("HTTP 403")
                .hasMessageContaining("projects/x/assets/y");
    }

    @Test
    void aAreaQueimadaVemDoServidorUmaVezEDepoisDoCache() throws IOException {
        YearMonth mes = YearMonth.of(2026, 9);

        LandCoverRaster primeira = MapBiomasFire.forGrid(GRADE, mes, MapBiomasFire.Source.MONITOR, conta);
        servidor.stop(0);
        LandCoverRaster segunda = MapBiomasFire.forGrid(GRADE, mes, MapBiomasFire.Source.MONITOR, conta);

        assertThat(Files.exists(MapBiomasFire.cacheFile(GRADE, MapBiomasFire.Source.MONITOR, mes))).isTrue();
        // a primeira linha do NPY é a do norte (y = 1): queimou em x = 0; na do sul (y = 0), em x = 2
        for (LandCoverRaster r : new LandCoverRaster[] {primeira, segunda}) {
            assertThat(r.classAt(GRADE.latitudeOf(1), GRADE.longitudeOf(0))).isEqualTo(1);
            assertThat(r.classAt(GRADE.latitudeOf(1), GRADE.longitudeOf(1))).isZero();
            assertThat(r.classAt(GRADE.latitudeOf(0), GRADE.longitudeOf(2))).isEqualTo(1);
        }
    }
}
