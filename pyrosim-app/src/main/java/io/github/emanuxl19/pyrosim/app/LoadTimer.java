package io.github.emanuxl19.pyrosim.app;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * O tempo de cada etapa da abertura da janela, para comparar antes e depois (fase 32), e quanto cada uma alocou na linha
 * que a fez (fase 33).
 */
final class LoadTimer {

    /** Uma etapa, quanto ela levou, em segundos, e quanto alocou, em MB (NaN sem o contador). */
    record Stage(String name, double seconds, double megabytes) {

        Stage(String name, double seconds) {
            this(name, seconds, Double.NaN);
        }
    }

    private static final double MB = 1024.0 * 1024.0;

    private final LongSupplier nanos;
    private final LongSupplier allocatedBytes;
    private final long start;
    private long last;
    private long lastBytes;
    private final List<Stage> stages = new ArrayList<>();

    LoadTimer() {
        this(System::nanoTime, LoadTimer::currentThreadAllocatedBytes);
    }

    LoadTimer(LongSupplier nanos) {
        this(nanos, () -> -1L);
    }

    /** @param allocatedBytes quanto a linha já alocou, em bytes; negativo se não houver contador */
    LoadTimer(LongSupplier nanos, LongSupplier allocatedBytes) {
        this.nanos = nanos;
        this.allocatedBytes = allocatedBytes;
        this.start = nanos.getAsLong();
        this.last = start;
        this.lastBytes = allocatedBytes.getAsLong();
    }

    /** Quanto a linha atual já alocou, em bytes; −1 se a JVM não contar. */
    static long currentThreadAllocatedBytes() {
        return ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean threads
                ? threads.getCurrentThreadAllocatedBytes() : -1;
    }

    /** Fecha a etapa que acabou agora: o tempo e a alocação desde a etapa anterior (ou desde a criação). */
    void mark(String name) {
        long now = nanos.getAsLong();
        long bytes = allocatedBytes.getAsLong();
        double megabytes = bytes >= 0 && lastBytes >= 0 ? (bytes - lastBytes) / MB : Double.NaN;
        stages.add(new Stage(name, (now - last) / 1e9, megabytes));
        last = now;
        lastBytes = bytes;
    }

    List<Stage> stages() {
        return List.copyOf(stages);
    }

    /** Da criação até a última etapa. */
    double totalSeconds() {
        return (last - start) / 1e9;
    }

    /** Uma linha sem acentos, para o console do Windows. */
    String report() {
        StringBuilder line = new StringBuilder("carga: ");
        for (Stage s : stages) {
            line.append(String.format(Locale.ROOT, "%s %.1f s", s.name(), s.seconds()));
            if (!Double.isNaN(s.megabytes())) {
                line.append(String.format(Locale.ROOT, " %.0f MB", s.megabytes()));
            }
            line.append(" | ");
        }
        return line.append(String.format(Locale.ROOT, "total %.1f s", totalSeconds())).toString();
    }
}
