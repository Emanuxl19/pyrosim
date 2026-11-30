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

    /** A maior diferença de um ponto de {@code field} para {@code reference}, dividida pelo máximo da referência. */
    static double maxRelativeDifference(float[] field, float[] reference) {
        double max = 0;
        double worst = 0;
        for (int k = 0; k < reference.length; k++) {
            max = Math.max(max, reference[k]);
            worst = Math.max(worst, Math.abs((double) field[k] - reference[k]));
        }
        if (worst == 0) {
            return 0;
        }
        return max > 0 ? worst / max : Double.POSITIVE_INFINITY;
    }

    /** Se os dois meses têm os mesmos dias, com cada campo e cada valor de Manaus iguais bit a bit. */
    static boolean sameMonth(SmokeMonth a, SmokeMonth b) {
        if (a.days() != b.days()) {
            return false;
        }
        for (int d = 0; d < a.days(); d++) {
            if (!java.util.Arrays.equals(a.field(d), b.field(d))
                    || Double.doubleToRawLongBits(a.manaus(d)) != Double.doubleToRawLongBits(b.manaus(d))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Sem opção, como na fase 27, com a grade da fase 33. {@code --exact}: com a grade puff a puff, como antes.
     * {@code --tolerancia}: novembro com as duas grades, e a diferença entre elas (fase 33). {@code --dia-novo}: o mês em
     * curso como ontem e como hoje, hoje partindo do ponto de ontem, contra hoje calculado do zero (fase 33).
     */
    public static void main(String[] args) throws IOException {
        List<String> options = List.of(args);
        Path output = Path.of(options.stream().filter(a -> !a.startsWith("--")).findFirst()
                .orElse("results/fumaca-janela"));
        Files.createDirectories(output);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (options.contains("--tolerancia")) {
            tolerance(output, today);
            return;
        }
        if (options.contains("--dia-novo")) {
            // --dias-atras=N: "ontem" é N dias antes de hoje (2 compara o vento de dois arquivos diários diferentes)
            int back = options.stream().filter(a -> a.startsWith("--dias-atras=")).findFirst()
                    .map(a -> Integer.parseInt(a.substring(13))).orElse(1);
            newDay(output, today, back);
            return;
        }
        boolean exact = options.contains("--exact");
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Fumaca da janela (fase 27): modelo da fase 23 (puffs da base), grade de"
                + " %d x %d celulas de %.0f km, campo do dia = media das grades das %s h UTC; hoje %s; grade %s",
                SmokeRun.mapGrid().width(), SmokeRun.mapGrid().height(), SmokeRun.mapGrid().cellSizeMeters() / 1000,
                java.util.Arrays.toString(SmokeMonth.SNAPSHOT_HOURS), today,
                exact ? "puff a puff (como antes da fase 33)" : "em blocos com o corte em 6 sigma (fase 33)"));
        for (YearMonth month : MONTHS) {
            long t0 = System.nanoTime();
            SmokeRun.MonthData data = SmokeRun.load(month, today);
            long t1 = System.nanoTime();
            SmokeMonth smoke = exact
                    ? SmokeMonth.computeExact(data, PuffModel.Parameters.DEFAULT, month.atDay(data.days()))
                    : SmokeMonth.compute(data, PuffModel.Parameters.DEFAULT, month.atDay(data.days()));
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
            Files.write(output.resolve(exact ? "fumaca-janela-exata.txt" : "fumaca-janela.txt"), report,
                    StandardCharsets.UTF_8);
            System.out.printf(Locale.ROOT, "%s pronto (%.0f s)%n", month, (t4 - t0) / 1e9);
        }
        report.forEach(System.out::println);
        Files.write(output.resolve(exact ? "fumaca-janela-exata.txt" : "fumaca-janela.txt"), report,
                StandardCharsets.UTF_8);
    }

    /** Novembro de 2026 com a grade nova e com a puff a puff: o tempo de cada uma e a diferença (a tolerância da fase 33). */
    private static void tolerance(Path output, LocalDate today) throws IOException {
        YearMonth month = MONTHS.get(0);
        List<String> report = new ArrayList<>();
        SmokeRun.MonthData data = SmokeRun.load(month, today);
        LocalDate last = month.atDay(data.days());
        long t0 = System.nanoTime();
        SmokeMonth fast = SmokeMonth.compute(data, PuffModel.Parameters.DEFAULT, last);
        long t1 = System.nanoTime();
        SmokeMonth exact = SmokeMonth.computeExact(data, PuffModel.Parameters.DEFAULT, last);
        long t2 = System.nanoTime();
        double worst = 0;
        int worstDay = 0;
        for (int d = 0; d < fast.days(); d++) {
            double w = maxRelativeDifference(fast.field(d), exact.field(d));
            if (w > worst) {
                worst = w;
                worstDay = d;
            }
        }
        // o véu da janela: os bytes de opacidade que vão para a GPU, dia a dia
        long veilDifferences = 0;
        long veilBytes = 0;
        for (int d = 0; d < fast.days(); d++) {
            byte[] a = SmokeVeil.encode(fast.field(d));
            byte[] b = SmokeVeil.encode(exact.field(d));
            for (int k = 0; k < a.length; k++) {
                if (a[k] != b[k]) {
                    veilDifferences++;
                }
            }
            veilBytes += a.length;
        }
        double mFast = meanAbsoluteRelativeDifference(fieldVersusExact(fast, MapPlaces.MANAUS.latitude(),
                MapPlaces.MANAUS.longitude()));
        double mExact = meanAbsoluteRelativeDifference(fieldVersusExact(exact, MapPlaces.MANAUS.latitude(),
                MapPlaces.MANAUS.longitude()));
        report.add(String.format(Locale.ROOT, "Tolerancia da grade (fase 33): %s, %d dias, %d puffs soltos; hoje %s",
                month, data.days(), data.releases().size(), today));
        report.add(String.format(Locale.ROOT, "calculo com a grade nova %.0f s; com a grade puff a puff %.0f s; razao %.2f",
                (t1 - t0) / 1e9, (t2 - t1) / 1e9, (double) (t2 - t1) / (t1 - t0)));
        report.add(String.format(Locale.ROOT, "maior diferenca de um ponto: %.3g do maximo do campo do dia (dia %s);"
                + " tolerancia 1e-6: %s", worst, month.atDay(worstDay + 1), worst <= 1e-6 ? "dentro" : "FORA"));
        report.add(String.format(Locale.ROOT, "campo do dia contra o exato em Manaus, media absoluta: %.2f%% com a grade"
                + " nova, %.2f%% com a puff a puff (diferenca %+.2f ponto; tolerancia +1 ponto: %s)", 100 * mFast,
                100 * mExact, 100 * (mFast - mExact), mFast - mExact <= 0.01 ? "dentro" : "FORA"));
        report.add(String.format(Locale.ROOT, "veu da janela: %d de %d bytes de opacidade diferentes", veilDifferences,
                veilBytes));
        report.forEach(System.out::println);
        Files.write(output.resolve("fumaca-tolerancia.txt"), report, StandardCharsets.UTF_8);
    }

    /**
     * O mês em curso como ontem (com o ponto no começo do último dia) e como hoje, partindo do ponto de ontem, contra hoje
     * calculado do zero: o tempo de cada um, se o ponto serviu, se os dois de hoje saem iguais bit a bit e quantos focos
     * vêm sem FRP (eles mudam a mediana do período e, com ela, a impressão digital).
     */
    private static void newDay(Path output, LocalDate today, int back) throws IOException {
        YearMonth month = YearMonth.from(today.minusDays(1));
        List<String> report = new ArrayList<>();
        SmokeRun.Detections yesterdayFocos = SmokeRun.loadDetections(month, today.minusDays(back));
        SmokeRun.MonthData yesterday = SmokeRun.load(month, yesterdayFocos);
        long t0 = System.nanoTime();
        SmokeMonth.Computed asYesterday = SmokeMonth.computeResumable(yesterday, PuffModel.Parameters.DEFAULT,
                yesterdayFocos.last(), null);
        long t1 = System.nanoTime();
        SmokeRun.Detections todayFocos = SmokeRun.loadDetections(month, today);
        SmokeRun.MonthData data = SmokeRun.load(month, todayFocos);
        long t2 = System.nanoTime();
        SmokeMonth.Computed resumed = SmokeMonth.computeResumable(data, PuffModel.Parameters.DEFAULT,
                todayFocos.last(), asYesterday.checkpoint());
        long t3 = System.nanoTime();
        SmokeMonth fromScratch = SmokeMonth.compute(data, PuffModel.Parameters.DEFAULT, todayFocos.last());
        long t4 = System.nanoTime();
        long noFrp = todayFocos.all().stream().filter(f -> f.frp() == null).count();
        report.add(String.format(Locale.ROOT, "O dia novo (fase 33): %s; ontem ate %s, hoje ate %s; hoje %s", month,
                yesterdayFocos.last(), todayFocos.last(), today));
        report.add(String.format(Locale.ROOT, "ontem, desde o aquecimento: %.0f s (ponto guardado no comeco do dia %d)",
                (t1 - t0) / 1e9, asYesterday.checkpoint().hour / 24 + 1));
        report.add(String.format(Locale.ROOT, "hoje, a partir do ponto: %.1f s; o ponto %s", (t3 - t2) / 1e9,
                resumed.resumed() ? "serviu" : "NAO serviu (as entradas de antes dele mudaram)"));
        report.add(String.format(Locale.ROOT, "hoje, desde o aquecimento: %.0f s; igual bit a bit ao de partir do ponto: %s",
                (t4 - t3) / 1e9, sameMonth(resumed.month(), fromScratch) ? "sim" : "NAO"));
        report.add(String.format(Locale.ROOT, "focos VIIRS sem FRP no mes e no anterior: %d de %d", noFrp,
                todayFocos.all().size()));
        report.forEach(System.out::println);
        Files.write(output.resolve("fumaca-dia-novo.txt"), report, StandardCharsets.UTF_8);
    }
}
