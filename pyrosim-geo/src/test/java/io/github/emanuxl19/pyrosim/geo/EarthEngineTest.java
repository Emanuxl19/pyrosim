package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarthEngineTest {

    private static KeyPair par;
    private static String pem;

    @BeforeAll
    static void chaveDeTeste() throws Exception {
        KeyPairGenerator gerador = KeyPairGenerator.getInstance("RSA");
        gerador.initialize(2048);
        par = gerador.generateKeyPair();
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(par.getPrivate().getEncoded());
        pem = "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----\n";
    }

    private static EarthEngine.ServiceAccount conta() {
        return new EarthEngine.ServiceAccount("leitor@projeto-teste.iam.gserviceaccount.com", pem,
                "https://oauth2.googleapis.com/token", "projeto-teste");
    }

    private static String json(String chavePrivada) {
        return "{\n  \"type\": \"service_account\",\n  \"project_id\": \"projeto-teste\",\n  \"private_key\": \""
                + chavePrivada.replace("\n", "\\n") + "\",\n  \"client_email\": \"leitor@projeto-teste.iam"
                + ".gserviceaccount.com\",\n  \"token_uri\": \"https:\\/\\/oauth2.googleapis.com\\/token\"\n}\n";
    }

    private static String decodificado(String parte) {
        return new String(Base64.getUrlDecoder().decode(parte), StandardCharsets.UTF_8);
    }

    @Test
    void oJwtTemOsCamposDoGoogleEAAssinaturaConfere() throws Exception {
        String jwt = EarthEngine.jwt(conta(), 1_800_000_000L);

        String[] partes = jwt.split("\\.");
        assertThat(partes).hasSize(3);
        assertThat(decodificado(partes[0])).contains("\"alg\":\"RS256\"", "\"typ\":\"JWT\"");
        assertThat(decodificado(partes[1])).contains("\"iss\":\"leitor@projeto-teste.iam.gserviceaccount.com\"",
                "\"scope\":\"" + EarthEngine.SCOPE + "\"", "\"aud\":\"https://oauth2.googleapis.com/token\"",
                "\"iat\":1800000000", "\"exp\":1800003600");
        Signature verificador = Signature.getInstance("SHA256withRSA");
        verificador.initVerify(par.getPublic());
        verificador.update((partes[0] + "." + partes[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verificador.verify(Base64.getUrlDecoder().decode(partes[2]))).isTrue();
    }

    @Test
    void aContaSaiDoArquivoJsonDaChave(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("chave.json");
        Files.writeString(arquivo, json(pem), StandardCharsets.UTF_8);

        EarthEngine.ServiceAccount a = EarthEngine.account(Map.of(), arquivo);

        assertThat(a.email()).isEqualTo("leitor@projeto-teste.iam.gserviceaccount.com");
        assertThat(a.project()).isEqualTo("projeto-teste");
        assertThat(a.tokenUri()).isEqualTo("https://oauth2.googleapis.com/token");
        assertThat(a.privateKeyPem()).isEqualTo(pem);
        // a chave privada nunca aparece no texto da conta
        assertThat(a.toString()).doesNotContain("PRIVATE KEY").contains("projeto-teste");
    }

    @Test
    void aVariavelApontaOutroArquivo(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("outra.json");
        Files.writeString(arquivo, json(pem), StandardCharsets.UTF_8);

        EarthEngine.ServiceAccount a = EarthEngine.account(Map.of(EarthEngine.KEY_VARIABLE, arquivo.toString()),
                pasta.resolve("nao-existe.json"));

        assertThat(a.project()).isEqualTo("projeto-teste");
    }

    @Test
    void semChaveOErroDizOndePorENaoTrazAChave(@TempDir Path pasta) throws IOException {
        Path padrao = pasta.resolve("earthengine.json");

        assertThatThrownBy(() -> EarthEngine.account(Map.of(), padrao)).isInstanceOf(IOException.class)
                .hasMessageContaining(padrao.toString()).hasMessageContaining(EarthEngine.KEY_VARIABLE);
        Path incompleta = pasta.resolve("incompleta.json");
        Files.writeString(incompleta, json(pem).replace("client_email", "outro_campo"), StandardCharsets.UTF_8);
        assertThatThrownBy(() -> EarthEngine.account(Map.of(), incompleta)).isInstanceOf(IOException.class)
                .hasMessageContaining("client_email").satisfies(e -> assertThat(e.getMessage())
                        .doesNotContain("PRIVATE KEY"));
    }

    @Test
    void oPedidoDePixelsPoeAGradeDoQuadroEABanda() {
        GeoGrid grade = new GeoGrid(-3.387f, -59.848f, 512, 512, 30f);

        String pedido = EarthEngine.pixelsRequest("burned_monthly_2023", grade);

        assertThat(pedido).contains("\"fileFormat\":\"NPY\"", "\"bandIds\":[\"burned_monthly_2023\"]",
                "\"width\":512", "\"height\":512", "\"crsCode\":\"EPSG:4326\"");
        assertThat(numero(pedido, "translateX")).isCloseTo(grade.west(), org.assertj.core.api.Assertions.within(1e-9));
        assertThat(numero(pedido, "translateY")).isCloseTo(grade.north(),
                org.assertj.core.api.Assertions.within(1e-9));
        assertThat(numero(pedido, "scaleX")).isCloseTo(grade.longitudeOf(1) - grade.longitudeOf(0),
                org.assertj.core.api.Assertions.within(1e-12));
        assertThat(numero(pedido, "scaleY")).isCloseTo(grade.latitudeOf(0) - grade.latitudeOf(1),
                org.assertj.core.api.Assertions.within(1e-12));
    }

    private static double numero(String json, String nome) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + nome + "\":(-?[0-9.Ee+-]+)").matcher(json);
        assertThat(m.find()).as(nome).isTrue();
        return Double.parseDouble(m.group(1));
    }

    /** Um NPY 1.0 com o cabeçalho do Earth Engine (um campo com o nome da banda) e os bytes dados. */
    private static byte[] npy(String descr, int linhas, int colunas, byte[] dados) {
        String cabecalho = "{'descr': [('banda', '" + descr + "')], 'fortran_order': False, 'shape': (" + linhas
                + ", " + colunas + "), }";
        int total = 10 + cabecalho.length() + 1;
        int folga = (64 - total % 64) % 64;
        String completo = cabecalho + " ".repeat(folga) + "\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x93);
        out.writeBytes("NUMPY".getBytes(StandardCharsets.US_ASCII));
        out.write(1);
        out.write(0);
        out.write(completo.length() & 0xFF);
        out.write(completo.length() >> 8);
        out.writeBytes(completo.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(dados);
        return out.toByteArray();
    }

    @Test
    void oNpyDeUmByteViraOsValoresNaOrdem() throws IOException {
        byte[] dados = {0, 9, 10, 1, 2, 3};

        assertThat(EarthEngine.npyValues(npy("|u1", 2, 3, dados), 3, 2)).containsExactly(dados);
        byte[] comSinal = {1, (byte) -128, 1, (byte) -128};
        assertThat(EarthEngine.npyValues(npy("|i1", 2, 2, comSinal), 2, 2)).containsExactly(comSinal);
    }

    @Test
    void npyEmOrdemDeFortranEErro() {
        // numa grade quadrada, a ordem de Fortran passaria pela forma e pelo tamanho e viria transposta
        byte[] fortran = npy("|u1", 2, 2, new byte[4]);
        String texto = new String(fortran, StandardCharsets.ISO_8859_1).replace("'fortran_order': False",
                "'fortran_order': True ");

        assertThatThrownBy(() -> EarthEngine.npyValues(texto.getBytes(StandardCharsets.ISO_8859_1), 2, 2))
                .isInstanceOf(IOException.class).hasMessageContaining("Fortran");
    }

    @Test
    void npyComFormatoOuTamanhoErradoEErro() {
        assertThatThrownBy(() -> EarthEngine.npyValues(npy("<i2", 1, 2, new byte[4]), 2, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("<i2");
        assertThatThrownBy(() -> EarthEngine.npyValues(npy("|u1", 2, 3, new byte[6]), 3, 3))
                .isInstanceOf(IOException.class).hasMessageContaining("(2, 3)");
        assertThatThrownBy(() -> EarthEngine.npyValues("isto nao e npy".getBytes(StandardCharsets.US_ASCII), 1, 1))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> EarthEngine.npyValues(npy("|u1", 1, 3, new byte[2]), 3, 1))
                .isInstanceOf(IOException.class);
    }
}
