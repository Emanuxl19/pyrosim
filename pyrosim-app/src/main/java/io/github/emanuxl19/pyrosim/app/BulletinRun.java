package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.WorldCoverPalette;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * O boletim diário de fumaça em Manaus: a previsão de hoje ({@link SmokeTodayRun#forecast}), os erros do teste do
 * passado ({@link ForecastErrors}), os focos do último dia e os mapas, numa página HTML ({@link Bulletin}). Uso:
 * {@code ./gradlew :pyrosim-app:bulletin}; grava {@code results/boletim/boletim-AAAA-MM-DD.html} e
 * {@code results/boletim/boletim.html} (o último).
 */
public final class BulletinRun {

    /** Quantos dias que passaram entram no gráfico. */
    static final int RECENT_DAYS = 7;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private BulletinRun() {
    }

    /** Os focos do dia (UTC). */
    static List<FireDetection> firesOf(List<FireDetection> detections, LocalDate day) {
        return detections.stream().filter(f -> f.timeUtc().toLocalDate().equals(day)).toList();
    }

    /** A parte dos focos em cada setor visto de Manaus ({@link FociCompass#SECTORS}). */
    static double[] sectorShares(List<FireDetection> fires) {
        double[] shares = new double[FociCompass.SECTORS.length];
        for (FireDetection f : fires) {
            shares[FociCompass.sectorIndex(f.latitude(), f.longitude())] += 1.0 / fires.size();
        }
        return shares;
    }

    /** Os números da página a partir da previsão de hoje. */
    static Bulletin.Data data(SmokeTodayRun.Today t, List<ForecastErrors.Row> errors, List<byte[]> maps,
                              String note) {
        SmokeRun.MonthData m = t.data();
        int days = m.days();
        List<Bulletin.Recent> recent = new ArrayList<>();
        for (int d = Math.max(0, days - RECENT_DAYS); d < days; d++) {
            LocalDate date = m.month().atDay(d + 1);
            recent.add(new Bulletin.Recent(date, t.measured().getOrDefault(date, Double.NaN),
                    SmokeVeil.pm25(t.nowcast()[d])));
        }
        double measured = t.measured().getOrDefault(t.last(), Double.NaN);
        double nowcast = t.nowcast()[days - 1];
        List<Bulletin.Lead> leads = new ArrayList<>();
        for (int k = 0; k < SmokeForecast.LEADS; k++) {
            double smoke = t.withFires().daily()[k];
            leads.add(new Bulletin.Lead(k + 1, t.last().plusDays(k + 1), SmokeVeil.pm25(smoke),
                    SmokeVeil.pm25(t.withoutFires().daily()[k]),
                    Double.isNaN(measured) ? Double.NaN : SmokeSkill.hybridValue(measured, smoke, nowcast)));
        }
        List<FireDetection> fires = firesOf(m.detections(), t.last());
        return new Bulletin.Data(t.issued(), t.last(), t.sensors(), recent, leads, errors, fires.size(),
                sectorShares(fires), SmokeTodayRun.sectorShares(t.withFires().byTag()),
                SmokeTodayRun.bandShares(t.withFires().byTag()), maps, note);
    }

    /** O fundo dos mapas: a cobertura do WorldCover no quadrado de 2.000 km (do cache, ou baixada). */
    private static BufferedImage landCover() throws IOException {
        GeoGrid far = RegionalMap.Ring.FAR.grid;
        return WorldCoverPalette.render(far, RealLandscape.classes(far, RegionalMap.Ring.FAR.landCover()));
    }

    private static BufferedImage plain() {
        BufferedImage b = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        b.setRGB(0, 0, new Color(43, 49, 56).getRGB());
        return b;
    }

    private static String pickName(ForecastErrors.Pick p) {
        return switch (p) {
            case PERSISTENCE -> "persistencia";
            case MODEL -> "modelo";
            case HYBRID -> "hibrida";
        };
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/boletim");
        Path errorsFile = Path.of(args.length > 1 ? args[1] : SmokeHindcastRun.OUTPUT)
                .resolve(SmokeHindcastRun.ERRORS_FILE);
        long t0 = System.nanoTime();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        GeoGrid grid = SmokeRun.mapGrid();
        SmokeTodayRun.Today t = SmokeTodayRun.forecast(today, grid);
        if (t.problem() != null) {
            System.out.println(t.problem());
            return;
        }
        List<String> notes = new ArrayList<>();
        if (t.sensorProblem() != null) {
            notes.add(t.sensorProblem());
        }
        BufferedImage background;
        try {
            background = landCover();
        } catch (IOException e) {
            background = plain();
            notes.add("sem a cobertura do solo no fundo dos mapas: " + e.getMessage());
        }
        List<FireDetection> fires = firesOf(t.data().detections(), t.last());
        List<byte[]> maps = new ArrayList<>();
        for (float[] field : t.withFires().fields()) {
            maps.add(BulletinMap.png(BulletinMap.render(background, grid, field, fires)));
        }
        List<ForecastErrors.Row> errors;
        try {
            errors = ForecastErrors.read(errorsFile);
        } catch (IOException e) {
            // sem os erros, a página sai sem destaque pelo teste e diz por quê
            errors = List.of();
            notes.add("o arquivo dos erros do teste do passado não se lê: " + e.getMessage());
        }
        Bulletin.Data d = data(t, errors, maps, notes.isEmpty() ? null : String.join("; ", notes));
        String html = Bulletin.html(d);
        Files.createDirectories(output);
        Path daily = output.resolve("boletim-" + today + ".html");
        Files.writeString(daily, html, StandardCharsets.UTF_8);
        Files.writeString(output.resolve("boletim.html"), html, StandardCharsets.UTF_8);

        System.out.printf(Locale.ROOT, "Boletim de fumaca em Manaus, emitido em %s com os focos VIIRS ate %s%n", today,
                t.last().format(DAY));
        notes.forEach(System.out::println);
        if (errors.isEmpty()) {
            System.out.println("sem os erros do teste do passado em " + errorsFile.toAbsolutePath()
                    + ": rode :pyrosim-app:smokehindcast");
        }
        System.out.printf(Locale.ROOT, "%s: mediana dos sensores %.0f ug/m3 (%d sensores); modelo %.0f ug/m3%n",
                t.last().format(DAY), d.measured(), d.sensors(), d.model());
        double modelError = ForecastErrors.error(errors, 1, ForecastErrors.Pick.MODEL);
        if (Bulletin.underestimates(d.measured(), d.model(), modelError)) {
            System.out.printf(Locale.ROOT, "aviso: o modelo esta abaixo do medido por mais que o erro tipico dele com"
                    + " 1 dia (%.1f ug/m3)%n", modelError);
        }
        boolean measured = !Double.isNaN(d.measured());
        for (Bulletin.Lead l : d.leads()) {
            ForecastErrors.Pick p = Bulletin.shown(errors, l.lead(), measured);
            System.out.printf(Locale.ROOT, "%s (%d dia%s): destaque %s %.0f ug/m3 (erro tipico %.1f) | modelo %.0f |"
                    + " sem focos novos %.0f | hibrida %.0f%n", l.date().format(DAY), l.lead(),
                    l.lead() == 1 ? "" : "s", pickName(p), Bulletin.value(p, l, d.measured()),
                    ForecastErrors.error(errors, l.lead(), p), l.model(), l.noNewFires(), l.hybrid());
        }
        System.out.printf(Locale.ROOT, "%d focos em %s; pagina: %s (%.0f KB); tempo %.0f s%n", d.fires(),
                t.last().format(DAY), daily.toAbsolutePath(), Files.size(daily) / 1024.0,
                (System.nanoTime() - t0) / 1e9);
    }
}
