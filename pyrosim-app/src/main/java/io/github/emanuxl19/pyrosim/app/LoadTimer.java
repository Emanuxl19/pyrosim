package io.github.emanuxl19.pyrosim.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/** O tempo de cada etapa da abertura da janela, para comparar antes e depois (fase 32). */
final class LoadTimer {

    /** Uma etapa e quanto ela levou, em segundos. */
    record Stage(String name, double seconds) {
    }

    private final LongSupplier nanos;
    private final long start;
    private long last;
    private final List<Stage> stages = new ArrayList<>();

    LoadTimer() {
        this(System::nanoTime);
    }

    LoadTimer(LongSupplier nanos) {
        this.nanos = nanos;
        this.start = nanos.getAsLong();
        this.last = start;
    }

    /** Fecha a etapa que acabou agora: o tempo desde a etapa anterior (ou desde a criação). */
    void mark(String name) {
        long now = nanos.getAsLong();
        stages.add(new Stage(name, (now - last) / 1e9));
        last = now;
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
            line.append(String.format(Locale.ROOT, "%s %.1f s | ", s.name(), s.seconds()));
        }
        return line.append(String.format(Locale.ROOT, "total %.1f s", totalSeconds())).toString();
    }
}
