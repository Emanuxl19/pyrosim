package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.geo.Downloads;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A fumaça da janela confere com a da fase 23? Uso: {@code ./gradlew :pyrosim-app:smokeview}.
 * <p>
 * Calcula a fumaça de novembro e de setembro de 2026 como a janela faz ({@link SmokeMonth}) e mede o tempo, o
 * tamanho do cache, a série de Manaus contra a tabela da fase 23 e a diferença entre o campo do dia (4 horas,
 * bilinear) e a média exata das 24 horas no ponto de Manaus. Grava os meses no cache da janela.
 */
public final class SmokeViewRun {

    static final List<YearMonth> MONTHS = List.of(YearMonth.of(2026, 11), YearMonth.of(2026, 9));
    /** Fundo e escala da fase 23 contra o CAMS: os da tabela de novembro de 2026 do relatório dela. */
    private static final double CAMS_BACKGROUND = 16.5;
    private static final double CAMS_SCALE = 6.584;

    private SmokeViewRun() {
    }

    /** [dia] = {campo do dia no ponto, média exata de Manaus}, na unidade do modelo. */
    static double[][] fieldVersusExact(SmokeMonth smoke, double latitude, double longitude) {
        double[][] c = new double[smoke.days()][];
        for (int d = 0; d < c.length; d++) {
            c[d] = new double[] {smoke.valueAt(d, latitude, longitude), smoke.manaus(d)};
        }
        return c;
    }

    /** A média de (campo − exato) / exato nos dias com fumaça no exato; NaN sem nenhum. */
    static double meanRelativeDifference(double[][] fieldAndExact) {
        double sum = 0;
        int n = 0;
        for (double[] c : fieldAndExact) {
            if (c[1] > 0) {
                sum += (c[0] - c[1]) / c[1];
                n++;
            }
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    /** A média de |campo − exato| / exato nos dias com fumaça no exato: os dias acima e abaixo não se cancelam. */
    static double meanAbsoluteRelativeDifference(double[][] fieldAndExact) {
        double sum = 0;
        int n = 0;
        for (double[] c : fieldAndExact) {
            if (c[1] > 0) {
                sum += Math.abs(c[0] - c[1]) / c[1];
                n++;
            }
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    /** O véu do "mês inteiro" contra a média exata: (média do campo − média do exato) / média do exato. */
    static double monthMeanDifference(double[][] fieldAndExact) {
        double field = 0;
        double exact = 0;
        for (double[] c : fieldAndExact) {
            field += c[0];
            exact += c[1];
        }
        return exact > 0 ? (field - exact) / exact : Double.NaN;
    }

    /** O valor da tabela de novembro de 2026 da fase 23: fundo e escala contra o CAMS, arredondado. */
    static long phase23CamsFit(double model) {
        return Math.round(CAMS_BACKGROUND + CAMS_SCALE * model);
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/fumaca-janela");
        Files.createDirectories(output);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Fumaca da janela (fase 27): modelo da fase 23 (puffs da base), grade de"
                + " %d x %d celulas de %.0f km, campo do dia = media das grades das %s h UTC; hoje %s",
                SmokeRun.mapGrid().width(), SmokeRun.mapGrid().height(), SmokeRun.mapGrid().cellSizeMeters() / 1000,
                java.util.Arrays.toString(SmokeMonth.SNAPSHOT_HOURS), today));
        for (YearMonth month : MONTHS) {
            long t0 = System.nanoTime();
            SmokeRun.MonthData data = SmokeRun.load(month, today);
            long t1 = System.nanoTime();
            SmokeMonth smoke = SmokeMonth.compute(data, PuffModel.Parameters.DEFAULT, month.atDay(data.days()));
            long t2 = System.nanoTime();
            Path cache = SmokeMonth.cacheFile(Downloads.cacheRoot().resolve("fumaca"), month, smoke.lastDay);
            smoke.write(cache);
            long t3 = System.nanoTime();
            SmokeMonth.read(cache, SmokeRun.mapGrid());
            long t4 = System.nanoTime();
            report.add("");
            report.add(String.format(Locale.ROOT, "%s: %d dias, %d puffs soltos; leitura %.0f s, calculo %.0f s, cache"
                            + " %.1f MB gravado em %.1f s e lido em %.2f s (%s)", month, data.days(), data.releases().size(),
                    (t1 - t0) / 1e9, (t2 - t1) / 1e9, Files.size(cache) / 1e6, (t3 - t2) / 1e9, (t4 - t3) / 1e9,
                    cache.getFileName()));
            report.add("  dia | Manaus exato (modelo) | fumaca e PM2.5 previsto (ug/m3, escala dos sensores) | 16,5 +"
                    + " 6,584 x modelo (fundo e escala da fase 23 contra o CAMS, arredondado) | campo do dia no ponto de"
                    + " Manaus (modelo) | diferenca");
            double[][] c = fieldVersusExact(smoke, MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude());
            for (int d = 0; d < smoke.days(); d++) {
                report.add(String.format(Locale.ROOT, "  %s | %.3f | %.1f e %.1f | %d | %.3f | %s", month.atDay(d + 1),
                        c[d][1], SmokeVeil.micrograms(c[d][1]), SmokeVeil.pm25(c[d][1]), phase23CamsFit(c[d][1]),
                        c[d][0], c[d][1] > 0 ? String.format(Locale.ROOT, "%+.0f%%", 100 * (c[d][0] - c[d][1])
                                / c[d][1]) : "-"));
            }
            report.add(String.format(Locale.ROOT, "  campo do dia contra o exato em Manaus: media com sinal %+.1f%%, media"
                    + " absoluta %.1f%%; veu do mes inteiro contra a media exata do mes: %+.1f%%",
                    100 * meanRelativeDifference(c), 100 * meanAbsoluteRelativeDifference(c),
                    100 * monthMeanDifference(c)));
            Files.write(output.resolve("fumaca-janela.txt"), report, StandardCharsets.UTF_8);
            System.out.printf(Locale.ROOT, "%s pronto (%.0f s)%n", month, (t4 - t0) / 1e9);
        }
        report.forEach(System.out::println);
        Files.write(output.resolve("fumaca-janela.txt"), report, StandardCharsets.UTF_8);
    }
}
