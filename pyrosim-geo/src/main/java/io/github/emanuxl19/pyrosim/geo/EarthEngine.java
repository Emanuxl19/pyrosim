package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O Google Earth Engine pela API REST, com a chave de uma conta de serviço: a chave vira um token (JWT assinado com
 * RS256, trocado no Google), e o {@code getPixels} devolve uma banda de um acervo direto numa {@link GeoGrid}, em NPY.
 * <p>
 * A chave fica fora do repositório, em {@code ~/.pyrosim/earthengine.json} ou no caminho de {@link #KEY_VARIABLE}, e
 * não aparece em mensagem, log nem texto da conta.
 */
public final class EarthEngine {

    /** A variável de ambiente com o caminho da chave JSON da conta de serviço. */
    public static final String KEY_VARIABLE = "EARTHENGINE_KEY_FILE";
    /** Só leitura: o PyroSim lê acervos, não grava nada. */
    static final String SCOPE = "https://www.googleapis.com/auth/earthengine.readonly";
    private static final String API = "https://earthengine.googleapis.com/v1/";
    /** Outro endereço da API (um servidor local nos testes); sem ela, o do Google. */
    static final String API_PROPERTY = "pyrosim.earthengine.api";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    private static String cachedToken;
    private static long cachedUntilMillis;

    /** A conta de serviço: o e-mail, a chave privada em PEM, o endereço do token e o projeto do Google Cloud. */
    public record ServiceAccount(String email, String privateKeyPem, String tokenUri, String project) {

        /** Sem a chave privada: o texto pode ir para mensagem de erro. */
        @Override
        public String toString() {
            return "ServiceAccount[" + email + ", " + project + "]";
        }
    }

    private EarthEngine() {
    }

    public static Path defaultKeyFile() {
        return Path.of(System.getProperty("user.home"), ".pyrosim", "earthengine.json");
    }

    /** A conta da chave no caminho de {@link #KEY_VARIABLE}, ou em {@code defaultFile}. */
    public static ServiceAccount account(Map<String, String> env, Path defaultFile) throws IOException {
        String configured = env.get(KEY_VARIABLE);
        Path file = configured != null && !configured.isBlank() ? Path.of(configured) : defaultFile;
        if (!Files.exists(file)) {
            throw new IOException("sem a chave do Earth Engine: grave a chave JSON da conta de serviço em "
                    + defaultFile + " ou aponte " + KEY_VARIABLE + " para ela (não existe " + file + ")");
        }
        String json = Files.readString(file, StandardCharsets.UTF_8);
        return new ServiceAccount(field(json, "client_email", file), field(json, "private_key", file),
                field(json, "token_uri", file), field(json, "project_id", file));
    }

    private static String field(String json, String name, Path file) throws IOException {
        // possessivo: a chave privada tem mais de mil caracteres, e a alternância recursiva estoura a pilha
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\"").matcher(json);
        if (!m.find()) {
            throw new IOException("a chave do Earth Engine em " + file + " não tem o campo " + name);
        }
        return m.group(1).replace("\\n", "\n").replace("\\/", "/").replace("\\\"", "\"");
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** O JWT que a conta assina para pedir o token, válido por uma hora a partir de {@code nowSeconds}. */
    static String jwt(ServiceAccount account, long nowSeconds) throws IOException {
        String header = base64Url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String claims = base64Url(String.format(Locale.ROOT, "{\"iss\":\"%s\",\"scope\":\"%s\",\"aud\":\"%s\","
                + "\"iat\":%d,\"exp\":%d}", account.email(), SCOPE, account.tokenUri(), nowSeconds,
                nowSeconds + 3600).getBytes(StandardCharsets.UTF_8));
        String der = account.privateKeyPem().replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(
                    Base64.getDecoder().decode(der))));
            signature.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
            return header + "." + claims + "." + base64Url(signature.sign());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // a mensagem do Java não traz a chave, mas não vale arriscar: só o tipo do problema
            throw new IOException("a chave privada do Earth Engine não serve para assinar (" + e.getClass()
                    .getSimpleName() + ")");
        }
    }

    /** Esquece o token guardado (nos testes, um servidor local por teste). */
    static synchronized void forgetToken() {
        cachedToken = null;
        cachedUntilMillis = 0;
    }

    /** O token de acesso, guardado por 50 minutos (o Google dá uma hora). */
    static synchronized String token(ServiceAccount account) throws IOException {
        if (cachedToken != null && System.currentTimeMillis() < cachedUntilMillis) {
            return cachedToken;
        }
        String body = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer",
                StandardCharsets.UTF_8) + "&assertion=" + jwt(account, System.currentTimeMillis() / 1000);
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(account.tokenUri()))
                .header("Content-Type", "application/x-www-form-urlencoded").timeout(Duration.ofMinutes(1))
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("o Google recusou o token da conta " + account + ": HTTP " + response.statusCode()
                    + " " + shortened(response.body()));
        }
        Matcher m = Pattern.compile("\"access_token\"\\s*:\\s*\"([^\"]+)\"").matcher(response.body());
        if (!m.find()) {
            throw new IOException("resposta do token sem access_token (conta " + account + ")");
        }
        cachedToken = m.group(1);
        cachedUntilMillis = System.currentTimeMillis() + 50 * 60 * 1000L;
        return cachedToken;
    }

    /** O corpo do {@code getPixels}: a banda, em NPY, na grade (linear em latitude e longitude, norte em cima). */
    static String pixelsRequest(String band, GeoGrid grid) {
        double scaleX = grid.longitudeOf(1) - grid.longitudeOf(0);
        double scaleY = grid.latitudeOf(0) - grid.latitudeOf(1);
        return String.format(Locale.ROOT, "{\"fileFormat\":\"NPY\",\"bandIds\":[\"%s\"],\"grid\":{\"dimensions\":"
                + "{\"width\":%d,\"height\":%d},\"affineTransform\":{\"scaleX\":%.15f,\"shearX\":0,\"translateX\":%.15f,"
                + "\"shearY\":0,\"scaleY\":%.15f,\"translateY\":%.15f},\"crsCode\":\"EPSG:4326\"}}", band,
                grid.width(), grid.height(), scaleX, grid.west(), scaleY, grid.north());
    }

    /**
     * Os valores (um byte por pixel) da banda do acervo na grade, a primeira linha no norte, como o NPY do Earth
     * Engine os entrega.
     */
    public static byte[] pixels(ServiceAccount account, String asset, String band, GeoGrid grid)
            throws IOException {
        HttpResponse<byte[]> response = send(HttpRequest.newBuilder(URI.create(System.getProperty(API_PROPERTY, API)
                + asset + ":getPixels"))
                .header("Authorization", "Bearer " + token(account)).header("X-Goog-User-Project", account.project())
                .header("Content-Type", "application/json").timeout(Duration.ofMinutes(2))
                .POST(HttpRequest.BodyPublishers.ofString(pixelsRequest(band, grid))).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException("o Earth Engine respondeu HTTP " + response.statusCode() + " para " + asset + ": "
                    + shortened(new String(response.body(), StandardCharsets.UTF_8)));
        }
        return response.body();
    }

    private static <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException {
        try {
            return HTTP.send(request, handler);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("pedido ao Google interrompido", e);
        }
    }

    private static String shortened(String body) {
        return body.length() > 300 ? body.substring(0, 300) + "..." : body;
    }

    /**
     * Os bytes de um NPY 1.0 de uma banda de um byte ({@code |u1} ou {@code |i1}) com {@code height} linhas e
     * {@code width} colunas, na ordem do arquivo.
     */
    static byte[] npyValues(byte[] npy, int width, int height) throws IOException {
        if (npy.length < 10 || (npy[0] & 0xFF) != 0x93 || !new String(npy, 1, 5, StandardCharsets.US_ASCII)
                .equals("NUMPY")) {
            throw new IOException("não é um NPY");
        }
        int headerLength = (npy[8] & 0xFF) | (npy[9] & 0xFF) << 8;
        if (10 + headerLength > npy.length) {
            throw new IOException("NPY cortado no cabeçalho");
        }
        String header = new String(npy, 10, headerLength, StandardCharsets.US_ASCII);
        Matcher descr = Pattern.compile("'(\\|[ui]1|[<>=|][a-z]\\d+)'").matcher(header);
        if (!descr.find() || !(descr.group(1).equals("|u1") || descr.group(1).equals("|i1"))) {
            throw new IOException("NPY com tipo que não é de um byte: " + (descr.find(0) ? descr.group(1) : header));
        }
        if (!header.contains("'fortran_order': False")) {
            // numa grade quadrada, a ordem de Fortran passaria pela forma e pelo tamanho e viria transposta
            throw new IOException("NPY em ordem de Fortran ou sem a ordem declarada: " + header.trim());
        }
        String shape = "(" + height + ", " + width + ")";
        if (!header.contains("'shape': " + shape)) {
            throw new IOException("NPY com forma diferente de " + shape + ": " + header.trim());
        }
        int start = 10 + headerLength;
        if (npy.length - start != width * height) {
            throw new IOException("NPY com " + (npy.length - start) + " bytes de dados, não " + width * height);
        }
        byte[] values = new byte[width * height];
        System.arraycopy(npy, start, values, 0, values.length);
        return values;
    }
}
