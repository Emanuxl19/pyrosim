package io.github.emanuxl19.pyrosim.vulkan;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * O que o Vulkan pediu ao driver e ainda não devolveu, por tipo. Na Intel UHD, a memória "da GPU" é a RAM do sistema e
 * entra no processo, fora do NMT da JVM (fase 34).
 */
public final class MemoryLedger {

    /** O tipo de cada alocação. */
    public enum Kind {
        DEVICE_BUFFER("buffers na GPU"),
        HOST_BUFFER("buffers do host"),
        IMAGE("imagens");

        private final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    private static final double MB = 1024.0 * 1024.0;

    private record Allocation(Kind kind, long bytes) {
    }

    private final Map<Long, Allocation> live = new HashMap<>();
    private final Map<Kind, Long> bytes = new EnumMap<>(Kind.class);

    /** Uma alocação nova ({@code vkAllocateMemory}). */
    public synchronized void allocated(long memory, Kind kind, long size) {
        live.put(memory, new Allocation(kind, size));
        bytes.merge(kind, size, Long::sum);
    }

    /** Uma alocação devolvida ({@code vkFreeMemory}); {@code false} se ela não tinha sido contada. */
    public synchronized boolean freed(long memory) {
        Allocation a = live.remove(memory);
        if (a == null) {
            return false;
        }
        bytes.merge(a.kind(), -a.bytes(), Long::sum);
        return true;
    }

    /** Os bytes vivos de um tipo. */
    public synchronized long bytes(Kind kind) {
        return bytes.getOrDefault(kind, 0L);
    }

    /** Os bytes vivos de todos os tipos. */
    public synchronized long totalBytes() {
        long total = 0;
        for (long b : bytes.values()) {
            total += b;
        }
        return total;
    }

    /** O número de alocações vivas. */
    public synchronized int count() {
        return live.size();
    }

    /** Uma linha para o console (sem acentos: o console do Windows não usa UTF-8). */
    public synchronized String describe() {
        StringBuilder kinds = new StringBuilder();
        for (Kind k : Kind.values()) {
            if (!kinds.isEmpty()) {
                kinds.append(", ");
            }
            kinds.append(String.format(Locale.ROOT, "%s %.1f MB", k.label, bytes(k) / MB));
        }
        return String.format(Locale.ROOT, "vulkan: %.1f MB em %d alocacoes (%s)", totalBytes() / MB, count(), kinds);
    }
}
