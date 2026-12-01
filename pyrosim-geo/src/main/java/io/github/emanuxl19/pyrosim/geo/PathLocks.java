package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Uma trava por arquivo do cache, dentro do processo: duas linhas que pedem o mesmo arquivo (os anéis e a fumaça da
 * janela, na fase 32) não baixam nem recortam o mesmo arquivo ao mesmo tempo; a segunda espera e acha o arquivo pronto.
 * Arquivos diferentes não esperam um pelo outro.
 */
final class PathLocks {

    /** Um trabalho que lê ou grava o arquivo. */
    @FunctionalInterface
    interface Work<T> {
        T run() throws IOException;
    }

    private static final ConcurrentHashMap<Path, Object> LOCKS = new ConcurrentHashMap<>();

    private PathLocks() {
    }

    static <T> T withLock(Path file, Work<T> work) throws IOException {
        Object lock = LOCKS.computeIfAbsent(file.toAbsolutePath().normalize(), key -> new Object());
        synchronized (lock) {
            return work.run();
        }
    }
}
