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

    private Downloads() {
    }

    public static Path cacheRoot() {
        String configured = System.getProperty("pyrosim.cache");
        return configured != null ? Paths.get(configured) : Paths.get(System.getProperty("user.home"), ".pyrosim", "cache");
    }

    /** Baixa para {@code target} se ainda não estiver lá; o arquivo só aparece completo (cópia temporária + move). */
    public static Path fetchIfMissing(URI source, Path target) throws IOException {
        if (Files.notExists(target)) {
            fetch(source, target);
        }
        return target;
    }

    public static void fetch(URI source, Path target) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path partial = Files.createTempFile(parent, target.getFileName().toString(), ".part");
        try {
            HttpResponse<Path> response = HTTP.send(HttpRequest.newBuilder(source).timeout(Duration.ofMinutes(10)).build(),
                    HttpResponse.BodyHandlers.ofFile(partial));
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
