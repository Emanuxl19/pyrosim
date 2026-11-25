package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import java.io.IOException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Diagnóstico da calibração: roda a mesma grade de parâmetros nos dois meses e mostra, lado a lado, como cada
 * combinação se sai em 2023 e em 2026. Serve para entender por que a calibração de um mês não se transfere; os
 * parâmetros ótimos de 2026 que aparecem aqui não valem como validação.
 */
public final class CalibrationDiagnostics {

    private CalibrationDiagnostics() {
    }

    public static void main(String[] args) throws IOException {
        MonthScenario a = MonthScenario.careiro(YearMonth.of(2023, 10));
        MonthScenario b = MonthScenario.careiro(YearMonth.of(2026, 9));
        record Row(float p0, double emc, int steps, BurnedAreaComparison y2023, BurnedAreaComparison y2026) {
        }
        List<Row> rows = new ArrayList<>();
        for (float p0 : new float[] {0.3f, 0.4f, 0.5f, 0.6f, 0.8f}) {
            for (double emc : new double[] {6, 8, 10, 12}) {
                for (int steps : new int[] {6, 12, 24}) {
                    rows.add(new Row(p0, emc, steps, CalibrationRun.evaluate(a, p0, emc, steps),
                            CalibrationRun.evaluate(b, p0, emc, steps)));
                }
            }
        }
        System.out.println("as 8 melhores de 2023, e como se saem em 2026:");
        rows.stream().sorted(Comparator.comparingDouble((Row r) -> r.y2023().iou()).reversed()).limit(8)
                .forEach(r -> System.out.println("  " + row(r.p0(), r.emc(), r.steps(), r.y2023(), r.y2026())));
        System.out.println("as 8 melhores de 2026 (diagnostico), e como se saem em 2023:");
        rows.stream().sorted(Comparator.comparingDouble((Row r) -> r.y2026().iou()).reversed()).limit(8)
                .forEach(r -> System.out.println("  " + row(r.p0(), r.emc(), r.steps(), r.y2023(), r.y2026())));
        System.out.println("a melhor pela media dos dois meses:");
        rows.stream().max(Comparator.comparingDouble((Row r) -> r.y2023().iou() + r.y2026().iou()))
                .ifPresent(r -> System.out.println("  " + row(r.p0(), r.emc(), r.steps(), r.y2023(), r.y2026())));
    }

    private static String row(float p0, double emc, int steps, BurnedAreaComparison y2023, BurnedAreaComparison y2026) {
        return String.format(Locale.ROOT, "p0 %.1f | EMC %4.1f%% | %2d passos/dia || 2023: IoU %.3f area x%.2f || 2026: IoU %.3f area x%.2f",
                p0, emc, steps, y2023.iou(), y2023.areaRatio(), y2026.iou(), y2026.areaRatio());
    }
}
