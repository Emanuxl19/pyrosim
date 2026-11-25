package io.github.emanuxl19.pyrosim.export;

import io.github.emanuxl19.pyrosim.core.StepMetrics;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * CSV com uma linha por passo: vírgula como separador e ponto decimal, independente do idioma do sistema.
 */
public final class MetricsCsv {

    static final String HEADER = "step,unburned,burning,burned,non_burnable,burned_area_ha";

    private MetricsCsv() {
    }

    public static void write(Path file, List<StepMetrics> rows, float cellSizeMeters) throws IOException {
        List<String> lines = new ArrayList<>(rows.size() + 1);
        lines.add(HEADER);
        for (StepMetrics m : rows) {
            // Locale.ROOT: com o sistema em português, o padrão escreveria 0,1000 e quebraria as colunas
            lines.add(String.format(Locale.ROOT, "%d,%d,%d,%d,%d,%.4f",
                    m.step(), m.unburned(), m.burning(), m.burned(), m.nonBurnable(),
                    m.burnedAreaHectares(cellSizeMeters)));
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }
}
