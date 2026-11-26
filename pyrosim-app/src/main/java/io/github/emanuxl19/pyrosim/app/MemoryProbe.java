package io.github.emanuxl19.pyrosim.app;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.util.Locale;

/**
 * Medidas de memória da JVM e do processo, para comparar antes e depois de cada otimização: heap usado (depois de
 * um GC, se pedido), heap reservado, pico do heap, memória fora do heap da JVM (classes, código), buffers diretos,
 * memória comprometida do processo (no Windows, os bytes privados) e quanto a JVM já alocou desde o início.
 */
final class MemoryProbe {

    private static final double MB = 1024.0 * 1024.0;

    /** Uma medida; os tamanhos em bytes e o instante em nanossegundos. */
    record Sample(String label, long heapUsed, long heapCommitted, long heapPeak, long nonHeapCommitted, long direct,
                  long processCommitted, long allocated, long nanos) {
    }

    private MemoryProbe() {
    }

    /** Mede agora; com {@code gc}, roda um GC antes, para o heap usado ser o que está vivo. */
    static Sample sample(String label, boolean gc) {
        if (gc) {
            System.gc();
        }
        var memory = ManagementFactory.getMemoryMXBean();
        long heapPeak = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP && pool.getPeakUsage() != null) {
                heapPeak += pool.getPeakUsage().getUsed();
            }
        }
        long direct = 0;
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if (pool.getName().equals("direct")) {
                direct = pool.getMemoryUsed();
            }
        }
        long process = ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os ? os.getCommittedVirtualMemorySize() : -1;
        long allocated = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean threads ? threads.getTotalThreadAllocatedBytes() : -1;
        return new Sample(label, memory.getHeapMemoryUsage().getUsed(), memory.getHeapMemoryUsage().getCommitted(),
                heapPeak, memory.getNonHeapMemoryUsage().getCommitted(), direct, process, allocated,
                System.nanoTime());
    }

    /** Uma linha sem acentos (o console do Windows não usa UTF-8), com a taxa de alocação desde a medida anterior. */
    static String describe(Sample s, Sample previous) {
        String line = String.format(Locale.ROOT,
                "memoria [%s]: heap usado %.0f MB, reservado %.0f MB, pico %.0f MB | fora do heap %.0f MB | "
                        + "buffers diretos %.0f MB | processo %.0f MB",
                s.label(), s.heapUsed() / MB, s.heapCommitted() / MB, s.heapPeak() / MB, s.nonHeapCommitted() / MB,
                s.direct() / MB, s.processCommitted() / MB);
        if (previous != null && s.allocated() >= 0 && previous.allocated() >= 0) {
            double seconds = (s.nanos() - previous.nanos()) / 1e9;
            double megabytes = (s.allocated() - previous.allocated()) / MB;
            line += String.format(Locale.ROOT, " | alocou %.0f MB em %.1f s (%.1f MB/s)", megabytes, seconds,
                    megabytes / Math.max(seconds, 1e-9));
        }
        return line;
    }
}
