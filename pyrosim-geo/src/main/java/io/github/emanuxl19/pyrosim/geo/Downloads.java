package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * Downloads dos dados abertos (relevo, cobertura do solo, focos), feitos uma vez e guardados no cache.
 * <p>
 * O cache fica em {@code ~/.pyrosim/cache}, ou onde a propriedade {@code pyrosim.cache} mandar.
 */
public final class Downloads {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final int ATTEMPTS = 5;
    /** Identificação genérica do cliente: o Overpass recusa (406) pedidos sem ela. */
    private static final String USER_AGENT = "PyroSim/0.22 (simulador de incendios; dados abertos)";

    private Downloads() {
    }

    private static long seconds(String retryAfter) {
        try {
            return Long.parseLong(retryAfter.trim());
        } catch (NumberFormatException e) {
            return 60; // o Retry-After também pode vir como data; aí espera o padrão
        }
    }

    public static Path cacheRoot() {
        String configured = System.getProperty("pyrosim.cache");
        return configured != null ? Paths.get(configured) : Paths.get(System.getProperty("user.home"), ".pyrosim", "cache");
    }

    /** Baixa para {@code target} se ainda não estiver lá; o arquivo só aparece completo (cópia temporária + move). */
    public static Path fetchIfMissing(URI source, Path target) throws IOException {
        return fetchIfMissing(source, target, java.util.Map.of());
    }

    /**
     * O mesmo, com cabeçalhos a mais no pedido (a chave do PurpleAir vai no {@code X-API-Key}). Os cabeçalhos não
     * entram nas mensagens de erro.
     */
    public static Path fetchIfMissing(URI source, Path target, java.util.Map<String, String> headers)
            throws IOException {
        if (Files.notExists(target)) {
            fetch(source, target, headers);
        }
        return target;
    }

    /**
     * Um pedaço do arquivo remoto (HTTP Range), sem gravar no disco: {@code length} bytes a partir de {@code offset}.
     * Tenta de novo em 429 e 503 (o S3 responde 503 quando recebe pedidos demais).
     */
    static RangeImageInputStream.Chunk range(URI source, long offset, int length) throws IOException {
        try {
            HttpResponse<byte[]> response = null;
            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                response = HTTP.send(HttpRequest.newBuilder(source).timeout(Duration.ofMinutes(2))
                                .header("User-Agent", USER_AGENT)
                                .header("Range", "bytes=" + offset + "-" + (offset + length - 1)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (status != 429 && status != 503 || attempt == ATTEMPTS) {
                    break;
                }
                Thread.sleep(attempt * 2000L);
            }
            byte[] body = response.body();
            if (response.statusCode() == 200) {
                // o servidor ignorou o Range e mandou o arquivo inteiro: recorta
                int from = (int) Math.min(offset, body.length);
                return new RangeImageInputStream.Chunk(java.util.Arrays.copyOfRange(body, from,
                        (int) Math.min(body.length, offset + length)), body.length);
            }
            if (response.statusCode() == 416) {
                // pedido depois do fim: nada a ler
                return new RangeImageInputStream.Chunk(new byte[0], offset);
            }
            if (response.statusCode() != 206) {
                throw new IOException("HTTP " + response.statusCode() + " ao ler um pedaço de " + source);
            }
            String contentRange = response.headers().firstValue("Content-Range").orElse("");
            int slash = contentRange.lastIndexOf('/');
            long total = slash >= 0 && !contentRange.endsWith("*") ? Long.parseLong(contentRange.substring(slash + 1))
                    : -1;
            return new RangeImageInputStream.Chunk(body, total);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("leitura interrompida: " + source, e);
        }
    }

    /** O servidor respondeu 404: o arquivo não existe ou ainda não foi publicado (o AQ1km sai semanas depois do mês). */
    public static final class NotFoundException extends IOException {

        private static final long serialVersionUID = 1L;

        public NotFoundException(String message) {
            super(message);
        }
    }

    /**
     * Baixa sempre. Se o servidor responder 429 (limite de pedidos, como o do Open-Meteo), espera o {@code Retry-After}
     * (ou um minuto, no máximo cinco) e tenta de novo, até {@value #ATTEMPTS} vezes. Um 404 vira
     * {@link NotFoundException}.
     */
    public static void fetch(URI source, Path target) throws IOException {
        fetch(source, target, java.util.Map.of());
    }

    private static void fetch(URI source, Path target, java.util.Map<String, String> headers) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path partial = Files.createTempFile(parent, target.getFileName().toString(), ".part");
        try {
            HttpResponse<Path> response = null;
            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                HttpRequest.Builder request = HttpRequest.newBuilder(source).timeout(Duration.ofMinutes(10))
                        .header("User-Agent", USER_AGENT);
                headers.forEach(request::header);
                response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofFile(partial));
                if (response.statusCode() != 429 || attempt == ATTEMPTS) {
                    break;
                }
                long seconds = response.headers().firstValue("Retry-After").map(Downloads::seconds).orElse(60L);
                Thread.sleep(Math.min(seconds, 300) * 1000);
            }
            if (response.statusCode() == 404) {
                throw new NotFoundException("HTTP 404 ao baixar " + source);
            }
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " ao baixar " + source);
            }
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("download interrompido: " + source, e);
        } finally {
            Files.deleteIfExists(partial);
        }
    }
}
