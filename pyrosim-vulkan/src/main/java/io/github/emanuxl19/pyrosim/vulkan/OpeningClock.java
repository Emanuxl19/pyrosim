package io.github.emanuxl19.pyrosim.vulkan;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * O tempo que a abertura passa dentro do Vulkan, por categoria (os shaders, os pipelines, a swapchain, os uploads), somado
 * em todas as vezes que cada uma aparece (fase 35).
 */
public final class OpeningClock {

    private final LongSupplier nanos;
    private final Map<String, Long> total = new LinkedHashMap<>();

    public OpeningClock(LongSupplier nanos) {
        this.nanos = nanos;
    }

    /** O instante para passar depois a {@link #add}. */
    public long start() {
        return nanos.getAsLong();
    }

    /** Soma à categoria o tempo desde {@code start}. */
    public synchronized void add(String category, long start) {
        total.merge(category, nanos.getAsLong() - start, Long::sum);
    }

    /** Os segundos somados numa categoria (0 se ela não apareceu). */
    public synchronized double seconds(String category) {
        return total.getOrDefault(category, 0L) / 1e9;
    }

    /** Uma linha sem acentos, para o console do Windows. */
    public synchronized String describe() {
        if (total.isEmpty()) {
            return "vulkan por dentro: nada contado";
        }
        StringBuilder line = new StringBuilder("vulkan por dentro: ");
        boolean first = true;
        for (Map.Entry<String, Long> e : total.entrySet()) {
            if (!first) {
                line.append(" | ");
            }
            line.append(String.format(Locale.ROOT, "%s %.2f s", e.getKey(), e.getValue() / 1e9));
            first = false;
        }
        return line.toString();
    }
}
